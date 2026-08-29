package com.ielts.attempt.infrastructure;

import com.ielts.attempt.domain.AttemptMutations.BufferedAttemptState;
import com.ielts.contracts.PlatformJson;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * A write-behind buffer for answer batches. Redis is a buffer, never the record:
 * PostgreSQL stays the source of truth and the flush worker drains this into it.
 *
 * <p>Fields are namespaced per client instance so a flush can apply each client's
 * latest batch on its own and skip any whose buffered sequence is not newer than
 * what PostgreSQL already holds.
 *
 * <p>Every method tolerates Redis being absent or unreachable. Losing the buffer
 * costs latency, not answers: the caller falls back to writing straight through.
 */
@Component
public class AttemptRedisBuffer {

    private static final String LATEST_KEY_PREFIX = "attempt:latest:";
    private static final String FLUSH_LOCK_KEY_PREFIX = "attempt:flushlock:";
    private static final String INDEX_KEY = "attempt:buffered";
    private static final String SEQUENCE_FIELD = "seq";
    private static final String ANSWER_FIELD_PREFIX = "a:";
    private static final String REVIEW_FIELD_PREFIX = "r:";
    private static final String BUFFERED_AT_FIELD = "bufferedAtUtc";
    private static final Duration BUFFER_TTL = Duration.ofHours(24);
    private static final Duration FLUSH_LOCK_TTL = Duration.ofSeconds(30);

    private final ObjectProvider<StringRedisTemplate> redisProvider;

    public AttemptRedisBuffer(ObjectProvider<StringRedisTemplate> redisProvider) {
        this.redisProvider = redisProvider;
    }

    public boolean isAvailable() {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            return false;
        }
        try {
            return redis.getConnectionFactory() != null
                    && "PONG".equalsIgnoreCase(redis.getConnectionFactory().getConnection().ping());
        } catch (RuntimeException exception) {
            return false;
        }
    }

    public long getClientSequence(UUID attemptId, String clientInstanceId) {
        StringRedisTemplate redis = require();
        Object value = redis.opsForHash().get(latestKey(attemptId), field(clientInstanceId, SEQUENCE_FIELD));
        return value == null ? 0L : Long.parseLong(value.toString());
    }

    public void bufferMutations(
            UUID attemptId,
            String clientInstanceId,
            long sequence,
            Map<String, JsonNode> answers,
            Map<String, Boolean> reviewFlags) {
        StringRedisTemplate redis = require();
        String latestKey = latestKey(attemptId);

        Map<String, String> entries = new LinkedHashMap<>();
        entries.put(field(clientInstanceId, SEQUENCE_FIELD), Long.toString(sequence));
        entries.put(BUFFERED_AT_FIELD, Long.toString(Instant.now().toEpochMilli()));
        answers.forEach((questionId, value) ->
                entries.put(field(clientInstanceId, ANSWER_FIELD_PREFIX + questionId), value.toString()));
        reviewFlags.forEach((questionId, flagged) ->
                entries.put(field(clientInstanceId, REVIEW_FIELD_PREFIX + questionId), flagged ? "1" : "0"));

        redis.opsForHash().putAll(latestKey, entries);
        redis.expire(latestKey, BUFFER_TTL);
        redis.opsForSet().add(INDEX_KEY, attemptId.toString());
        redis.expire(INDEX_KEY, BUFFER_TTL);
    }

    public BufferedAttemptState getLatestState(UUID attemptId) {
        StringRedisTemplate redis = require();
        Map<Object, Object> entries = redis.opsForHash().entries(latestKey(attemptId));
        if (entries.isEmpty()) {
            return null;
        }

        Map<String, Long> clients = new LinkedHashMap<>();
        Map<String, Map<String, JsonNode>> answers = new HashMap<>();
        Map<String, Map<String, Boolean>> reviewFlags = new HashMap<>();
        OffsetDateTime bufferedAt = null;

        for (Map.Entry<Object, Object> entry : entries.entrySet()) {
            String name = entry.getKey().toString();
            String value = entry.getValue().toString();
            if (BUFFERED_AT_FIELD.equals(name)) {
                bufferedAt = Instant.ofEpochMilli(Long.parseLong(value)).atOffset(ZoneOffset.UTC);
                continue;
            }

            int separator = name.indexOf(':');
            if (separator <= 0 || separator == name.length() - 1) {
                continue;
            }

            String clientInstanceId = name.substring(0, separator);
            String field = name.substring(separator + 1);
            if (SEQUENCE_FIELD.equals(field)) {
                clients.put(clientInstanceId, Long.parseLong(value));
            } else if (field.startsWith(ANSWER_FIELD_PREFIX)) {
                answers.computeIfAbsent(clientInstanceId, key -> new LinkedHashMap<>())
                        .put(field.substring(ANSWER_FIELD_PREFIX.length()), PlatformJson.MAPPER.readTree(value));
            } else if (field.startsWith(REVIEW_FIELD_PREFIX)) {
                reviewFlags.computeIfAbsent(clientInstanceId, key -> new LinkedHashMap<>())
                        .put(field.substring(REVIEW_FIELD_PREFIX.length()), "1".equals(value));
            }
        }

        return clients.isEmpty() ? null : new BufferedAttemptState(clients, answers, reviewFlags, bufferedAt);
    }

    /** One flusher per attempt at a time, so two workers cannot apply the same batch twice. */
    public boolean tryAcquireFlushLock(UUID attemptId) {
        return Boolean.TRUE.equals(require().opsForValue()
                .setIfAbsent(flushLockKey(attemptId), Long.toString(Instant.now().toEpochMilli()), FLUSH_LOCK_TTL));
    }

    public void releaseFlushLock(UUID attemptId) {
        require().delete(flushLockKey(attemptId));
    }

    public void clear(UUID attemptId) {
        StringRedisTemplate redis = require();
        redis.delete(latestKey(attemptId));
        redis.opsForSet().remove(INDEX_KEY, attemptId.toString());
    }

    public List<UUID> getBufferedAttemptIds() {
        Set<String> members = require().opsForSet().members(INDEX_KEY);
        if (members == null) {
            return List.of();
        }

        List<UUID> ids = new ArrayList<>(members.size());
        for (String member : members) {
            try {
                ids.add(UUID.fromString(member));
            } catch (IllegalArgumentException ignored) {
                // A malformed index entry is not worth failing a flush sweep over.
            }
        }
        return ids;
    }

    private StringRedisTemplate require() {
        StringRedisTemplate redis = redisProvider.getIfAvailable();
        if (redis == null) {
            throw new IllegalStateException("The Redis buffer is not configured.");
        }
        return redis;
    }

    private static String field(String clientInstanceId, String suffix) {
        return clientInstanceId + ":" + suffix;
    }

    private static String latestKey(UUID attemptId) {
        return LATEST_KEY_PREFIX + attemptId;
    }

    private static String flushLockKey(UUID attemptId) {
        return FLUSH_LOCK_KEY_PREFIX + attemptId;
    }
}
