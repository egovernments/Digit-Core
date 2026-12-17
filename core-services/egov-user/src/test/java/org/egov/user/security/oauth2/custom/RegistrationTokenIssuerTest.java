package org.egov.user.security.oauth2.custom;

import static org.egov.user.config.UserServiceConstants.USER_CLIENT_ID;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.egov.user.domain.model.SecureUser;
import org.egov.user.domain.model.User;
import org.egov.user.security.CustomAuthenticationKeyGenerator;
import org.egov.user.security.oauth2.custom.authproviders.CustomPreAuthenticatedProvider;
import org.junit.Before;
import org.junit.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.common.OAuth2AccessToken;
import org.springframework.security.oauth2.provider.ClientDetails;
import org.springframework.security.oauth2.provider.OAuth2Authentication;
import org.springframework.security.oauth2.provider.OAuth2Request;
import org.springframework.security.oauth2.provider.TokenRequest;
import org.springframework.security.oauth2.provider.client.BaseClientDetails;
import org.springframework.security.oauth2.provider.client.InMemoryClientDetailsService;
import org.springframework.security.oauth2.provider.request.DefaultOAuth2RequestFactory;
import org.springframework.security.oauth2.provider.token.DefaultTokenServices;
import org.springframework.security.oauth2.provider.token.store.InMemoryTokenStore;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * The register-with-login token is created in-process; it must match what a password grant on
 * /user/oauth/token produces (client, scope, principal, response info, token-store key, refresh).
 */
public class RegistrationTokenIssuerTest {

    private InMemoryClientDetailsService clientDetailsService;
    private InMemoryTokenStore tokenStore;
    private CustomAuthenticationKeyGenerator keyGenerator;
    private DefaultTokenServices tokenServices;
    private AuthTestSupport.StubUserService userService;
    private RegistrationTokenIssuer issuer;

    @Before
    public void setUp() {
        // Same client as AuthorizationServerConfiguration.
        BaseClientDetails client = new BaseClientDetails(USER_CLIENT_ID, null, "read,write",
                "authorization_code,refresh_token,password", "ROLE_APP,ROLE_CITIZEN,ROLE_ADMIN,ROLE_EMPLOYEE");
        client.setAccessTokenValiditySeconds(10080 * 60);
        client.setRefreshTokenValiditySeconds(20160 * 60);
        clientDetailsService = new InMemoryClientDetailsService();
        Map<String, ClientDetails> store = new HashMap<>();
        store.put(USER_CLIENT_ID, client);
        clientDetailsService.setClientDetailsStore(store);

        keyGenerator = new CustomAuthenticationKeyGenerator();
        ReflectionTestUtils.setField(keyGenerator, "hashAlgorithm", "MD5");
        tokenStore = new InMemoryTokenStore();
        tokenStore.setAuthenticationKeyGenerator(keyGenerator);

        userService = new AuthTestSupport.StubUserService(AuthTestSupport.citizen());
        CustomPreAuthenticatedProvider preAuthProvider = new CustomPreAuthenticatedProvider();
        ReflectionTestUtils.setField(preAuthProvider, "userService", userService);
        ReflectionTestUtils.setField(preAuthProvider, "encryptionDecryptionUtil", new AuthTestSupport.PassThroughDecryption());

        // Same configuration as AuthorizationServerConfiguration#customTokenServices.
        tokenServices = new DefaultTokenServices();
        tokenServices.setTokenEnhancer(new CustomTokenEnhancer());
        tokenServices.setTokenStore(tokenStore);
        tokenServices.setSupportRefreshToken(true);
        tokenServices.setReuseRefreshToken(true);
        tokenServices.setAuthenticationManager(new CustomAuthenticationManager(Collections.singletonList(preAuthProvider)));
        tokenServices.setClientDetailsService(clientDetailsService);

        issuer = new RegistrationTokenIssuer(tokenServices, clientDetailsService);
    }

    @Test
    public void issuesTokenWithSameShapeAsPasswordGrant() {
        User citizen = AuthTestSupport.citizen();
        OAuth2AccessToken token = issuer.issueToken(citizen, AuthTestSupport.TENANT);

        assertNotNull(token.getValue());
        assertEquals("bearer", token.getTokenType());
        assertNotNull(token.getRefreshToken());
        assertEquals(Collections.singleton("read"), token.getScope());
        assertTrue(token.getExpiresIn() > 10080 * 60 - 60);

        Map<String, Object> info = token.getAdditionalInformation();
        assertEquals(Arrays.asList("ResponseInfo", "UserRequest"), Arrays.asList(info.keySet().toArray()));
        @SuppressWarnings("unchecked")
        Map<String, Object> responseInfo = (Map<String, Object>) info.get("ResponseInfo");
        assertEquals("Access Token generated successfully", responseInfo.get("status"));

        org.egov.user.web.contract.auth.User userRequest = (org.egov.user.web.contract.auth.User) info.get("UserRequest");
        assertEquals(citizen.getUuid(), userRequest.getUuid());
        assertEquals(citizen.getUsername(), userRequest.getUserName());
        assertEquals(citizen.getMobileNumber(), userRequest.getMobileNumber());
        assertEquals("CITIZEN", userRequest.getType());
        assertEquals(AuthTestSupport.TENANT, userRequest.getTenantId());
        assertEquals("CITIZEN", userRequest.getRoles().iterator().next().getCode());
    }

