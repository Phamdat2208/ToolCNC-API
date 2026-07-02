package com.toolcnc.api.payment;

import com.toolcnc.api.model.Order;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

public class PaymentAdapter {

    public static String generatePaymentUrl(Order order, String returnUrl) {
        String provider = order.getPaymentProvider() != null ? order.getPaymentProvider().toUpperCase() : "UNKNOWN";
        String track = order.getOrderTrackingNumber();
        String encodedReturnUrl = returnUrl != null ? URLEncoder.encode(returnUrl, StandardCharsets.UTF_8) : "";
        return String.format("/api/v1/payments/mock/%s/%s?returnUrl=%s", provider, track, encodedReturnUrl);
    }

    public static boolean verifySignature(String trackingNumber, String provider, String status, String signature) {
        if (trackingNumber == null || provider == null || status == null || signature == null) {
            return false;
        }
        String expected = String.format("%s|%s|%s|%s", trackingNumber, provider.toUpperCase(), status.toUpperCase(), "TOOLCNC_SECRET");
        return signature.equals(expected);
    }
}
