package org.egov.user.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "auth")
public class AuthProperties {
    private Oidc oidc = new Oidc();

    private List<Provider> providers = new ArrayList<>();

    @Getter
    @Setter
    public static class Oidc {
        private boolean enabled = false;
    }

    @Getter


        }

        }
    }
}
