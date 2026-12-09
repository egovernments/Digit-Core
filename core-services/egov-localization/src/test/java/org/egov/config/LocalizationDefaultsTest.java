package org.egov.config;

import org.egov.consumer.LocalizationUpsertListener;
import org.egov.domain.service.MessageService;
import org.egov.persistence.repository.MessageCacheRepository;
import org.egov.persistence.repository.MessageJpaRepository;
import org.egov.persistence.repository.MessageRepository;
import org.egov.producer.LocalizationProducer;
import org.egov.tracer.model.CustomException;
import org.egov.web.controller.MessageController;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.requestreply.ReplyingKafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.egov.domain.model.Tenant;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** With nothing set, localization behaves like master: no queue, no search limit, no cache size cap. */
class LocalizationDefaultsTest {

    private static Properties applicationProperties() throws IOException {
        // read the real main file; src/test/resources has its own application.properties that shadows it on the classpath
        Properties p = new Properties();
        try (FileInputStream in = new FileInputStream("src/main/resources/application.properties")) {
            p.load(in);
        }
        return p;
    }

    @Test
    void the_shipped_application_properties_have_the_three_switches_off() throws IOException {
        Properties p = applicationProperties();

        assertEquals("false", p.getProperty("localization.upsert.async.enabled"));
        assertEquals("0", p.getProperty("localization.search.module.absent.max.messages"));
        assertEquals("0", p.getProperty("localization.cache.max.entry.bytes"));
    }

    @Test
    void the_code_defaults_are_off_when_the_properties_are_missing() {
        new ApplicationContextRunner()
                .withBean(MessageService.class, () -> mock(MessageService.class))
                .withBean(MessageJpaRepository.class, () -> mock(MessageJpaRepository.class))
                .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
                .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withUserConfiguration(MessageController.class, MessageRepository.class, MessageCacheRepository.class)
                .run(context -> {
                    assertEquals(false, ReflectionTestUtils.getField(context.getBean(MessageController.class), "asyncUpsertEnabled"));
                    assertEquals(0L, ReflectionTestUtils.getField(context.getBean(MessageRepository.class), "moduleAbsentMaxMessages"));
                    assertEquals(0L, ReflectionTestUtils.getField(context.getBean(MessageCacheRepository.class), "maxCacheEntryBytes"));
                });
    }

    @Test
    void the_hcm_environment_values_turn_the_three_switches_on_over_the_file_defaults() throws IOException {
        Properties file = applicationProperties();
        new ApplicationContextRunner()
                .withInitializer(context -> {
                    // same names HCM production sets as environment variables
                    context.getEnvironment().getPropertySources().addFirst(new SystemEnvironmentPropertySource(
                            StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, Map.of(
                            "LOCALIZATION_UPSERT_ASYNC_ENABLED", "true",
                            "LOCALIZATION_SEARCH_MODULE_ABSENT_MAX_MESSAGES", "200000",
                            "LOCALIZATION_CACHE_MAX_ENTRY_BYTES", "10485760")));
                    context.getEnvironment().getPropertySources().addLast(new PropertiesPropertySource("application", file));
                })
                .withBean(MessageService.class, () -> mock(MessageService.class))
                .withBean(MessageJpaRepository.class, () -> mock(MessageJpaRepository.class))
                .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
                .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withUserConfiguration(MessageController.class, MessageRepository.class, MessageCacheRepository.class)
                .run(context -> {
                    assertEquals(true, ReflectionTestUtils.getField(context.getBean(MessageController.class), "asyncUpsertEnabled"));
                    assertEquals(200000L, ReflectionTestUtils.getField(context.getBean(MessageRepository.class), "moduleAbsentMaxMessages"));
                    assertEquals(10485760L, ReflectionTestUtils.getField(context.getBean(MessageCacheRepository.class), "maxCacheEntryBytes"));
                });
    }

