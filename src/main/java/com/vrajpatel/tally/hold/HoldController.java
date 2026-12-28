package com.vrajpatel.tally.hold;

import com.vrajpatel.tally.idempotency.IdempotencyService;
import com.vrajpatel.tally.ledger.Line;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.Arrays;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/holds")
class HoldController {

    record HoldRequest(
            @NotNull Long walletId,
            @NotNull Long toAccountId,
            @Positive @Max(Line.MAX_CENTS) long amountCents,
            @NotBlank String description) {}

    /** Leave {@code amountCents} out to capture the full hold. */
    record CaptureRequest(@Positive Long amountCents) {}

    private final HoldService holds;
    private final IdempotencyService idempotency;

    HoldController(HoldService holds, IdempotencyService idempotency) {
        this.holds = holds;
        this.idempotency = idempotency;
    }

    @PostMapping
    ResponseEntity<Hold> create(
            @RequestHeader(IdempotencyService.HEADER) String key,
            @Valid @RequestBody HoldRequest request) {
        return idempotency
                .run(
                        key,
                        "hold",
                        request,
                        Hold.class,
                        () ->
                                holds.create(
                                        request.walletId(),
                                        request.toAccountId(),
                                        request.amountCents(),
                                        request.description()))
                .toResponse(HttpStatus.CREATED);
    }

    @PostMapping("/{id}/capture")
    ResponseEntity<Hold> capture(
            @RequestHeader(IdempotencyService.HEADER) String key,
            @PathVariable long id,
            @Valid @RequestBody(required = false) CaptureRequest request) {
        Long amount = request == null ? null : request.amountCents();
        return idempotency
                .run(
                        key,
                        "capture",
                        Arrays.asList(id, amount),
                        Hold.class,
                        () -> holds.capture(id, amount))
                .toResponse(HttpStatus.OK);
    }

    @PostMapping("/{id}/void")
    ResponseEntity<Hold> voidHold(
            @RequestHeader(IdempotencyService.HEADER) String key, @PathVariable long id) {
        return idempotency
                .run(key, "void", id, Hold.class, () -> holds.voidHold(id))
                .toResponse(HttpStatus.OK);
    }
}
