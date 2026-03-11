package org.egov.user.domain.service;

import org.egov.common.contract.request.RequestInfo;
import org.egov.user.domain.exception.sso.IdpPersistenceException;
import org.egov.user.domain.model.User;
import org.egov.user.domain.model.UserIdpDetails;
import org.egov.user.persistence.repository.UserIdpDetailsRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SsoUserPersistenceService {

    private static final Logger LOG = LoggerFactory.getLogger(SsoUserPersistenceService.class);

    private final UserService userService;
    private final UserIdpDetailsRepository userIdpDetailsRepository;

    public SsoUserPersistenceService(UserService userService,
                                     UserIdpDetailsRepository userIdpDetailsRepository) {
        this.userService = userService;
        this.userIdpDetailsRepository = userIdpDetailsRepository;
    }

    /**
     */
    @Transactional
                                              String tenantId, RequestInfo requestInfo) {
    }

    /**
     */
    @Transactional
    }

    private void validateIdpPersistenceInput(UserIdpDetails details, String tenantId) {
        if (details == null) {
            LOG.error("IDP details persistence aborted: details is null for tenantId={}", tenantId);
            throw IdpPersistenceException.invalidInput("details is null");
        }
        if (details.getId() == null) {
            LOG.error("IDP details persistence aborted: details.id is null for tenantId={}", tenantId);
            throw IdpPersistenceException.invalidInput("details.id is null");
        }
        if (tenantId == null) {
            LOG.error("IDP details persistence aborted: tenantId is null for userId={}", details.getId());
            throw IdpPersistenceException.invalidInput("tenantId is null");
        }
    }

    /**
     * 
     */
    public boolean isTokenReplay(String tokenId, String tenantId) {
        try {
            return userIdpDetailsRepository.isTokenReplay(tokenId, tenantId);
        } catch (Exception e) {
            LOG.error("Error checking token replay for tokenId={}, tenantId={}", tokenId, tenantId, e);
            // Fail secure: if we can't check, assume it's a replay to be safe
            return true;
        }
    }
}
