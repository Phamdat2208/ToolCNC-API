package com.toolcnc.api.service;

import com.toolcnc.api.exception.EmailDeliveryException;

public interface EmailSender {

    /**
     * Sends a plain-text email.
     *
     * @throws IllegalArgumentException when any argument is null or blank
     * @throws EmailDeliveryException   when the provider rejects the message or cannot be reached
     */
    void send(String recipientEmail, String subject, String textBody);
}
