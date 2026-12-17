package org.egov.user.security.oauth2.custom;

import static org.egov.user.config.UserServiceConstants.USER_CLIENT_ID;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.egov.user.domain.model.SecureUser;
import org.egov.user.domain.model.User;
import org.egov.user.web.contract.auth.Role;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.common.OAuth2AccessToken;
import org.springframework.security.oauth2.provider.ClientDetails;
import org.springframework.security.oauth2.provider.ClientDetailsService;
import org.springframework.security.oauth2.provider.OAuth2Authentication;
import org.springframework.security.oauth2.provider.OAuth2Request;
import org.springframework.security.oauth2.provider.TokenRequest;
import org.springframework.security.oauth2.provider.request.DefaultOAuth2RequestFactory;
import org.springframework.security.oauth2.provider.token.AuthorizationServerTokenServices;
import org.springframework.stereotype.Component;

/**
 * Issues an access token for a citizen who has just registered and whose OTP was already validated
 * during registration (register-with-login flow).
 *
 * The token is created in-process with the same token services, client, scope, request parameters and
 * principal that a password grant on /user/oauth/token produces, so the response, the token store entry
 * and later refresh-token calls are unchanged. This replaces the former HTTP self-call to /user/oauth/token
 * with an "isInternal" form parameter, which any caller of the public endpoint could also send to skip
 * credential validation.
 */
@Component
public class RegistrationTokenIssuer {

    private static final String GRANT_TYPE = "password";
    private static final String SCOPE = "read";

    private final AuthorizationServerTokenServices tokenServices;
    private final ClientDetailsService clientDetailsService;

    // @Lazy: the token services depend on the authentication manager, whose providers depend on
    // UserService, which uses this class.
    public RegistrationTokenIssuer(@Lazy @Qualifier("customTokenServices") AuthorizationServerTokenServices tokenServices,
                                   @Lazy ClientDetailsService clientDetailsService) {
        this.tokenServices = tokenServices;
        this.clientDetailsService = clientDetailsService;
    }

    /**
     * @param user     the registered user, decrypted, as read back from the store
     * @param tenantId the tenant the user registered under (sent as tenantId on the former token request)
     */
    public OAuth2AccessToken issueToken(User user, String tenantId) {
        // Same request parameters the password grant keeps (it drops the password), without "isInternal".
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("username", user.getUsername());
        parameters.put("grant_type", GRANT_TYPE);
        parameters.put("scope", SCOPE);
        parameters.put("tenantId", tenantId);
        parameters.put("userType", user.getType().name());

        ClientDetails client = clientDetailsService.loadClientByClientId(USER_CLIENT_ID);
        TokenRequest tokenRequest = new TokenRequest(parameters, client.getClientId(),
                Collections.singleton(SCOPE), GRANT_TYPE);
        OAuth2Request oAuth2Request = new DefaultOAuth2RequestFactory(clientDetailsService)
                .createOAuth2Request(client, tokenRequest);

        List<GrantedAuthority> grantedAuths = Collections.singletonList(
                new SimpleGrantedAuthority("ROLE_" + user.getType()));
        UsernamePasswordAuthenticationToken userAuthentication = new UsernamePasswordAuthenticationToken(
                new SecureUser(toAuthUser(user)), null, grantedAuths);
        // Read back by CustomPreAuthenticatedProvider (tenantId, userType) on refresh_token grants.
        userAuthentication.setDetails(new LinkedHashMap<>(parameters));

        return tokenServices.createAccessToken(new OAuth2Authentication(oAuth2Request, userAuthentication));
    }

    // Same mapping as CustomAuthenticationProvider#getUser.
    private org.egov.user.web.contract.auth.User toAuthUser(User user) {
        org.egov.user.web.contract.auth.User authUser = org.egov.user.web.contract.auth.User.builder()
                .id(user.getId()).userName(user.getUsername()).uuid(user.getUuid())
                .name(user.getName()).mobileNumber(user.getMobileNumber()).emailId(user.getEmailId())
                .locale(user.getLocale()).active(user.getActive()).type(user.getType().name())
                .roles(toAuthRole(user.getRoles())).tenantId(user.getTenantId())
                .build();

        if (user.getPermanentAddress() != null)
            authUser.setPermanentCity(user.getPermanentAddress().getCity());

        return authUser;
    }

    private Set<Role> toAuthRole(Set<org.egov.user.domain.model.Role> domainRoles) {
        if (domainRoles == null)
            return new HashSet<>();
        return domainRoles.stream().map(Role::new).collect(Collectors.toSet());
    }
}
