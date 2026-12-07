package com.toolcnc.api.exception;

/**
 * The email provider rejected a message or could not be reached.
 * The message never contains the recipient, subject, body or provider response body.
 */
public class EmailDeliveryException extends RuntimeException {

    private final Integer statusCode;

    /** @param statusCode HTTP status returned by the provider, or null when none was received (timeout, I/O error). */
    public EmailDeliveryException(String message, Integer statusCode) {
        super(message);
        this.statusCode = statusCode;
    }

    public Integer getStatusCode() {
        return statusCode;
    }
}
