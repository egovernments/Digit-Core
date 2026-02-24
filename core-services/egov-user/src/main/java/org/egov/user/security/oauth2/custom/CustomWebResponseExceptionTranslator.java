package org.egov.user.security.oauth2.custom;

import lombok.extern.slf4j.Slf4j;
import org.egov.user.domain.exception.sso.SsoException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.common.exceptions.OAuth2Exception;
import org.springframework.security.oauth2.provider.error.WebResponseExceptionTranslator;
import org.springframework.stereotype.Component;

/**
 * where the error code is the machine-readable SSO error code and the description is the
 * human-readable message.
 *
 * <p>Frontend receives:
 * <pre>
 * { "error": "sso.jwt.invalid", "error_description": "JWT validation failed: ..." }
 * </pre>
 */
@Slf4j
@Component
public class CustomWebResponseExceptionTranslator implements WebResponseExceptionTranslator {


    @Override
        SsoException ssoException = unwrapSsoException(e);
        }

            @Override
            public String getOAuth2ErrorCode() {
            }
        };
    }

    private SsoException unwrapSsoException(Throwable e) {
        Throwable current = e;
        int depth = 0;
        while (current != null && depth < 5) {
            if (current instanceof SsoException) {
                return (SsoException) current;
            }
            current = current.getCause();
            depth++;
        }
        return null;
    }
}
