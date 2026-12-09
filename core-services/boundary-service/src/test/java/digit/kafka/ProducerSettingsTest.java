package digit.kafka;

import java.util.Map;

import org.apache.kafka.clients.producer.ProducerConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Reads the real application.properties and checks the Kafka producer settings: retries, linger.ms and
 * max.block.ms are left at Kafka's own defaults, and can be set through environment variables.
 */
class ProducerSettingsTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(Config.class);

    @EnableConfigurationProperties(KafkaProperties.class)
    static class Config {
    }

    @Test
    void defaults_retriesLingerAndMaxBlockAreKafkaDefaults() {
        runner.run(ctx -> {
            Map<String, Object> props = ctx.getBean(KafkaProperties.class).buildProducerProperties();
            assertFalse(props.containsKey(ProducerConfig.RETRIES_CONFIG));
            assertFalse(props.containsKey(ProducerConfig.LINGER_MS_CONFIG));
            assertFalse(props.containsKey(ProducerConfig.MAX_BLOCK_MS_CONFIG));

            Map<String, Object> kafkaDefaults = ProducerConfig.configDef().defaultValues();
            ProducerConfig effective = new ProducerConfig(props);
            for (String key : new String[] {ProducerConfig.RETRIES_CONFIG, ProducerConfig.LINGER_MS_CONFIG,
                    ProducerConfig.MAX_BLOCK_MS_CONFIG, ProducerConfig.BATCH_SIZE_CONFIG,
                    ProducerConfig.BUFFER_MEMORY_CONFIG}) {
                assertEquals(kafkaDefaults.get(key), effective.values().get(key), key);
            }
        });
    }

    @Test
    void environmentVariables_setRetriesLingerAndMaxBlock() {
        // Same property source name as the real process environment, so Spring maps env var names the same way.
        runner.withInitializer(ctx -> ctx.getEnvironment().getPropertySources().replace("systemEnvironment",
                new SystemEnvironmentPropertySource("systemEnvironment", Map.of(
                        "SPRING_KAFKA_PRODUCER_RETRIES", "3",
                        "SPRING_KAFKA_PRODUCER_PROPERTIES_LINGER_MS", "1",
                        "SPRING_KAFKA_PRODUCER_PROPERTIES_MAX_BLOCK_MS", "15000"))))
                .run(ctx -> {
                    ProducerConfig effective = new ProducerConfig(
                            ctx.getBean(KafkaProperties.class).buildProducerProperties());
                    assertEquals(3, effective.getInt(ProducerConfig.RETRIES_CONFIG));
                    assertEquals(1L, effective.getLong(ProducerConfig.LINGER_MS_CONFIG));
                    assertEquals(15000L, effective.getLong(ProducerConfig.MAX_BLOCK_MS_CONFIG));
                });
    }
}
