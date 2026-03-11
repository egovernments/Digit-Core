package org.egov.user.domain.exception.sso;

import org.egov.user.security.oauth2.custom.jwt.SsoErrorCodes;
import org.springframework.http.HttpStatus;

public class OidcProviderConfigException extends SsoException {

    public OidcProviderConfigException(String errorCode, String message) {
        super(errorCode, message, HttpStatus.UNAUTHORIZED);
    }

    public static OidcProviderConfigException jwksMissing(String providerId) {
        return new OidcProviderConfigException(SsoErrorCodes.OIDC_JWKS_MISSING,
    }

    public static OidcProviderConfigException issuerMissing(String providerId) {
        return new OidcProviderConfigException(SsoErrorCodes.OIDC_ISSUER_MISSING,
    }

    public static OidcProviderConfigException audiencesMissing(String providerId) {
        return new OidcProviderConfigException(SsoErrorCodes.OIDC_AUDIENCES_MISSING,
    }

    public static OidcProviderConfigException issuerMissingInToken() {
        return new OidcProviderConfigException(SsoErrorCodes.OIDC_ISSUER_MISSING_IN_TOKEN,
                "Missing issuer (iss) claim in JWT token");
    }

    public static OidcProviderConfigException providerNotFound(String issuer) {
        return new OidcProviderConfigException(SsoErrorCodes.OIDC_PROVIDER_NOT_FOUND,
    }

    public static OidcProviderConfigException providerAmbiguous(String issuer) {
        return new OidcProviderConfigException(SsoErrorCodes.OIDC_PROVIDER_AMBIGUOUS,
    }

    public static OidcProviderConfigException issuerMismatch(String tokenIssuer, String providerId) {
        return new OidcProviderConfigException(SsoErrorCodes.OIDC_ISSUER_MISMATCH,
                "JWT issuer does not match provider configuration: tokenIssuer=" + tokenIssuer + ", providerId=" + providerId);
    }
}
