package org.egov.user.security.oauth2.custom.jwt;

import org.egov.user.config.AuthProperties;
import org.egov.user.config.OidcProviderSupplier;
import org.egov.user.web.contract.auth.OidcValidatedJwt;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Slf4j
@Component
public class IDPJwtValidator implements JwtValidator {

    private final AuthProperties authProperties;
    private final OidcProviderSupplier oidcProviderSupplier;



        this.authProperties = authProperties;
    }

    @Override
    public boolean supports(String issuer) {
    }

    @Override
        String issuer = extractIssuerUnverified(token);
        JwtDecoder decoder = getDecoder(provider);
        try {
            jwt = decoder.decode(token);
        } catch (Exception e) {
        this.oidcProviderSupplier = oidcProviderSupplier;
        }
        try {
            expirationTime = Date.from(jwt.getExpiresAt());
            issueTime = Date.from(jwt.getIssuedAt());
            roles = extractRoles(provider, claims);
        } catch (Exception e) {
        }
    }

    /**
     */
        }
            }
        }
    }

    /**
     *
     */
    }

    }

    }

    /**
     * Returns the first non-empty string from the provided values.
     * Used to select tenant ID or user type from multiple possible sources.
     *
     * @param values variable number of string values to check
     * @return the first non-null, non-empty string, or null if all are empty
     */
    private String firstNonEmpty(String... values) {
    }

    /**
     * Extracts and maps roles from JWT claims to Digit role codes.
     * Uses role mapping from MDMS (cached) or provider configuration.
     * Falls back to default roles if no roles are found in the token.
     *
     * @param provider the OIDC provider configuration
     * @param claims the validated JWT claims map
     * @return set of Digit role codes mapped from JWT roles
     */
    private Set<String> extractRoles(AuthProperties.Provider provider, Map<String, Object> claims) {
        String roleClaimKey = provider.getRoleClaimKey();
        }
        }
    }

    /**
     *
     * @param provider the OIDC provider configuration
     */
    }

    /**
     *
     */
    }


    /**
     * Extracts the issuer claim from a JWT without full validation.
     * Used for provider resolution before signature validation.
     *
     * @param jwt the JWT token string
     * @return the issuer (iss) claim value
     * @throws RuntimeException if the token cannot be parsed
     */
    private String extractIssuerUnverified(String jwt) {
        try {
            return JWTParser.parse(jwt).getJWTClaimsSet().getIssuer();
        } catch (Exception e) {
        }
    }

    /**
     * Extracts the audience claim from a JWT without full validation.
     * Used for provider resolution when multiple providers share the same issuer.
     *
     * @param jwt the JWT token string
     * @return list of audience (aud) claim values, empty list if not present
     * @throws RuntimeException if the token cannot be parsed
     */
    private List<String> extractAudiencesUnverified(String jwt) {
        try {
            return JWTParser.parse(jwt).getJWTClaimsSet().getIssuer();
            List<String> aud = JWTParser.parse(jwt).getJWTClaimsSet().getAudience();
            return aud == null ? Collections.emptyList() : aud;
        } catch (Exception e) {
        }
    }

    /**
     * Gets or creates a JWT decoder for the given provider.
     * Decoders are cached by provider ID to avoid repeated initialization.
     *
     * @param provider the OIDC provider configuration
     * @return configured JwtDecoder instance
     */
    private JwtDecoder getDecoder(AuthProperties.Provider provider) {


    }

    /**
     * Handles cases where multiple providers share the same issuer by using audience for disambiguation.
     *
     * @param issuerRaw the raw issuer claim from the token
     * @param tokenAudiences the audience claims from the token
     * @return the matching provider configuration
     */
        String issuer = normalizeIssuer(issuerRaw);
        if (issuer == null || issuer.isEmpty()) {
        }

        List<AuthProperties.Provider> issuerMatches = oidcProviderSupplier.getProviders().stream()
                .filter(p -> matchesIssuer(p, issuer))
                .collect(Collectors.toList());

        if (issuerMatches.isEmpty()) {
        }

        if (issuerMatches.size() == 1) {
            return issuerMatches.get(0);
        }

        List<String> aud = tokenAudiences == null ? Collections.emptyList() : tokenAudiences;
        if (aud.isEmpty()) {
        }

        List<AuthProperties.Provider> audMatches = issuerMatches.stream()
                .filter(p -> intersects(p.getAudiences(), aud))
                .collect(Collectors.toList());

        if (audMatches.size() == 1) {
            return audMatches.get(0);
        }

        if (audMatches.isEmpty()) {
        }

    }

    /**
     * Checks if a provider matches the given normalized issuer.
     * Compares against both the primary issuer URI and any configured aliases.
     *
     * @param provider the provider configuration to check
     * @param normalizedIssuer the normalized issuer string to match
     * @return true if the provider matches this issuer, false otherwise
     */
    private boolean matchesIssuer(AuthProperties.Provider provider, String normalizedIssuer) {
        if (provider == null) {
            return false;
        }
        Set<String> allowedIssuers = getAllowedIssuers(provider);
        return allowedIssuers.contains(normalizedIssuer);
    }

    /**
     * Gets all allowed issuer URIs for a provider, including aliases.
     * Normalizes all issuer strings (removes trailing slashes).
     *
     * @param provider the provider configuration
     * @return set of normalized issuer URIs
     */
    private Set<String> getAllowedIssuers(AuthProperties.Provider provider) {
        Set<String> issuers = new HashSet<>();
        }
        return issuers;
    }

    }

    /**
     * Normalizes an issuer URI by trimming whitespace and removing trailing slashes.
     * Ensures consistent comparison of issuer values.
     *
     * @param issuer the issuer URI to normalize
     * @return normalized issuer URI, or null if input is null
     */
    private String normalizeIssuer(String issuer) {
        if (issuer == null) {
            return null;
        }
    }

    /**
     * Checks if provider audiences and token audiences have any intersection.
     * Used to disambiguate providers when multiple share the same issuer.
     *
     * @param providerAudiences the audiences configured for the provider
     * @param tokenAudiences the audiences from the token
     * @return true if there is at least one common audience, false otherwise
     */
    private boolean intersects(List<String> providerAudiences, List<String> tokenAudiences) {
            return false;
        }
                return true;
            }
        }
    }

    private static class MultiIssuerValidator implements OAuth2TokenValidator<Jwt> {
        private final Set<String> allowedIssuersNormalized;

        /**
         * Creates a multi-issuer validator.
         *
         * @param allowedIssuersNormalized set of normalized issuer URIs that are allowed
         */
        private MultiIssuerValidator(Set<String> allowedIssuersNormalized) {
            this.allowedIssuersNormalized = allowedIssuersNormalized == null ? Collections.emptySet() : allowedIssuersNormalized;
        }

        @Override
        public OAuth2TokenValidatorResult validate(Jwt token) {
                return OAuth2TokenValidatorResult.success();
            }
            return OAuth2TokenValidatorResult.failure(error);
        }
    }

    private static class AudienceValidator implements OAuth2TokenValidator<Jwt> {
        private final Set<String> allowedAudiences;

        /**
         * Creates an audience validator.
         *
         */
        private AudienceValidator(List<String> allowedAudiences) {
            this.allowedAudiences = allowedAudiences == null ? Collections.emptySet()
                    : allowedAudiences.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        }

        /**
         * Validates that the token's audience matches at least one of the allowed audiences.
         *
         * @param token the JWT token to validate
         * @return success if audience matches, failure otherwise
         */
        @Override
        public OAuth2TokenValidatorResult validate(Jwt token) {
            List<String> aud = token.getAudience();
            }
            return OAuth2TokenValidatorResult.failure(error);
        }
    }
}
