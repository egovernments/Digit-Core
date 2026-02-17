package org.egov.user.security.oauth2.custom.jwt;

import com.nimbusds.jwt.JWT;
import com.nimbusds.jwt.JWTParser;
import org.egov.user.web.contract.auth.OidcValidatedJwt;
import org.springframework.stereotype.Component;

@Component
public class JwtValidationService {

    private final List<JwtValidator> validators;

    public JwtValidationService(List<JwtValidator> validators) {
        this.validators = validators;
    }

    /**
     * Validates a JWT token by selecting the appropriate validator based on the issuer
     * and delegating validation to it.
     *
     * @param token the JWT token string to validate
     * @return validated JWT with extracted claims
     */
        String issuer = extractIssuer(token);

        return validators.stream()
                .filter(v -> v.supports(issuer))
                .findFirst()
    }

    /**
     * Extracts the issuer claim from a JWT token without full validation.
     *
     * @param token the JWT token string
     * @return the issuer (iss) claim value
     */
    private String extractIssuer(String token) {
        try {
            JWT jwt = JWTParser.parse(token);
            return jwt.getJWTClaimsSet().getIssuer();
        } catch (Exception e) {
        }
    }
}
