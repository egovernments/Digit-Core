package org.egov.user.security.oauth2.custom.jwt;

import org.egov.common.utils.MultiStateInstanceUtil;
import org.egov.user.config.AuthProperties;
import org.egov.user.config.OidcProviderSupplier;
import org.egov.user.config.SsoDefaultPasswordResolver;
import org.egov.user.domain.exception.sso.TokenReplayException;
import org.egov.user.domain.model.Role;
import org.egov.user.domain.model.User;
import org.egov.user.domain.model.enums.UserType;
import org.egov.user.domain.service.SsoUserPersistenceService;
import org.egov.user.domain.service.UserService;
import org.egov.user.domain.service.utils.EncryptionDecryptionUtil;
import org.egov.user.persistence.repository.UserIdpDetailsRepository;
import org.egov.user.security.oauth2.custom.service.impl.NoOpGraphService;
import org.egov.user.utils.HrmsUserUtil;
import org.egov.user.web.contract.auth.OidcValidatedJwt;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.runners.MockitoJUnitRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.Authentication;

import java.util.*;

import static org.junit.Assert.*;
import static org.mockito.Matchers.*;
import static org.mockito.Mockito.*;

/**
 * jwt_exchange login through the real persistence service and repository, with the two
 * IDP tables kept in memory, to check which IdP tokens are accepted again.
 */
@RunWith(MockitoJUnitRunner.class)
public class JwtExchangeTokenReuseTest {

    private static final String TENANT_PB = "pb";
    private static final String TENANT_KA = "ka";
    private static final Date TOKEN_EXPIRY = new Date(System.currentTimeMillis() + 3600000);

    @Mock
    private JwtValidationService jwtValidationService;

    @Mock
    private UserService userService;

    @Mock
    private MultiStateInstanceUtil multiStateInstanceUtil;

    @Mock
    private HrmsUserUtil hrmsUserUtil;

    @Mock
    private OidcProviderSupplier oidcProviderSupplier;

    @Mock
    private AuthProperties.Provider providerPb;

    @Mock
    private AuthProperties.Provider providerKa;

    @Mock
    private SsoDefaultPasswordResolver ssoDefaultPasswordResolver;

    @Mock
    private EncryptionDecryptionUtil encryptionDecryptionUtil;

    @Mock
    private NamedParameterJdbcTemplate jdbcTemplate;

    // eg_user_idp_details: latest tokenid per "userId|tenantId"
    private final Map<String, String> latestTokenByUser = new HashMap<>();
    // eg_user_idp_used_token: expiry per "tokenId|tenantId"
    private final Map<String, Object> usedTokens = new HashMap<>();
    private final Map<String, Long> userIds = new HashMap<>();
    private final Map<String, OidcValidatedJwt> jwtByRawToken = new HashMap<>();

    private JwtExchangeAuthenticationProvider authenticationProvider;

