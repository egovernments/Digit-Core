package org.egov.id.config;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/** Checks which cache manager CacheConfig builds for each value of the TTL setting. */
class CacheConfigTest {

    private CacheManager build(String property, String envName, String value) {
        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext()) {
            if (property != null) {
                ctx.getEnvironment().getPropertySources()
                        .addFirst(new MapPropertySource("test", Map.of(property, value)));
            }
            if (envName != null) {
                ctx.getEnvironment().getPropertySources()
                        .addFirst(new SystemEnvironmentPropertySource("testEnv", Map.of(envName, value)));
            }
            ctx.register(CacheConfig.class);
            ctx.refresh();
            return ctx.getBean(CacheManager.class);
        }
    }

    @Test
    void notSet_cacheIsOff() {
        assertInstanceOf(NoOpCacheManager.class, build(null, null, null));
    }

    @Test
    void zero_cacheIsOff() {
        assertInstanceOf(NoOpCacheManager.class, build("idgen.mdms.cache.ttl.minutes", null, "0"));
    }

    @Test
    void positive_cacheIsOn() {
        assertInstanceOf(CaffeineCacheManager.class, build("idgen.mdms.cache.ttl.minutes", null, "60"));
    }

    @Test
    void environmentVariable_turnsCacheOn() {
        assertInstanceOf(CaffeineCacheManager.class,
                build(null, "IDGEN_MDMS_CACHE_TTL_MINUTES", "60"));
    }
}
