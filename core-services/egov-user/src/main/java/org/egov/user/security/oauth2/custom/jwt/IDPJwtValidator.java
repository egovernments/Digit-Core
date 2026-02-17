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


    /**
     */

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
        return Arrays.stream(values)
                .filter(v -> v != null && !v.isEmpty())
                .findFirst()
                .orElse(null);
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
        Set<String> defaultRoles = getDefaultRoles(provider);

        if (claims == null || roleClaimKey == null || claims.get(roleClaimKey) == null) {
            return defaultRoles;
        }

        Object rolesObject = claims.get(roleClaimKey);
        if (!(rolesObject instanceof List)) {
            return defaultRoles;
        }

        @SuppressWarnings("unchecked")
        List<String> roles = (List<String>) rolesObject;
        Set<String> mappedRoles = roles.stream()
                .map(rolesMapping::get)
                .filter(Objects::nonNull)
                .flatMap(roleString -> Arrays.stream(roleString.split(",")).map(String::trim))
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());

        return mappedRoles.isEmpty() ? defaultRoles : mappedRoles;
    }

    /**
     * Gets default role codes from provider configuration.
     *
     * @param provider the OIDC provider configuration
     * @return set of default role codes, empty set if not configured
     */
    private Set<String> getDefaultRoles(AuthProperties.Provider provider) {
        if (provider.getDefaultRoleCodes() == null || provider.getDefaultRoleCodes().trim().isEmpty()) {
            return new HashSet<>();
        }
        return Arrays.stream(provider.getDefaultRoleCodes().split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }

    /**
     * Gets role mapping from provider configuration.
     *
     * @param provider the OIDC provider configuration
     * @return role mapping map, or empty map if not configured
     */
    private Map<String, String> getProviderRoleMapping(AuthProperties.Provider provider) {
        return provider.getRoleMapping() != null ? provider.getRoleMapping() : Collections.emptyMap();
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
     * Validates that provider has required configuration for JWT decoding.
     *
     * @param provider the provider to validate
     */
    private void validateProviderConfiguration(AuthProperties.Provider provider) {
        if (provider.getJwkSetUri() == null || provider.getJwkSetUri().trim().isEmpty()) {
        }
        if (provider.getIssuerUri() == null || provider.getIssuerUri().trim().isEmpty()) {
        }
    }

    /**
     *
     * @param provider the OIDC provider configuration
     * @return configured OAuth2TokenValidator
     */
    private OAuth2TokenValidator<Jwt> createJwtValidator(AuthProperties.Provider provider) {
        OAuth2TokenValidator<Jwt> timestampValidator = JwtValidators.createDefault();
        OAuth2TokenValidator<Jwt> issuerValidator = new MultiIssuerValidator(getAllowedIssuers(provider));
        
        List<OAuth2TokenValidator<Jwt>> validators = new java.util.ArrayList<>();
        validators.add(timestampValidator);
        validators.add(issuerValidator);
        
        }
        
        return new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(validators);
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

        // Disambiguate by audience when multiple providers share the same issuer
        return resolveProviderByAudience(issuerRaw, issuerMatches, tokenAudiences);
    }

    /**
     * Resolves provider from multiple issuer matches using audience disambiguation.
     *
     * @param issuerRaw the raw issuer claim for error messages
     * @param issuerMatches list of providers matching the issuer
     * @param tokenAudiences the audience claims from the token
     * @return the matching provider configuration
     */
    private AuthProperties.Provider resolveProviderByAudience(String issuerRaw, 
            List<AuthProperties.Provider> issuerMatches, List<String> tokenAudiences) {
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
        
        // Add primary issuer URI
        addNormalizedIssuer(issuers, provider.getIssuerUri());
        
        // Add issuer aliases
        if (provider.getIssuerAliases() != null) {
            provider.getIssuerAliases().stream()
                    .forEach(alias -> addNormalizedIssuer(issuers, alias));
        }
        
        return issuers;
    }

    /**
     * Normalizes and adds an issuer URI to the set if it's valid.
     *
     * @param issuers the set to add to
     * @param issuerUri the issuer URI to normalize and add
     */
    private void addNormalizedIssuer(Set<String> issuers, String issuerUri) {
        if (issuerUri == null) {
            return;
        }
        String normalized = normalizeIssuer(issuerUri);
        if (normalized != null && !normalized.isEmpty()) {
            issuers.add(normalized);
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
        return issuer.trim().replaceAll("/+$", "");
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
        if (providerAudiences == null || providerAudiences.isEmpty() 
                || tokenAudiences == null || tokenAudiences.isEmpty()) {
            return false;
        }
        
        Set<String> tokenSet = tokenAudiences.stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        
        return providerAudiences.stream()
                .filter(Objects::nonNull)
                .anyMatch(tokenSet::contains);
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
            if (token.getIssuer() == null) {
                return createFailureResult("Missing issuer (iss) in token");
            }
            
            String iss = token.getIssuer().toString();
            String normalized = iss.trim().replaceAll("/+$", "");
            
            if (allowedIssuersNormalized.contains(normalized)) {
                return OAuth2TokenValidatorResult.success();
            }
            
        }

        private OAuth2TokenValidatorResult createFailureResult(String message) {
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
            if (aud == null || aud.isEmpty()) {
                return createFailureResult("Missing audience (aud) in token");
            }
            
            boolean hasMatch = aud.stream()
                    .filter(Objects::nonNull)
                    .anyMatch(allowedAudiences::contains);
            
            if (hasMatch) {
                return OAuth2TokenValidatorResult.success();
            }
            
        }

        private OAuth2TokenValidatorResult createFailureResult(String message) {
            return OAuth2TokenValidatorResult.failure(error);
        }
    }
}