    @Before
    @SuppressWarnings("unchecked")
    public void setup() {
        SsoUserPersistenceService persistenceService =
                new SsoUserPersistenceService(userService, new UserIdpDetailsRepository(jdbcTemplate));
        authenticationProvider = new JwtExchangeAuthenticationProvider(
                jwtValidationService, userService, multiStateInstanceUtil,
                hrmsUserUtil, oidcProviderSupplier, Collections.emptyList(),
                new TokenMfaExtractor(), ssoDefaultPasswordResolver, new NoOpGraphService(),
                persistenceService, encryptionDecryptionUtil);

        when(providerPb.getId()).thenReturn("oidc-azure");
        when(providerPb.getTenantId()).thenReturn(TENANT_PB);
        when(providerPb.getIssuerUri()).thenReturn("issuer");
        when(providerPb.getRolePrefix()).thenReturn("ROLE_");
        when(providerKa.getId()).thenReturn("oidc-azure");
        when(providerKa.getTenantId()).thenReturn(TENANT_KA);
        when(providerKa.getIssuerUri()).thenReturn("issuer");
        when(providerKa.getRolePrefix()).thenReturn("ROLE_");
        when(oidcProviderSupplier.getProviders()).thenReturn(Arrays.asList(providerPb, providerKa));

        when(jwtValidationService.validate(anyString(), anyString()))
                .thenAnswer(invocation -> jwtByRawToken.get(invocation.getArgumentAt(0, String.class)));

        when(userService.getUniqueUser(anyString(), anyString(), anyString(), any())).thenAnswer(invocation -> {
            String subject = invocation.getArgumentAt(1, String.class);
            String tenantId = invocation.getArgumentAt(2, String.class);
            Long id = userIds.computeIfAbsent(subject + "|" + tenantId, k -> (long) userIds.size() + 1);
            Set<Role> roles = new HashSet<>();
            roles.add(Role.builder().code("ROLE").tenantId(tenantId).build());
            return User.builder().id(id).uuid("uuid-" + id).type(UserType.EMPLOYEE).active(true)
                    .tenantId(tenantId).roles(roles).build();
        });

        when(jdbcTemplate.queryForObject(anyString(), anyMap(), eq(Integer.class))).thenAnswer(invocation -> {
            Map<String, Object> params = invocation.getArgumentAt(1, Map.class);
            return countUsersHoldingToken((String) params.get("tokenid"), (String) params.get("tenantid"));
        });

        when(jdbcTemplate.update(anyString(), anyMap())).thenAnswer(invocation -> {
            String sql = invocation.getArgumentAt(0, String.class);
            Map<String, Object> params = invocation.getArgumentAt(1, Map.class);
            String tokenId = (String) params.get("tokenid");
            String tenantId = (String) params.get("tenantid");
            if (sql.startsWith("INSERT INTO eg_user_idp_details (")) {
                String userKey = params.get("id") + "|" + tenantId;
                if (!tokenId.equals(latestTokenByUser.get(userKey)) && countUsersHoldingToken(tokenId, tenantId) > 0) {
                    throw new DataIntegrityViolationException("eg_user_idp_details_tokenid_tenantid_key");
                }
                latestTokenByUser.put(userKey, tokenId);
                return 1;
            }
            if (sql.startsWith("INSERT INTO eg_user_idp_used_token")) {
                return usedTokens.putIfAbsent(tokenId + "|" + tenantId, params.get("expiresat")) == null ? 1 : 0;
            }
            return 0;
        });
    }

    @Test
    public void firstUseOfToken_IsAcceptedAndRememberedUntilItExpires() {
        Authentication result = login("user-a", TENANT_PB, "jti-1");

        assertNotNull(result);
        assertEquals(TOKEN_EXPIRY, usedTokens.get("jti-1|" + TENANT_PB));
    }

    @Test
    public void sameTokenUsedAgain_IsRejected() {
        login("user-a", TENANT_PB, "jti-1");

        assertRejected("user-a", TENANT_PB, "jti-1");
    }

    @Test
    public void olderTokenOfSameUser_UsedAfterNewerToken_IsRejected() {
        login("user-a", TENANT_PB, "jti-1");
        login("user-a", TENANT_PB, "jti-2");

        assertRejected("user-a", TENANT_PB, "jti-1");
    }

    @Test
    public void differentUsersAndTenants_DoNotClash() {
        assertNotNull(login("user-a", TENANT_PB, "jti-1"));
        assertNotNull(login("user-b", TENANT_PB, "jti-2"));
        assertNotNull(login("user-a", TENANT_KA, "jti-1"));
        assertNotNull(login("user-b", TENANT_KA, "jti-2"));
    }

    private Authentication login(String subject, String tenantId, String tokenId) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("iss", "issuer");
        claims.put("sub", subject);
        claims.put("userType", "EMPLOYEE");
        claims.put("jti", tokenId);
        String rawToken = "jwt-" + subject + "-" + tenantId + "-" + tokenId;
        jwtByRawToken.put(rawToken, new OidcValidatedJwt(Collections.singleton("ROLE"), claims,
                TOKEN_EXPIRY, new Date(), rawToken, "oidc-azure"));
        return authenticationProvider.authenticate(new JwtExchangeAuthenticationToken(rawToken, tenantId));
    }

    private void assertRejected(String subject, String tenantId, String tokenId) {
        try {
            login(subject, tenantId, tokenId);
            fail("Expected TokenReplayException for an already used token");
        } catch (TokenReplayException e) {
            assertEquals("token_replay", e.getErrorCode());
        }
    }

    private int countUsersHoldingToken(String tokenId, String tenantId) {
        int count = 0;
        for (Map.Entry<String, String> row : latestTokenByUser.entrySet()) {
            if (row.getKey().endsWith("|" + tenantId) && tokenId.equals(row.getValue())) {
                count++;
            }
        }
        return count;
    }
}
