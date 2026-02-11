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

        }
            }
        }
    }

    }

    }

    private Set<String> extractRoles(AuthProperties.Provider provider, Map<String, Object> claims) {
        String roleClaimKey = provider.getRoleClaimKey();
        }
        }
    }


    private String extractIssuerUnverified(String jwt) {
        try {
            return JWTParser.parse(jwt).getJWTClaimsSet().getIssuer();
        } catch (Exception e) {
        }
    }


    private String extractIssuerUnverified(String jwt) {
    private List<String> extractAudiencesUnverified(String jwt) {
        try {
            return JWTParser.parse(jwt).getJWTClaimsSet().getIssuer();
            List<String> aud = JWTParser.parse(jwt).getJWTClaimsSet().getAudience();
            return aud == null ? Collections.emptyList() : aud;
        } catch (Exception e) {
        }
    }

    private JwtDecoder getDecoder(AuthProperties.Provider provider) {


    }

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

    private boolean matchesIssuer(AuthProperties.Provider provider, String normalizedIssuer) {
        if (provider == null) {
            return false;
        }
        Set<String> allowedIssuers = getAllowedIssuers(provider);
        return allowedIssuers.contains(normalizedIssuer);
    }

    private Set<String> getAllowedIssuers(AuthProperties.Provider provider) {
        Set<String> issuers = new HashSet<>();
        }
        return issuers;
    }

    private String normalizeIssuer(String issuer) {
        if (issuer == null) {
            return null;
        }
    }

    private boolean intersects(List<String> providerAudiences, List<String> tokenAudiences) {
            return false;
        }
                return true;
            }
        }
    }

    private static class MultiIssuerValidator implements OAuth2TokenValidator<Jwt> {
        private final Set<String> allowedIssuersNormalized;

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

        private AudienceValidator(List<String> allowedAudiences) {
            this.allowedAudiences = allowedAudiences == null ? Collections.emptySet()
                    : allowedAudiences.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        }

        @Override
        public OAuth2TokenValidatorResult validate(Jwt token) {
            List<String> aud = token.getAudience();
            }
            return OAuth2TokenValidatorResult.failure(error);
        }
    }
}
