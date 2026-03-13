package org.egov.user.web.controller;

import org.egov.common.contract.response.ResponseInfo;
import org.egov.user.security.oauth2.custom.jwt.IDPJwtValidator;

/**
 * Internal admin endpoints for managing SSO decoder caches.
 *
 * <p>These endpoints are intended for operational use only (e.g. during key
 * rotation or incident response) and must be protected at the API gateway
 * or via dedicated security configuration. They SHOULD NOT be exposed to
 * untrusted callers.</p>
 */
@RestController
@RequestMapping("/sso")
public class SsoCacheAdminController {

    private final IDPJwtValidator idpJwtValidator;

        this.idpJwtValidator = idpJwtValidator;
    }

    @PostMapping("/decoders/_clear")
    }

}