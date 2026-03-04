package org.egov.user.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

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
        /**
         * Source of OIDC provider list: "static" (from auth.providers) or "mdms" (from MDMS master).
         * When "mdms", provider config is fetched from MDMS and works for any OIDC IdP (Azure, Google, etc.).
         */
        private String providersSource = OidcConfigConstants.PROVIDERS_SOURCE_STATIC;
    }

    @Getter
    public static class Provider {
        /**
         * Optional alternate issuer values for the same provider.
         * Useful when an IdP can emit tokens with multiple valid issuer formats
         * (e.g. Azure AD v1 vs v2 issuer strings).
         *
         * Property: auth.providers[i].issuer-aliases[0..n]
         */
        /**
         * IdP-specific graph/MFA enrichment service type: "azure" (Microsoft Graph), "none", or custom.
         * Property: auth.providers[i].graph-service-type
         */
        /**
         * Azure AD resource ID (UUID) of the app whose app role assignments are checked for IdP user validation.
         * Property: auth.providers[i].graph-app-resource-id
         */
        /**
         * IdP-specific validator for username/password login: when user has non-LOCAL authProvider,
         * this validator checks if the user still has access at the IdP. "none" = skip validation.
         * Property: auth.providers[i].idp-user-validator-type
         */


        }

        }

        }


        }
    }
}
