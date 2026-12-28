package com.vrajpatel.tally.idempotency;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vrajpatel.tally.error.ErrorCode;
import com.vrajpatel.tally.error.LedgerException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdempotencyService {

    public static final String HEADER = "Idempotency-Key";

    private record StoredRequest(String requestHash, String response) {}

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    IdempotencyService(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /**
     * Runs the action once per key. The key, the ledger entry and the stored response commit
     * together, so a crash can never leave one without the others. If the action fails, the key is
     * rolled back too and the client is free to try again.
     */
    @Transactional
    public <T> IdempotentResult<T> run(
            String key, String operation, Object request, Class<T> type, Supplier<T> action) {
        if (key.isBlank() || key.length() > 255) {
            throw new LedgerException(
                    ErrorCode.INVALID_IDEMPOTENCY_KEY, HEADER + " must be 1 to 255 characters");
        }
        String hash = sha256(operation + write(request));

        // A concurrent request with the same key waits here until the first one commits.
        int inserted =
                jdbc.sql(
                                """
                                INSERT INTO idempotency_keys (key, request_hash) VALUES (?, ?)
                                ON CONFLICT (key) DO NOTHING
                                """)
                        .params(key, hash)
                        .update();
        if (inserted == 0) {
            return replay(key, hash, type);
        }

        T result = action.get();
        jdbc.sql("UPDATE idempotency_keys SET response = ? WHERE key = ?")
                .params(write(result), key)
                .update();
        return new IdempotentResult<>(result, false);
    }

    private <T> IdempotentResult<T> replay(String key, String hash, Class<T> type) {
        StoredRequest stored =
                jdbc.sql("SELECT request_hash, response FROM idempotency_keys WHERE key = ?")
                        .param(key)
                        .query(StoredRequest.class)
                        .single();
        if (!stored.requestHash().equals(hash)) {
            throw new LedgerException(
                    ErrorCode.IDEMPOTENCY_KEY_REUSED,
                    HEADER + " was already used for a different request");
        }
        return new IdempotentResult<>(read(stored.response(), type), true);
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private <T> T read(String value, Class<T> type) {
        try {
            return json.readValue(value, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256(String value) {
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
