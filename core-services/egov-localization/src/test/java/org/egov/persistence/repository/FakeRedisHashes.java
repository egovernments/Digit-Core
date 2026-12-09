package org.egov.persistence.repository;

import org.mockito.Answers;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/** Tiny in-memory stand-in for the Redis hashes the localization cache uses ("messages", "computedMessages"). */
public class FakeRedisHashes {

    public final StringRedisTemplate template = mock(StringRedisTemplate.class);
    /** Number of HSTRLEN calls, to prove a disabled size cap never asks Redis for sizes. */
    public int lengthOfValueCalls = 0;

    private final Map<String, Map<Object, Object>> hashes = new HashMap<>();

    @SuppressWarnings({"unchecked", "rawtypes"})
    public FakeRedisHashes() {
        HashOperations<String, Object, Object> ops = mock(HashOperations.class, withSettings().defaultAnswer(invocation -> {
            Object[] args = invocation.getArguments();
            switch (invocation.getMethod().getName()) {
                case "keys":
                    return new HashSet<>(hash((String) args[0]).keySet());
                case "get":
                    return hash((String) args[0]).get(args[1]);
                case "put":
                    hash((String) args[0]).put(args[1], args[2]);
                    return null;
                case "lengthOfValue":
                    lengthOfValueCalls++;
                    Object v = hash((String) args[0]).get(args[1]);
                    return v == null ? null : (long) v.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
                case "delete":
                    long removed = 0;
                    for (int i = 1; i < args.length; i++) {
                        removed += hash((String) args[0]).remove(args[i]) != null ? 1 : 0;
                    }
                    return removed;
                default:
                    return Answers.RETURNS_DEFAULTS.answer(invocation);
            }
        }));
        when(template.opsForHash()).thenReturn((HashOperations) ops);
        when(template.delete(org.mockito.ArgumentMatchers.anyString())).thenAnswer(invocation -> {
            return hashes.remove((String) invocation.getArgument(0)) != null;
        });
    }

    public Set<Object> keys(String hash) {
        return new HashSet<>(hash(hash).keySet());
    }

    public void put(String hash, String key, String value) {
        hash(hash).put(key, value);
    }

    private Map<Object, Object> hash(String name) {
        return hashes.computeIfAbsent(name, n -> new HashMap<>());
    }
}