    private ApplicationContextRunner queueBeans() {
        return new ApplicationContextRunner()
                .withBean(ReplyingKafkaTemplate.class, () -> mock(ReplyingKafkaTemplate.class))
                .withBean(MessageService.class, () -> mock(MessageService.class))
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withUserConfiguration(LocalizationProducer.class, LocalizationUpsertListener.class);
    }

    @Test
    void no_queue_beans_without_the_flag() {
        queueBeans().run(context -> {
            assertFalse(context.containsBean("localizationProducer"));
            assertFalse(context.containsBean("localizationUpsertListener"));
        });
    }

    @Test
    void no_queue_beans_with_the_shipped_file_alone() throws IOException {
        Properties file = applicationProperties();
        queueBeans()
                .withInitializer(context -> context.getEnvironment().getPropertySources()
                        .addLast(new PropertiesPropertySource("application", file)))
                .run(context -> {
                    assertFalse(context.containsBean("localizationProducer"));
                    assertFalse(context.containsBean("localizationUpsertListener"));
                });
    }

    @Test
    void queue_beans_exist_when_the_hcm_environment_variable_is_set_over_the_file() throws IOException {
        Properties file = applicationProperties();
        queueBeans()
                .withInitializer(context -> {
                    context.getEnvironment().getPropertySources().addFirst(new SystemEnvironmentPropertySource(
                            StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                            Map.of("LOCALIZATION_UPSERT_ASYNC_ENABLED", "true")));
                    context.getEnvironment().getPropertySources().addLast(new PropertiesPropertySource("application", file));
                })
                .run(context -> {
                    assertTrue(context.containsBean("localizationProducer"));
                    assertTrue(context.containsBean("localizationUpsertListener"));
                });
    }

    @Test
    void the_kafka_wiring_config_is_switched_by_the_same_flag_and_is_off_when_it_is_missing() {
        Stream.of(LocalizationConsumerConfig.class, LocalizationProducer.class, LocalizationUpsertListener.class)
                .forEach(type -> {
                    ConditionalOnProperty condition = type.getAnnotation(ConditionalOnProperty.class);
                    assertEquals("localization.upsert.async.enabled", condition.name()[0]);
                    assertEquals("true", condition.havingValue());
                    assertFalse(condition.matchIfMissing());
                });
    }

    // ---- 0 really means off ----

    @Test
    void a_module_less_search_with_the_limit_at_zero_does_not_even_count_the_rows() {
        MessageJpaRepository jpa = mock(MessageJpaRepository.class);
        when(jpa.find("pb", "hi_IN")).thenReturn(Stream.empty());
        MessageRepository repository = new MessageRepository(jpa, mock(JdbcTemplate.class));
        ReflectionTestUtils.setField(repository, "moduleAbsentMaxMessages", 0L);

        assertTrue(repository.findByTenantIdAndLocaleAndModule(new Tenant("pb"), "hi_IN", null).isEmpty());

        verify(jpa, never()).countByTenantIdAndLocale("pb", "hi_IN");
    }

    @Test
    void a_module_less_search_is_refused_only_when_the_count_is_above_a_positive_limit() {
        MessageJpaRepository jpa = mock(MessageJpaRepository.class);
        when(jpa.find("pb", "hi_IN")).thenReturn(Stream.empty());
        MessageRepository repository = new MessageRepository(jpa, mock(JdbcTemplate.class));
        ReflectionTestUtils.setField(repository, "moduleAbsentMaxMessages", 10L);

        when(jpa.countByTenantIdAndLocale("pb", "hi_IN")).thenReturn(10L);
        assertTrue(repository.findByTenantIdAndLocaleAndModule(new Tenant("pb"), "hi_IN", "").isEmpty());

        when(jpa.countByTenantIdAndLocale("pb", "hi_IN")).thenReturn(11L);
        CustomException e = assertThrows(CustomException.class,
                () -> repository.findByTenantIdAndLocaleAndModule(new Tenant("pb"), "hi_IN", null));
        assertEquals("LOCALIZATION_MODULE_REQUIRED", e.getCode());
    }
}
