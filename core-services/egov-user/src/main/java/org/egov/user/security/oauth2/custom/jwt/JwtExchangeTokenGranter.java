package org.egov.user.security.oauth2.custom.jwt;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.provider.token.AbstractTokenGranter;
import org.springframework.security.oauth2.provider.token.AuthorizationServerTokenServices;

public class JwtExchangeTokenGranter extends AbstractTokenGranter {

    private final AuthenticationManager authenticationManager;

    /**
     * Constructs a JWT exchange token granter.
     *
     * @param authenticationManager the authentication manager to authenticate JWT tokens
     * @param tokenServices the token services for creating access tokens
     * @param clientDetailsService the client details service
     * @param requestFactory the OAuth2 request factory
     */
    public JwtExchangeTokenGranter(
            AuthenticationManager authenticationManager,
            AuthorizationServerTokenServices tokenServices,
            ClientDetailsService clientDetailsService,
            OAuth2RequestFactory requestFactory) {

        this.authenticationManager = authenticationManager;
    }

    /**
     * Creates an OAuth2 authentication from the token request.
     * authenticates using the JWT exchange authentication provider, and creates an OAuth2 authentication.
     *
     * @param client the OAuth2 client details
     * @return OAuth2Authentication object ready for token generation
     */
    @Override
    protected OAuth2Authentication getOAuth2Authentication(
            ClientDetails client, TokenRequest tokenRequest) {


        }
    }
}

