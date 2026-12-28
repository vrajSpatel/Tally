package com.vrajpatel.tally.error;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    INVALID_IDEMPOTENCY_KEY(HttpStatus.BAD_REQUEST),
    NOT_FOUND(HttpStatus.NOT_FOUND),
    IDEMPOTENCY_KEY_REUSED(HttpStatus.CONFLICT),
    ALREADY_REVERSED(HttpStatus.CONFLICT),
    HOLD_NOT_ACTIVE(HttpStatus.CONFLICT),
    INVALID_ACCOUNT(HttpStatus.UNPROCESSABLE_ENTITY),
    UNBALANCED_ENTRY(HttpStatus.UNPROCESSABLE_ENTITY),
    CURRENCY_MISMATCH(HttpStatus.UNPROCESSABLE_ENTITY),
    INSUFFICIENT_FUNDS(HttpStatus.UNPROCESSABLE_ENTITY),
    CAPTURE_TOO_LARGE(HttpStatus.UNPROCESSABLE_ENTITY);

    final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }
}
