package com.vrajpatel.tally.idempotency;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

public record IdempotentResult<T>(T body, boolean replayed) {

    public ResponseEntity<T> toResponse(HttpStatus status) {
        return ResponseEntity.status(status)
                .header("Idempotent-Replayed", String.valueOf(replayed))
                .body(body);
    }
}
