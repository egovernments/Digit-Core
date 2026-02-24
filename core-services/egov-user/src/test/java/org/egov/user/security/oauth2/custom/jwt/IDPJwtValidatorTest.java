package org.egov.user.security.oauth2.custom.jwt;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.egov.user.config.AuthProperties;
import org.egov.user.config.OidcProviderSupplier;
import org.egov.user.domain.exception.sso.IdpJwtValidationException;
import org.egov.user.domain.exception.sso.OidcProviderConfigException;
import org.egov.user.web.contract.auth.OidcValidatedJwt;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.runners.MockitoJUnitRunner;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

import static org.mockito.Matchers.eq;

@RunWith(MockitoJUnitRunner.class)
public class IDPJwtValidatorTest {

        @Mock
        private AuthProperties authProperties;

        @Mock
        private OidcProviderSupplier oidcProviderSupplier;

        @Mock
        private ObjectMapper objectMapper;

        @Mock
        private JwtDecoder jwtDecoder;

        private IDPJwtValidator idpJwtValidator;

        @Before
        public void setup() {






        }

        @Test
        public void testSupports_Enabled() {
                AuthProperties.Oidc oidc = new AuthProperties.Oidc();
                oidc.setEnabled(true);
                when(authProperties.getOidc()).thenReturn(oidc);


                assertEquals(true, idpJwtValidator.supports("any"));
        }

        @Test
        public void testValidate_Success() {
                String token = "header.payload.signature";
                String issuer = "https://sts.windows.net/tenant-id/";

                String tenantId = "pb.amritsar";
                Map<String, String> roleMapping = new HashMap<>();
                roleMapping.put("AZURE_ROLE_1", "DIGIT_ROLE_1");

                when(authProperties.getProviders()).thenReturn(Collections.singletonList(provider));
                when(oidcProviderSupplier.getProviders()).thenReturn(Collections.singletonList(provider));

                // Inject mocked decoder into the decoders map

                Map<String, Object> claims = new HashMap<>();
                claims.put("iss", issuer);
                claims.put("sub", "user-guid");
                claims.put("roles", Collections.singletonList("AZURE_ROLE_1"));
                claims.put("tenantId", "pb.amritsar");
                claims.put("userType", "EMPLOYEE");

                Jwt jwt = new Jwt(token, Instant.now(), Instant.now().plusSeconds(3600),
                                Collections.singletonMap("alg", "RS256"), claims);

                // We need to bypass extractIssuerUnverified because it's hard to mock static
                // JWTParser
                // Instead of mocking static, let's use a token that has the issuer in its
                // payload if we can,
                // but extractIssuerUnverified uses JWTParser.parse(token).
                // Since I cannot mock static JWTParser easily without PowerMock,
                // and I don't want to use PowerMock, I will use a real-looking JWT token for
                // parsing if possible,
                // or I'll just accept that I might need to mock it.

                // Actually, JWTParser.parse(token) doesn't verify the signature.
                // I'll create a simple base64 encoded payload for the "issuer" field.
                String header = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9"; // {"alg":"HS256","typ":"JWT"}
                String payload = "eyJpc3MiOiJodHRwczovL3N0cy53aW5kb3dzLm5ldC90ZW5hbnQtaWQvIn0"; // {"iss":"https://sts.windows.net/tenant-id/"}
                String realLookingToken = header + "." + payload + ".signature";

                when(jwtDecoder.decode(realLookingToken)).thenReturn(jwt);

                OidcValidatedJwt result = idpJwtValidator.validate(realLookingToken, tenantId);

                assertNotNull(result);
                assertEquals("azure", result.getProviderId());
                assertEquals(tenantId, result.getTenantId());
                assertEquals(1, result.getRoles().size());
                assertEquals("DIGIT_ROLE_1", result.getRoles().iterator().next());
        }

        @Test
        public void testExtractRoles_MultiRoleSupport() {
                Map<String, String> roleMapping = new HashMap<>();
                roleMapping.put("AZURE_ADMIN", "SYSTEM_ADMINISTRATOR,SUPERUSER");
                roleMapping.put("AZURE_USER", "CITIZEN");

                Map<String, Object> claims = new HashMap<>();
                claims.put("tenantId", "pb.amritsar");
                claims.put("roles", Collections.singletonList("AZURE_ADMIN"));

                Set<String> roles = (Set<String>) ReflectionTestUtils.invokeMethod(idpJwtValidator, "extractRoles",
                                provider, claims);

                assertEquals(2, roles.size());
                org.junit.Assert.assertTrue(roles.contains("SYSTEM_ADMINISTRATOR"));
                org.junit.Assert.assertTrue(roles.contains("SUPERUSER"));
        }

        @Test
        public void testValidate_InvalidToken_ParseFailed_HasCorrectErrorCode() {
                AuthProperties.Oidc oidc = new AuthProperties.Oidc();
                oidc.setEnabled(true);
                when(authProperties.getOidc()).thenReturn(oidc);
                when(oidcProviderSupplier.getProviders()).thenReturn(Collections.emptyList());

                try {
                        idpJwtValidator.validate("not-a-valid-jwt", "pb.amritsar");
                        org.junit.Assert.fail("Expected IdpJwtValidationException");
                } catch (IdpJwtValidationException e) {
                        assertEquals(SsoErrorCodes.JWT_PARSE_FAILED, e.getErrorCode());
                }
        }

        @Test
        public void testValidate_UnknownIssuer_HasCorrectErrorCode() {
                String token = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJodHRwczovL3Vua25vd24uaXNzdWVyLmNvbS8ifQ.x";
                AuthProperties.Oidc oidc = new AuthProperties.Oidc();
                oidc.setEnabled(true);
                when(authProperties.getOidc()).thenReturn(oidc);
                when(oidcProviderSupplier.getProviders()).thenReturn(Collections.emptyList());

                try {
                        idpJwtValidator.validate(token, "pb.amritsar");
                        org.junit.Assert.fail("Expected OidcProviderConfigException");
                } catch (OidcProviderConfigException e) {
                        assertEquals(SsoErrorCodes.OIDC_PROVIDER_NOT_FOUND, e.getErrorCode());
                }
        }



                String issuer = "https://sts.windows.net/tenant-id/";
                String tenantId = "pb.amritsar";


                when(authProperties.getProviders()).thenReturn(Collections.singletonList(provider));
                when(oidcProviderSupplier.getProviders()).thenReturn(Collections.singletonList(provider));


                Map<String, Object> claims = new HashMap<>();
                claims.put("tenantId", tenantId);

                Set<String> roles = (Set<String>) ReflectionTestUtils.invokeMethod(idpJwtValidator, "extractRoles",
                                provider, claims);

                assertEquals(2, roles.size());
        }
}
