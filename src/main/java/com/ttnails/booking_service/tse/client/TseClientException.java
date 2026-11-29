package com.ttnails.booking_service.tse.client;

/** Lỗi gọi TSE — map sang {@code tse_transaction.error_code}. */
public class TseClientException extends RuntimeException {

    private final String errorCode;
    private final boolean retryable;

    public TseClientException(String errorCode, String message, boolean retryable) {
        super(message);
        this.errorCode = errorCode;
        this.retryable = retryable;
    }

    public TseClientException(String errorCode, String message, boolean retryable, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
        this.retryable = retryable;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
