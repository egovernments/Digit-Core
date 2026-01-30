package org.egov.user.security.oauth2.custom.jwt;

import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Slf4j
@Component
public class IDPJwtValidator implements JwtValidator {

    private final AuthProperties authProperties;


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


    private Set<String> extractRoles(AuthProperties.Provider provider, Map<String, Object> claims) {
        String roleClaimKey = provider.getRoleClaimKey();
        }
    private String extractIssuerUnverified(String jwt) {
        try {
            return JWTParser.parse(jwt).getJWTClaimsSet().getIssuer();
        }
    }


    private String extractIssuerUnverified(String jwt) {
        try {
            return JWTParser.parse(jwt).getJWTClaimsSet().getIssuer();
        }
    }

    }

            }
        }
    }
}
