package com.vrajpatel.tally.ledger;

import com.vrajpatel.tally.idempotency.IdempotencyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/transfers")
class TransferController {

    record TransferRequest(
            @NotBlank String description,
            @NotNull @Size(min = 2, max = 100) List<@NotNull @Valid Line> lines) {}

    private final LedgerService ledger;
    private final IdempotencyService idempotency;

    TransferController(LedgerService ledger, IdempotencyService idempotency) {
        this.ledger = ledger;
        this.idempotency = idempotency;
    }

    @PostMapping
    ResponseEntity<JournalEntry> create(
            @RequestHeader(IdempotencyService.HEADER) String key,
            @Valid @RequestBody TransferRequest request) {
        return idempotency
                .run(
                        key,
                        "transfer",
                        request,
                        JournalEntry.class,
                        () -> ledger.post(request.description(), request.lines()))
                .toResponse(HttpStatus.CREATED);
    }

    @PostMapping("/{id}/reverse")
    ResponseEntity<JournalEntry> reverse(
            @RequestHeader(IdempotencyService.HEADER) String key, @PathVariable long id) {
        return idempotency
                .run(key, "reverse", id, JournalEntry.class, () -> ledger.reverse(id))
                .toResponse(HttpStatus.CREATED);
    }
}
