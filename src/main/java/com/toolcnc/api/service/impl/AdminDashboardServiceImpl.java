package com.toolcnc.api.service.impl;

import com.toolcnc.api.dto.DashboardSummaryDTO;
import com.toolcnc.api.dto.LowStockProductDTO;
import com.toolcnc.api.dto.RecentOrderDTO;
import com.toolcnc.api.model.UserStatus;
import com.toolcnc.api.repository.OrderRepository;
import com.toolcnc.api.repository.ProductRepository;
import com.toolcnc.api.repository.UserRepository;
import com.toolcnc.api.service.AdminDashboardService;
import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminDashboardServiceImpl implements AdminDashboardService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public DashboardSummaryDTO getDashboardSummary() {
        BigDecimal totalSales = orderRepository.sumTotalPriceByStatus("COMPLETED");
        long totalOrders = orderRepository.count();
        long totalProducts = productRepository.countByIsActiveTrue();
        long activeUsers = userRepository.countByStatus(UserStatus.ACTIVE);

        List<RecentOrderDTO> recentOrders = orderRepository.findTop5ByOrderByDateCreatedDesc().stream()
                .map(order -> RecentOrderDTO.builder()
                        .id(order.getId())
                        .orderTrackingNumber(order.getOrderTrackingNumber())
                        .customerName(order.getFullName() != null ? order.getFullName() : (order.getUser() != null ? order.getUser().getFullName() : "Khách hàng"))
                        .dateCreated(order.getDateCreated())
                        .amount(order.getTotalPrice())
                        .status(order.getStatus())
                        .build())
                .collect(Collectors.toList());

        List<LowStockProductDTO> lowStockProducts = productRepository.findLowStockProducts(30, PageRequest.of(0, 5))
                .stream()
                .map(product -> LowStockProductDTO.builder()
                        .id(product.getId())
                        .name(product.getName())
                        .sku(product.getSku())
                        .stock(product.getTotalStock())
                        .build())
                .toList();

        return DashboardSummaryDTO.builder()
                .totalSales(totalSales)
                .totalOrders(totalOrders)
                .totalProducts(totalProducts)
                .activeUsers(activeUsers)
                .recentOrders(recentOrders)
                .lowStockProducts(lowStockProducts)
                .build();
    }
}
