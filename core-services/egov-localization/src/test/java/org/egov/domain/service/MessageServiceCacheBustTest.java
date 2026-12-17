package org.egov.domain.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.egov.domain.model.AuthenticatedUser;
import org.egov.domain.model.Message;
import org.egov.domain.model.MessageIdentity;
import org.egov.domain.model.MessageSearchCriteria;
import org.egov.domain.model.Tenant;
import org.egov.persistence.repository.FakeRedisHashes;
import org.egov.persistence.repository.MessageCacheRepository;
import org.egov.persistence.repository.MessageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Real MessageService + real MessageCacheRepository over an in-memory Redis stand-in: after each kind of
 * write, a search (with or without a module) must return the new text, never the cached old one.
 */
class MessageServiceCacheBustTest {

    private static final Tenant TENANT = new Tenant("pb");
    private static final String LOCALE = "hi_IN";
    private static final AuthenticatedUser USER = new AuthenticatedUser(1L);

    private MessageRepository repository;
    private MessageService service;
    /** What the "database" currently holds: key = module (or "" for a module-less read), value = text of code A. */
    private final Map<String, String> database = new ConcurrentHashMap<>();

    @BeforeEach
    void setUp() {
        repository = mock(MessageRepository.class);
        FakeRedisHashes redis = new FakeRedisHashes();
        service = new MessageService(repository, new MessageCacheRepository(redis.template, new ObjectMapper()));
        when(repository.findByTenantIdAndLocaleAndModule(any(), anyString(), any())).thenAnswer(invocation -> {
            Tenant tenant = invocation.getArgument(0);
            String module = invocation.getArgument(2);
            if (!TENANT.equals(tenant)) {
                return Collections.emptyList();
            }
            List<Message> rows = new ArrayList<>();
            for (String m : module == null || module.isBlank() ? database.keySet() : Arrays.asList(module.split(","))) {
                if (database.containsKey(m)) {
                    rows.add(message("A", m, database.get(m)));
                }
            }
            return rows;
        });
    }

    private static Message message(String code, String module, String text) {
        return Message.builder().message(text).messageIdentity(MessageIdentity.builder().code(code).module(module)
                .locale(LOCALE).tenant(TENANT).build()).build();
    }

    private List<String> search(String module) {
        List<String> texts = new ArrayList<>();
        service.getFilteredMessages(MessageSearchCriteria.builder().locale(LOCALE).tenantId(TENANT).module(module).build())
                .forEach(m -> texts.add(m.getModule() + "=" + m.getMessage()));
        return texts;
    }

    private void seedAndWarmCaches() {
        database.put("m1", "old1");
        database.put("m2", "old2");
        assertEquals(Arrays.asList("m1=old1", "m2=old2"), sorted(search(null)));   // fills the module-less keys
        assertEquals(Collections.singletonList("m1=old1"), search("m1"));           // fills the module keys
        assertEquals(Collections.singletonList("m2=old2"), search("m2"));
    }

    private static List<String> sorted(List<String> list) {
        List<String> copy = new ArrayList<>(list);
        Collections.sort(copy);
        return copy;
    }

    @Test
    void upsert_of_one_module_is_visible_to_a_search_without_module_and_with_module() {
        seedAndWarmCaches();
        database.put("m1", "new1");

        service.upsert(TENANT, Collections.singletonList(message("A", "m1", "new1")), USER);

        assertEquals(Arrays.asList("m1=new1", "m2=old2"), sorted(search(null)));
        assertEquals(Collections.singletonList("m1=new1"), search("m1"));
    }

    @Test
    void upsert_of_several_modules_in_one_request_clears_all_of_them() {
        seedAndWarmCaches();
        database.put("m1", "new1");
        database.put("m2", "new2");

        service.upsert(TENANT, Arrays.asList(message("A", "m1", "new1"), message("A", "m2", "new2")), USER);

        assertEquals(Arrays.asList("m1=new1", "m2=new2"), sorted(search(null)));
        assertEquals(Collections.singletonList("m1=new1"), search("m1"));
        assertEquals(Collections.singletonList("m2=new2"), search("m2"));
    }

    @Test
    void create_of_several_modules_is_visible_to_every_search() {
        seedAndWarmCaches();
        database.put("m1", "new1");
        database.put("m2", "new2");

        service.create(TENANT, Arrays.asList(message("A", "m1", "new1"), message("A", "m2", "new2")), USER);

        assertEquals(Arrays.asList("m1=new1", "m2=new2"), sorted(search(null)));
        assertEquals(Collections.singletonList("m1=new1"), search("m1"));
        assertEquals(Collections.singletonList("m2=new2"), search("m2"));
    }

    @Test
    void update_is_visible_to_a_search_without_module_and_with_module() {
        seedAndWarmCaches();
        database.put("m2", "new2");

        service.updateMessagesForModule(TENANT, Collections.singletonList(message("A", "m2", "new2")), USER);

        assertEquals(Arrays.asList("m1=old1", "m2=new2"), sorted(search(null)));
        assertEquals(Collections.singletonList("m2=new2"), search("m2"));
    }

    @Test
    void delete_is_visible_to_a_search_without_module_and_with_module() {
        seedAndWarmCaches();
        database.remove("m1");

        service.delete(Collections.singletonList(message("A", "m1", "old1").getMessageIdentity()));

        assertEquals(Collections.singletonList("m2=old2"), search(null));
        assertEquals(Collections.emptyList(), search("m1"));
    }

    @Test
    void delete_of_several_modules_in_one_request_clears_all_of_them() {
        seedAndWarmCaches();
        database.clear();

        service.delete(Arrays.asList(message("A", "m1", "x").getMessageIdentity(), message("A", "m2", "x").getMessageIdentity()));

        assertEquals(Collections.emptyList(), search(null));
        assertEquals(Collections.emptyList(), search("m1"));
        assertEquals(Collections.emptyList(), search("m2"));
    }
}
