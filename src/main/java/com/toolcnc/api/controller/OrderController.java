package com.toolcnc.api.controller;

import com.toolcnc.api.dto.OrderRequest;
import com.toolcnc.api.exception.BusinessException;
import com.toolcnc.api.exception.ErrorCode;
import com.toolcnc.api.model.*;
import com.toolcnc.api.repository.OrderRepository;
import com.toolcnc.api.repository.ProductRepository;
import com.toolcnc.api.payment.PaymentAdapter;
import com.toolcnc.api.repository.ProductVariantRepository;
import com.toolcnc.api.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductVariantRepository productVariantRepository;

    @PostMapping("/checkout")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> createOrder(@RequestBody OrderRequest request) {
        
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String username = auth.getName();
        
        Optional<User> userOpt = userRepository.findByUsername(username);
        if (userOpt.isEmpty()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED, "User not found");
        }
        
        User user = userOpt.get();
        String trackingNum = "TCNC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        if (request.getPaymentMethod() == null || request.getPaymentMethod().isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_PAYMENT_METHOD, "Phương thức thanh toán không được để trống");
        }

        String paymentMethod = request.getPaymentMethod().toUpperCase();
        if (!paymentMethod.equals("COD") && !paymentMethod.equals("TRANSFER") && !paymentMethod.equals("ONLINE")) {
            throw new BusinessException(ErrorCode.INVALID_PAYMENT_METHOD, "Phương thức thanh toán không được hỗ trợ");
        }
        request.setPaymentMethod(paymentMethod);

        if ("ONLINE".equals(paymentMethod)) {
            if (request.getPaymentProvider() == null || request.getPaymentProvider().isBlank()) {
                throw new BusinessException(ErrorCode.INVALID_PAYMENT_METHOD, "Cổng thanh toán online không được để trống");
            }
            if (request.getReturnUrl() == null || request.getReturnUrl().isBlank()) {
                throw new BusinessException(ErrorCode.INVALID_PAYMENT_METHOD, "Return URL không được để trống");
            }
            String provider = request.getPaymentProvider().toUpperCase();
            if (!provider.equals("VNPAY") && !provider.equals("MOMO")) {
                throw new BusinessException(ErrorCode.INVALID_PAYMENT_METHOD, "Cổng thanh toán không được hỗ trợ");
            }
            request.setPaymentProvider(provider);
        }
        
        Order newOrder = Order.builder()
                .user(user)
                .orderTrackingNumber(trackingNum)
                .fullName(request.getFullName())
                .phone(request.getPhone())
                .provinceCode(request.getProvinceCode())
                .provinceName(request.getProvinceName())
                .wardCode(request.getWardCode())
                .wardName(request.getWardName())
                .address(request.getAddress())
                .paymentMethod(request.getPaymentMethod())
                .paymentProvider(request.getPaymentProvider())
                .status("PENDING")
                .dateCreated(LocalDateTime.now())
                .lastUpdated(LocalDateTime.now())
                .build();
                
        int totalQty = 0;
        BigDecimal totalPrice = BigDecimal.ZERO;
        
        if (request.getItems() != null) {
            for (OrderRequest.OrderItemDto itemDto : request.getItems()) {
                Product product = productRepository.findById(itemDto.getProductId()).orElse(null);
                if (product == null) {
                    throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Sản phẩm không tồn tại trong hệ thống.");
                }
                
                // Stock logic for variants vs simple products
                if (itemDto.getVariantId() != null) {
                    ProductVariant variant = productVariantRepository.findById(itemDto.getVariantId()).orElse(null);
                    if (variant == null) {
                        throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Phiên bản sản phẩm không tồn tại.");
                    }
                    if (variant.getStock() < itemDto.getQuantity()) {
                        throw new BusinessException(ErrorCode.OUT_OF_STOCK, "Phiên bản '" + variant.getVariantName() + "' không đủ hàng. Còn lại: " + variant.getStock());
                    }
                    // Deduct variant stock
                    variant.setStock(variant.getStock() - itemDto.getQuantity());
                    productVariantRepository.save(variant);
                    
                    // Sync total stock on product
                    Integer totalStock = product.getTotalStock();
                    if (totalStock != null) {
                        product.setTotalStock(totalStock - itemDto.getQuantity());
                        productRepository.save(product);
                    }
                } else {
                    int currentStock = product.getTotalStock() != null ? product.getTotalStock() : 10;
                    if (currentStock < itemDto.getQuantity()) {
                        throw new BusinessException(ErrorCode.OUT_OF_STOCK, "Sản phẩm '" + product.getName() + "' không đủ hàng. Còn lại: " + currentStock);
                    }
                    // Deduct product stock
                    product.setTotalStock(currentStock - itemDto.getQuantity());
                    productRepository.save(product);
                }

                // Security fix: Resolve authoritative unit price from the database.
                // The client-submitted unitPrice is completely ignored to prevent Price Tampering.
                BigDecimal authoritativeUnitPrice = resolveUnitPrice(product, itemDto.getVariantId());

                OrderItem item = OrderItem.builder()
                        .productId(itemDto.getProductId())
                        .variantId(itemDto.getVariantId())
                        .quantity(itemDto.getQuantity())
                        .unitPrice(authoritativeUnitPrice)
                        .build();
                        
                newOrder.add(item);
                totalQty += itemDto.getQuantity();
                totalPrice = totalPrice.add(authoritativeUnitPrice.multiply(BigDecimal.valueOf(itemDto.getQuantity())));
            }
        }
        
        newOrder.setTotalQuantity(totalQty);
        newOrder.setTotalPrice(totalPrice);
        
        Order savedOrder = orderRepository.save(newOrder);

        Map<String, Object> response = new java.util.HashMap<>();
        response.put("message", "Order placed successfully");
        response.put("trackingNumber", savedOrder.getOrderTrackingNumber());
        response.put("status", savedOrder.getStatus());

        if ("ONLINE".equalsIgnoreCase(savedOrder.getPaymentMethod())) {
            String paymentUrl = PaymentAdapter.generatePaymentUrl(savedOrder, request.getReturnUrl());
            response.put("paymentUrl", paymentUrl);
        }

        return ResponseEntity.ok(response);
    }

    @GetMapping("/my-orders")
    public ResponseEntity<?> getMyOrders(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }

        Optional<User> userOpt = userRepository.findByUsername(auth.getName());
        if (userOpt.isEmpty()) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "User not found");
        }

        org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(page, size);

        // Step 1: Lấy danh sách IDs phân trang — DB thực thi LIMIT/OFFSET đúng
        org.springframework.data.domain.Page<Long> idsPage =
            orderRepository.findIdsByUserIdOrderByDateCreatedDesc(userOpt.get().getId(), pageable);

        // Step 2: Fetch đầy đủ data bằng JOIN FETCH — chỉ tải những đơn hàng cần thiết
        List<Order> orders = idsPage.getContent().isEmpty()
            ? List.of()
            : orderRepository.findByIdInWithItems(idsPage.getContent());

        List<Map<String, Object>> content = mapOrdersToResponse(orders);

        return ResponseEntity.ok(Map.of(
            "content", content,
            "totalElements", idsPage.getTotalElements(),
            "totalPages", idsPage.getTotalPages()
        ));
    }

    @GetMapping("/all")
    public ResponseEntity<?> getAllOrders(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getName())) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }

        Optional<User> userOpt = userRepository.findByUsername(auth.getName());
        if (userOpt.isEmpty() || !userOpt.get().getRole().name().equals("ADMIN")) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }

        org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(page, size);

        // Step 1: Lấy danh sách IDs phân trang — DB thực thi LIMIT/OFFSET đúng
        org.springframework.data.domain.Page<Long> idsPage =
            orderRepository.findAllIdsByOrderByDateCreatedDesc(pageable);

        // Step 2: Fetch đầy đủ data bằng JOIN FETCH — chỉ tải những đơn hàng cần thiết
        List<Order> orders = idsPage.getContent().isEmpty()
            ? List.of()
            : orderRepository.findByIdInWithItems(idsPage.getContent());

        List<Map<String, Object>> content = mapOrdersToResponse(orders);

        return ResponseEntity.ok(Map.of(
            "content", content,
            "totalElements", idsPage.getTotalElements(),
            "totalPages", idsPage.getTotalPages()
        ));
    }

    private List<Map<String, Object>> mapOrdersToResponse(List<Order> orders) {
        java.util.Set<Long> productIds = orders.stream()
                .flatMap(order -> order.getOrderItems() != null ? order.getOrderItems().stream() : java.util.stream.Stream.empty())
                .map(OrderItem::getProductId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
                
        // Dùng findByIdInWithBrand để fetch product + brand trong 1 JOIN query — tránh N+1
        java.util.Map<Long, Product> productMap = new java.util.HashMap<>();
        if (!productIds.isEmpty()) {
            productRepository.findByIdInWithBrand(productIds).forEach(p -> productMap.put(p.getId(), p));
        }

        java.util.Set<Long> variantIds = orders.stream()
                .flatMap(order -> order.getOrderItems() != null ? order.getOrderItems().stream() : java.util.stream.Stream.empty())
                .map(OrderItem::getVariantId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());

        java.util.Map<Long, ProductVariant> variantMap = new java.util.HashMap<>();
        if (!variantIds.isEmpty()) {
            productVariantRepository.findAllById(variantIds).forEach(v -> variantMap.put(v.getId(), v));
        }

        return orders.stream().map(order -> {
            List<OrderItem> orderItemsList = order.getOrderItems() != null ? order.getOrderItems() : List.of();
            
            List<Map<String, Object>> items = orderItemsList.stream().map(item -> {
                Product product = item.getProductId() != null ? productMap.get(item.getProductId()) : null;
                String productName = product != null && product.getName() != null ? product.getName() : "Sản phẩm không xác định";
                String imageUrl = product != null && product.getImageUrl() != null ? product.getImageUrl() : "";

                Map<String, Object> itemMap = new java.util.HashMap<>();
                itemMap.put("productId", item.getProductId());
                itemMap.put("productName", productName);
                itemMap.put("imageUrl", imageUrl);
                itemMap.put("quantity", item.getQuantity());
                itemMap.put("unitPrice", item.getUnitPrice());

                if (item.getVariantId() != null) {
                    itemMap.put("variantId", item.getVariantId());
                    ProductVariant v = variantMap.get(item.getVariantId());
                    if (v != null) {
                        itemMap.put("variantName", v.getVariantName());
                        itemMap.put("sku", v.getSku());
                    }
                } else {
                    if (product != null) {
                        itemMap.put("sku", product.getSku());
                    }
                }

                return itemMap;
            }).collect(Collectors.toList());

            Map<String, Object> orderMap = new java.util.HashMap<>();
            orderMap.put("id", order.getId());
            orderMap.put("trackingNumber", order.getOrderTrackingNumber());
            orderMap.put("customerName", order.getFullName());
            orderMap.put("phone", order.getPhone());
            orderMap.put("address", order.getAddress());
            orderMap.put("wardName", order.getWardName());
            orderMap.put("provinceName", order.getProvinceName());
            orderMap.put("paymentMethod", order.getPaymentMethod());
            orderMap.put("totalPrice", order.getTotalPrice());
            orderMap.put("totalQuantity", order.getTotalQuantity());
            orderMap.put("status", order.getStatus());
            orderMap.put("cancelReason", order.getCancelReason());
            orderMap.put("dateCreated", order.getDateCreated());
            orderMap.put("items", items);
            return orderMap;
        }).collect(Collectors.toList());
    }

    @PutMapping("/{id}/status")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> updateOrderStatus(@PathVariable Long id, @RequestBody Map<String, String> payload) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }

        Optional<User> userOpt = userRepository.findByUsername(auth.getName());
        if (userOpt.isEmpty() || !userOpt.get().getRole().name().equals("ADMIN")) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        
        Optional<Order> orderOpt = orderRepository.findById(id);
        if (orderOpt.isEmpty()) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy đơn hàng");
        }
        
        Order order = orderOpt.get();
        if(payload.containsKey("status")) {
            String newStatus = payload.get("status").toUpperCase();
            String oldStatus = order.getStatus();

            // Nếu admin cập nhật thành CANCELLED thì hoàn tồn kho
            if ("CANCELLED".equals(newStatus) && !"CANCELLED".equals(oldStatus)) {
                if (payload.containsKey("cancelReason")) {
                    order.setCancelReason(payload.get("cancelReason"));
                }
                
                if (order.getOrderItems() != null) {
                    for (OrderItem item : order.getOrderItems()) {
                        // Revert variant stock if exists
                        if (item.getVariantId() != null) {
                            productVariantRepository.findById(item.getVariantId()).ifPresent(variant -> {
                                variant.setStock(variant.getStock() + item.getQuantity());
                                productVariantRepository.save(variant);
                                
                                // Sync total stock
                                productRepository.findById(item.getProductId()).ifPresent(product -> {
                                    product.setTotalStock((product.getTotalStock() != null ? product.getTotalStock() : 0) + item.getQuantity());
                                    productRepository.save(product);
                                });
                            });
                        } else {
                            // Revert product stock only
                            productRepository.findById(item.getProductId()).ifPresent(product -> {
                                product.setTotalStock((product.getTotalStock() != null ? product.getTotalStock() : 0) + item.getQuantity());
                                productRepository.save(product);
                            });
                        }
                    }
                }
            }

            order.setStatus(newStatus);
            order.setLastUpdated(LocalDateTime.now());
            orderRepository.save(order);
            return ResponseEntity.ok(Map.of("message", "Order status updated successfully", "newStatus", order.getStatus()));
        }
        throw new BusinessException(ErrorCode.INVALID_ORDER_STATE, "Trạng thái đơn hàng không được để trống");
    }

    @PutMapping("/{id}/cancel")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<?> cancelOrder(@PathVariable Long id, @RequestBody Map<String, String> payload) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }

        Optional<User> userOpt = userRepository.findByUsername(auth.getName());
        if (userOpt.isEmpty()) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "User not found");
        }

        Optional<Order> orderOpt = orderRepository.findById(id);
        if (orderOpt.isEmpty()) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy đơn hàng");
        }

        Order order = orderOpt.get();
        if (!order.getUser().getId().equals(userOpt.get().getId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "Bạn không có quyền thao tác trên đơn hàng này");
        }

        if (!"PENDING".equals(order.getStatus())) {
            throw new BusinessException(ErrorCode.INVALID_ORDER_STATE, "Bạn chỉ có thể hủy những đơn hàng đang chờ xử lý. Vui lòng liên hệ quản trị viên.");
        }

        // Hoàn lại kho
        if (order.getOrderItems() != null) {
            for (OrderItem item : order.getOrderItems()) {
                if (item.getVariantId() != null) {
                    productVariantRepository.findById(item.getVariantId()).ifPresent(variant -> {
                        variant.setStock(variant.getStock() + item.getQuantity());
                        productVariantRepository.save(variant);
                        
                        // Sync total stock
                        productRepository.findById(item.getProductId()).ifPresent(product -> {
                            product.setTotalStock((product.getTotalStock() != null ? product.getTotalStock() : 0) + item.getQuantity());
                            productRepository.save(product);
                        });
                    });
                } else {
                    productRepository.findById(item.getProductId()).ifPresent(product -> {
                        product.setTotalStock((product.getTotalStock() != null ? product.getTotalStock() : 0) + item.getQuantity());
                        productRepository.save(product);
                    });
                }
            }
        }

        order.setStatus("CANCELLED");
        order.setLastUpdated(LocalDateTime.now());
        if (payload.containsKey("cancelReason")) {
            order.setCancelReason(payload.get("cancelReason"));
        }
        orderRepository.save(order);

        return ResponseEntity.ok(Map.of("message", "Đã hủy đơn hàng thành công", "newStatus", "CANCELLED"));
    }

    @GetMapping("/track/{trackingNumber}")
    public ResponseEntity<?> trackOrder(@PathVariable String trackingNumber) {
        Optional<Order> orderOpt = orderRepository.findByOrderTrackingNumber(trackingNumber);
        if (orderOpt.isEmpty()) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy đơn hàng với mã tra cứu: " + trackingNumber);
        }

        Order order = orderOpt.get();
        List<OrderItem> orderItemsList = order.getOrderItems() != null ? order.getOrderItems() : List.of();

        java.util.Set<Long> variantIds = orderItemsList.stream()
                .map(OrderItem::getVariantId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());

        java.util.Map<Long, ProductVariant> variantMap = new java.util.HashMap<>();
        if (!variantIds.isEmpty()) {
            productVariantRepository.findAllById(variantIds).forEach(v -> variantMap.put(v.getId(), v));
        }

        List<Map<String, Object>> items = orderItemsList.stream().map(item -> {
            Product product = item.getProductId() != null ? productRepository.findById(item.getProductId()).orElse(null) : null;
            String productName = product != null && product.getName() != null ? product.getName() : "Sản phẩm không xác định";
            String imageUrl = product != null && product.getImageUrl() != null ? product.getImageUrl() : "";

            Map<String, Object> itemMap = new java.util.HashMap<>();
            itemMap.put("productName", productName);
            itemMap.put("imageUrl", imageUrl);
            itemMap.put("quantity", item.getQuantity());
            itemMap.put("unitPrice", item.getUnitPrice());
            
            if (item.getVariantId() != null) {
                ProductVariant v = variantMap.get(item.getVariantId());
                if (v != null) {
                    itemMap.put("variantName", v.getVariantName());
                    itemMap.put("sku", v.getSku());
                }
            } else {
                if (product != null) {
                    itemMap.put("sku", product.getSku());
                }
            }
            
            return itemMap;
        }).collect(Collectors.toList());

        Map<String, Object> result = new java.util.HashMap<>();
        result.put("trackingNumber", order.getOrderTrackingNumber());
        result.put("fullName", order.getFullName());
        result.put("phone", order.getPhone());
        String fullAddress = order.getAddress() + ", " + order.getWardName() + ", " + order.getProvinceName();
        result.put("address", fullAddress);
        result.put("paymentMethod", order.getPaymentMethod());
        result.put("totalPrice", order.getTotalPrice());
        result.put("totalQuantity", order.getTotalQuantity());
        result.put("status", order.getStatus());
        result.put("cancelReason", order.getCancelReason());
        result.put("dateCreated", order.getDateCreated());
        result.put("lastUpdated", order.getLastUpdated());
        result.put("items", items);

        return ResponseEntity.ok(result);
    }
    /**
     * Resolves the authoritative unit price for an order item from the database.
     * If the item has a variant, the variant price is used; otherwise the product base price is used.
     * This method is the single source of truth for pricing and prevents Price Tampering attacks.
     */
    private BigDecimal resolveUnitPrice(Product product, Long variantId) {
        if (variantId != null) {
            return productVariantRepository.findById(variantId)
                    .map(ProductVariant::getPrice)
                    .orElse(product.getPrice());
        }
        return product.getPrice();
    }
}
