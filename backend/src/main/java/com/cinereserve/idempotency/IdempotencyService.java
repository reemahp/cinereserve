package com.cinereserve.idempotency;

import com.cinereserve.common.ApiException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Makes "hold seats" and "pay" safe to retry. The client sends a random Idempotency-Key header with a
 * request; if the network drops the answer and the client sends the SAME request with the SAME key
 * again, we return the stored answer instead of holding seats twice or charging the card twice.
 *
 * <pre>
 *  first time      : insert (user, key, hash) -> run the action -> store status + JSON body
 *  same key again  : stored answer exists -> replay it (header Idempotent-Replayed: true)
 *  while running   : 409 IDEMPOTENCY_IN_PROGRESS (try again in a moment)
 *  other request   : same key, different operation -> 422 IDEMPOTENCY_KEY_REUSED
 *  action failed   : the row is deleted, so the client may retry with the same key
 * </pre>
 * The unique (user_id, idem_key) constraint makes two simultaneous first attempts safe: only one insert wins.
 * Keys are kept for 24 hours.
 */
@Service
public class IdempotencyService {

    public static final String HEADER = "Idempotency-Key";
    private static final Logger log = LoggerFactory.getLogger(IdempotencyService.class);
    private static final Duration KEEP = Duration.ofHours(24);

    private final IdempotencyRepository repository;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate newTx;

    public IdempotencyService(IdempotencyRepository repository, ObjectMapper objectMapper,
                              PlatformTransactionManager txManager) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.newTx = new TransactionTemplate(txManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * @param operation what the request is for, e.g. "hold:{showId}:[ids]" or "pay:{bookingId}".
     *                  Never put secrets (card numbers) in here; only its hash is stored, but still.
     */
    public <T> ResponseEntity<T> run(Long userId, String key, String operation, Class<T> bodyType,
                                     Supplier<ResponseEntity<T>> action) {
        if (key == null || key.isBlank()) {
            return action.get(); // header is optional; without it there is no protection
        }
        if (key.length() > 100) {
            throw ApiException.badRequest("INVALID_IDEMPOTENCY_KEY", "Idempotency-Key must be at most 100 characters");
        }
        String hash = sha256(operation);

        IdempotencyRecord existing = newTx.execute(s -> repository.findByUserIdAndKey(userId, key).orElse(null));
        if (existing != null) {
            return replay(existing, hash, bodyType);
        }

        Long recordId;
        try {
            recordId = newTx.execute(s -> repository.saveAndFlush(new IdempotencyRecord(userId, key, hash)).getId());
        } catch (DataIntegrityViolationException raced) {
            // Another request with the same key inserted first and is running right now.
            throw inProgress();
        }

        ResponseEntity<T> response;
        try {
            response = action.get();
        } catch (RuntimeException e) {
            newTx.executeWithoutResult(s -> repository.deleteById(recordId));
            throw e;
        }

        String body = toJson(response.getBody());
        newTx.executeWithoutResult(s -> repository.findById(recordId)
                .ifPresent(r -> r.complete(response.getStatusCode().value(), body)));
        return response;
    }

    private <T> ResponseEntity<T> replay(IdempotencyRecord record, String hash, Class<T> bodyType) {
        if (!record.getRequestHash().equals(hash)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "IDEMPOTENCY_KEY_REUSED",
                    "This Idempotency-Key was already used for a different request");
        }
        if (!record.isCompleted()) {
            throw inProgress();
        }
        try {
            T body = objectMapper.readValue(record.getResponseBody(), bodyType);
            return ResponseEntity.status(record.getResponseStatus()).header("Idempotent-Replayed", "true").body(body);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored idempotent response is not readable", e);
        }
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1M")
    public void deleteOldKeys() {
        Integer deleted = newTx.execute(s -> repository.deleteOlderThan(Instant.now().minus(KEEP)));
        if (deleted != null && deleted > 0) {
            log.info("Deleted {} idempotency key(s) older than {}", deleted, KEEP);
        }
    }

    private static ApiException inProgress() {
        return ApiException.conflict("IDEMPOTENCY_IN_PROGRESS",
                "The same request is still being processed. Try again in a moment.");
    }

    private String toJson(Object body) {
        try {
            return objectMapper.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
