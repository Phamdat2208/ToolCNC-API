package com.toolcnc.api.controller;

import com.toolcnc.api.annotation.IgnoreResponseWrapper;
import com.toolcnc.api.model.Order;
import com.toolcnc.api.repository.OrderRepository;
import com.toolcnc.api.payment.PaymentAdapter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

@IgnoreResponseWrapper
@RestController
@RequestMapping("/api/v1/payments")
public class PaymentCallbackController {

    @Autowired
    private OrderRepository orderRepository;

    @GetMapping("/mock/{provider}/{trackingNumber}")
    public ResponseEntity<String> mockPaymentPage(
            @PathVariable String provider,
            @PathVariable String trackingNumber,
            @RequestParam(required = false) String returnUrl
    ) {
        String html = "<html lang='vi'>"
                + "<head>"
                + "<meta charset='UTF-8'/>"
                + "<meta name='viewport' content='width=device-width, initial-scale=1.0'/>"
                + "<title>ToolCNC Mock Payment</title>"
                + "<style>body{margin:0;font-family:Arial,Helvetica,sans-serif;background:#f4f6fb;color:#222} .page-wrapper{min-height:100vh;display:flex;align-items:center;justify-content:center;padding:24px} .card{background:#fff;border-radius:16px;box-shadow:0 16px 40px rgba(0,0,0,0.08);max-width:520px;width:100%;padding:28px} .brand{display:flex;align-items:center;gap:12px;margin-bottom:18px} .brand-dot{width:12px;height:12px;border-radius:50%;background:#1890ff} .title{font-size:24px;font-weight:700;margin:0} .subtitle{margin:6px 0 24px;color:#545f7d} .section{margin-bottom:20px} .section strong{display:block;color:#000;margin-bottom:6px} .button-row{display:flex;gap:12px;flex-wrap:wrap} .btn{border:none;cursor:pointer;border-radius:10px;padding:14px 20px;font-size:15px;font-weight:600} .btn-primary{background:#1890ff;color:#fff} .btn-secondary{background:#f0f2f5;color:#262626} .meta-box{background:#f5f7ff;border-radius:12px;padding:16px;border:1px solid #dfe3eb} .meta-row{display:flex;justify-content:space-between;align-items:center;margin-bottom:10px} .meta-row:last-child{margin-bottom:0} .link{color:#1890ff;text-decoration:none}</style>"
                + "</head>"
                + "<body>"
                + "<div class='page-wrapper'>"
                + "<div class='card'>"
                + "<div class='brand'><span class='brand-dot'></span><div><div class='title'>Cổng thanh toán giả lập</div><div class='subtitle'>Provider: " + provider.toUpperCase() + "</div></div></div>"
                + "<div class='section'><strong>Đơn hàng</strong>" + trackingNumber + "</div>"
                + "<div class='meta-box'>"
                + "<div class='meta-row'><span>Provider</span><span>" + provider.toUpperCase() + "</span></div>"
                + "<div class='meta-row'><span>Tracking</span><span>" + trackingNumber + "</span></div>"
                + "<div class='meta-row'><span>Trạng thái trước</span><span>PENDING</span></div>"
                + "</div>"
                + "<div class='section'><strong>Hành động</strong>"
                + "Nhấn nút bên dưới để mô phỏng hoàn tất thanh toán và chuyển về trang đơn hàng.</div>"
                + "<form method='post' action='/api/v1/payments/callback'>"
                + "<input type='hidden' name='trackingNumber' value='" + trackingNumber + "'/>"
                + "<input type='hidden' name='provider' value='" + provider.toUpperCase() + "'/>"
                + "<input type='hidden' name='status' value='SUCCESS'/>"
                + "<input type='hidden' name='signature' value='" + trackingNumber + "|" + provider.toUpperCase() + "|SUCCESS|TOOLCNC_SECRET'/>"
                + "<input type='hidden' name='returnUrl' value='" + (returnUrl != null ? returnUrl : "") + "'/>"
                + "<div class='button-row'>"
                + "<button type='submit' class='btn btn-primary'>Hoàn tất thanh toán</button>"
                + "<a href='" + (returnUrl != null ? returnUrl : "/") + "' class='btn btn-secondary link'>Quay về ToolCNC</a>"
                + "</div>"
                + "</form>"
                + "</div>"
                + "</div>"
                + "</body></html>";
        return ResponseEntity.ok().header("Content-Type", "text/html; charset=UTF-8").body(html);
    }

    @PostMapping("/callback")
    public ResponseEntity<?> handleCallback(
            @RequestBody(required = false) Map<String, String> body,
            @RequestParam Map<String, String> params
    ) {
        Map<String, String> payload = body != null && !body.isEmpty() ? body : params;
        String trackingNumber = payload.get("trackingNumber");
        String provider = payload.get("provider");
        String status = payload.get("status");
        String signature = payload.get("signature");
        String returnUrl = payload.get("returnUrl");

        if (trackingNumber == null || provider == null || status == null || signature == null) {
            return ResponseEntity.badRequest().body(Map.of("message", "Missing required callback fields"));
        }

        if (!PaymentAdapter.verifySignature(trackingNumber, provider, status, signature)) {
            return ResponseEntity.badRequest().body(Map.of("message", "Invalid callback signature"));
        }

        Optional<Order> orderOpt = orderRepository.findByOrderTrackingNumber(trackingNumber);
        if (orderOpt.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("message", "Order not found"));
        }

        Order order = orderOpt.get();
        if (!"ONLINE".equalsIgnoreCase(order.getPaymentMethod())) {
            return ResponseEntity.badRequest().body(Map.of("message", "Order is not eligible for online payment callback"));
        }

        if ("SUCCESS".equalsIgnoreCase(status)) {
            if ("PENDING".equalsIgnoreCase(order.getStatus())) {
                order.setStatus("PROCESSING");
            } else if ("PROCESSING".equalsIgnoreCase(order.getStatus())) {
                order.setStatus("COMPLETED");
            }
            order.setLastUpdated(LocalDateTime.now());
            orderRepository.save(order);

            if (returnUrl != null && !returnUrl.isBlank()) {
                return ResponseEntity.status(302)
                        .location(java.net.URI.create(returnUrl))
                        .build();
            }

            return ResponseEntity.ok(Map.of("message", "Payment callback processed", "status", order.getStatus()));
        }

        return ResponseEntity.badRequest().body(Map.of("message", "Unsupported payment status"));
    }
}
