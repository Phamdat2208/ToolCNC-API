package com.toolcnc.api.service.impl;

import com.toolcnc.api.config.BrevoProperties;
import com.toolcnc.api.exception.EmailDeliveryException;
import com.toolcnc.api.service.EmailSender;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;

/**
 * Sends email through Brevo's transactional HTTPS API (port 443), because Render's free
 * tier blocks outbound SMTP. Never logs or embeds the recipient, subject, body, or
 * provider response body in an exception: the body contains the reset link.
 */
@Service
public class BrevoEmailSender implements EmailSender {

    private static final String API_KEY_HEADER = "api-key";

    private final RestClient restClient;
    private final BrevoProperties properties;

    public BrevoEmailSender(@Qualifier("brevoRestClient") RestClient restClient, BrevoProperties properties) {
        this.restClient = restClient;
        this.properties = properties;
    }

    @Override
    public void send(String recipientEmail, String subject, String textBody) {
        requireNotBlank(recipientEmail, "recipientEmail");
        requireNotBlank(subject, "subject");
        requireNotBlank(textBody, "textBody");

        BrevoRequest payload = new BrevoRequest(
                new Party(properties.senderName(), properties.senderEmail()),
                List.of(new Recipient(recipientEmail)),
                subject,
                textBody);

        try {
            restClient.post()
                    .uri(properties.apiUrl())
                    .header(API_KEY_HEADER, properties.apiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw new EmailDeliveryException("Brevo rejected the request", e.getStatusCode().value());
        } catch (RestClientException e) {
            throw new EmailDeliveryException("Brevo request failed: " + e.getClass().getSimpleName(), null);
        }
    }

    private static void requireNotBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }

    private record Party(String name, String email) {
    }

    private record Recipient(String email) {
    }

    private record BrevoRequest(Party sender, List<Recipient> to, String subject, String textContent) {
    }
}