    @Test
    public void storedAuthenticationMatchesPasswordGrant() {
        OAuth2AccessToken token = issuer.issueToken(AuthTestSupport.citizen(), AuthTestSupport.TENANT);
        OAuth2Authentication stored = tokenStore.readAuthentication(token);

        assertEquals(USER_CLIENT_ID, stored.getOAuth2Request().getClientId());
        assertEquals(Collections.singleton("read"), stored.getOAuth2Request().getScope());
        assertEquals(AuthTestSupport.TENANT, stored.getOAuth2Request().getRequestParameters().get("tenantId"));
        assertFalse(stored.getOAuth2Request().getRequestParameters().containsKey("isInternal"));
        assertFalse(stored.getOAuth2Request().getRequestParameters().containsKey("password"));
        assertTrue(stored.getUserAuthentication().getPrincipal() instanceof SecureUser);
        assertEquals(Collections.singletonList(new SimpleGrantedAuthority("ROLE_CITIZEN")),
                stored.getUserAuthentication().getAuthorities());

        @SuppressWarnings("unchecked")
        Map<String, String> details = (Map<String, String>) stored.getUserAuthentication().getDetails();
        assertEquals(AuthTestSupport.TENANT, details.get("tenantId"));
        assertEquals("CITIZEN", details.get("userType"));
        assertFalse(details.containsKey("isInternal"));
    }

    @Test
    public void tokenStoreKeyMatchesFormerPasswordGrantKey() {
        OAuth2AccessToken token = issuer.issueToken(AuthTestSupport.citizen(), AuthTestSupport.TENANT);
        String issuedKey = keyGenerator.extractKey(tokenStore.readAuthentication(token));

        // The authentication the former HTTP self-call produced (parameters as sent, minus password).
        Map<String, String> formerParams = new LinkedHashMap<>();
        formerParams.put("username", "9999999999");
        formerParams.put("grant_type", "password");
        formerParams.put("scope", "read");
        formerParams.put("tenantId", AuthTestSupport.TENANT);
        formerParams.put("isInternal", "true");
        formerParams.put("userType", "CITIZEN");
        ClientDetails client = clientDetailsService.loadClientByClientId(USER_CLIENT_ID);
        OAuth2Request formerRequest = new DefaultOAuth2RequestFactory(clientDetailsService).createOAuth2Request(client,
                new TokenRequest(formerParams, USER_CLIENT_ID, Collections.singleton("read"), "password"));
        UsernamePasswordAuthenticationToken formerUser = new UsernamePasswordAuthenticationToken(
                new SecureUser(((SecureUser) tokenStore.readAuthentication(token).getPrincipal()).getUser()), null,
                Collections.singletonList(new SimpleGrantedAuthority("ROLE_CITIZEN")));

        assertEquals(keyGenerator.extractKey(new OAuth2Authentication(formerRequest, formerUser)), issuedKey);
    }

    @Test
    public void secondIssueForSameUserReusesLiveToken() {
        OAuth2AccessToken first = issuer.issueToken(AuthTestSupport.citizen(), AuthTestSupport.TENANT);
        OAuth2AccessToken second = issuer.issueToken(AuthTestSupport.citizen(), AuthTestSupport.TENANT);
        assertEquals(first.getValue(), second.getValue());
    }

    @Test
    public void refreshTokenWorksForIssuedToken() {
        OAuth2AccessToken token = issuer.issueToken(AuthTestSupport.citizen(), AuthTestSupport.TENANT);
        TokenRequest refreshRequest = new TokenRequest(Collections.<String, String>emptyMap(), USER_CLIENT_ID,
                Collections.singleton("read"), "refresh_token");

        OAuth2AccessToken refreshed = tokenServices.refreshAccessToken(token.getRefreshToken().getValue(), refreshRequest);

        assertNotNull(refreshed.getValue());
        assertNotEquals(token.getValue(), refreshed.getValue());
        assertEquals("citizen-uuid",
                ((org.egov.user.web.contract.auth.User) refreshed.getAdditionalInformation().get("UserRequest")).getUuid());
    }
}
