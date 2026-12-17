package org.egov.persistence.repository;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.egov.domain.model.Message;
import org.egov.domain.model.MessageIdentity;
import org.egov.domain.model.Tenant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageCacheRepositoryBustTest {

    private static final String RAW = "messages";
    private static final String COMPUTED = "computedMessages";

    private FakeRedisHashes redis;
    private MessageCacheRepository cache;

    @BeforeEach
    void setUp() {
        redis = new FakeRedisHashes();
        cache = new MessageCacheRepository(redis.template, new ObjectMapper());
    }

    @Test
    void a_write_clears_the_module_less_raw_key_and_the_module_less_computed_key() {
        redis.put(RAW, "hi_IN:pb", "old");
        redis.put(COMPUTED, "hi_IN:pb", "old");

        cache.bustCacheEntry("hi_IN", new Tenant("pb"), "rainmaker-pgr");

        assertFalse(redis.keys(RAW).contains("hi_IN:pb"));
        assertFalse(redis.keys(COMPUTED).contains("hi_IN:pb"));
    }

    @Test
    void a_write_with_one_module_clears_the_module_keys_that_contain_it_and_keeps_the_others() {
        redis.put(RAW, "hi_IN:pb:rainmaker-pgr", "x");
        redis.put(RAW, "hi_IN:pb:rainmaker-common,rainmaker-pgr", "x");
        redis.put(RAW, "hi_IN:pb:rainmaker-common", "x");
        redis.put(COMPUTED, "hi_IN:pb:rainmaker-pgr", "x");

        cache.bustCacheEntry("hi_IN", new Tenant("pb"), "rainmaker-pgr");

        assertEquals(Collections.singleton("hi_IN:pb:rainmaker-common"), redis.keys(RAW));
        assertTrue(redis.keys(COMPUTED).isEmpty());
    }

    @Test
    void a_write_without_a_single_module_clears_every_module_key_of_the_tenant_and_locale_only() {
        redis.put(RAW, "hi_IN:pb", "x");
        redis.put(RAW, "hi_IN:pb:m1", "x");
        redis.put(RAW, "hi_IN:pb:m2,m3", "x");
        redis.put(RAW, "en_IN:pb:m1", "x");          // other locale
        redis.put(RAW, "hi_IN:pb.amritsar:m1", "x"); // other tenant (raw entries are per tenant)

        cache.bustCacheEntry("hi_IN", new Tenant("pb"), null);

        assertEquals(new java.util.HashSet<Object>(List.of("en_IN:pb:m1", "hi_IN:pb.amritsar:m1")), redis.keys(RAW));
    }

    @Test
    void a_blank_module_is_treated_like_no_module() {
        redis.put(RAW, "hi_IN:pb:m1", "x");

        cache.bustCacheEntry("hi_IN", new Tenant("pb"), " ");

        assertTrue(redis.keys(RAW).isEmpty());
    }

    @Test
    void a_write_to_a_parent_tenant_clears_computed_keys_of_its_sub_tenants_and_their_module_keys() {
        redis.put(COMPUTED, "hi_IN:pb", "x");
        redis.put(COMPUTED, "hi_IN:pb.amritsar", "x");
        redis.put(COMPUTED, "hi_IN:pb.amritsar:m1", "x");
        redis.put(COMPUTED, "hi_IN:up", "x");

        cache.bustCacheEntry("hi_IN", new Tenant("pb"), "m2");

        assertEquals(Collections.singleton("hi_IN:up"), redis.keys(COMPUTED));
    }

    @Test
    void a_write_to_the_default_tenant_clears_all_computed_keys() {
        redis.put(COMPUTED, "hi_IN:pb", "x");
        redis.put(COMPUTED, "en_IN:up:m1", "x");

        cache.bustCacheEntry("en_IN", new Tenant("default"), "m1");

        assertTrue(redis.keys(COMPUTED).isEmpty());
    }

    // ---- cache max entry bytes: 0 means off ----

    private static List<Message> messages(int count, int textLength) {
        String text = "x".repeat(textLength);
        java.util.ArrayList<Message> list = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(Message.builder().message(text).messageIdentity(MessageIdentity.builder().code("c" + i)
                    .module("m").locale("en_IN").tenant(new Tenant("pb")).build()).build());
        }
        return list;
    }

    @Test
    void with_the_cap_at_zero_a_big_entry_is_cached_and_read_back_without_asking_redis_for_its_size() {
        ReflectionTestUtils.setField(cache, "maxCacheEntryBytes", 0L);

        cache.cacheMessages("en_IN", new Tenant("pb"), messages(5, 2000), "m");
        List<Message> back = cache.getMessages("en_IN", new Tenant("pb"), "m");

        assertEquals(5, back.size());
        assertEquals(0, redis.lengthOfValueCalls);
    }

    @Test
    void with_a_cap_a_big_entry_is_not_cached() {
        ReflectionTestUtils.setField(cache, "maxCacheEntryBytes", 1000L);

        cache.cacheMessages("en_IN", new Tenant("pb"), messages(5, 2000), "m");

        assertNull(cache.getMessages("en_IN", new Tenant("pb"), "m"));
        assertTrue(redis.keys(RAW).isEmpty());
    }

    @Test
    void with_a_cap_an_oversized_entry_already_in_redis_is_evicted_and_read_as_a_miss() {
        ReflectionTestUtils.setField(cache, "maxCacheEntryBytes", 1000L);
        redis.put(RAW, "en_IN:pb:m", "y".repeat(5000));

        assertNull(cache.getMessages("en_IN", new Tenant("pb"), "m"));
        assertTrue(redis.keys(RAW).isEmpty());
        assertEquals(1, redis.lengthOfValueCalls);
    }
}
