package org.egov.user.persistence.repository;

import org.egov.user.domain.model.UserIdpDetails;
import org.egov.user.repository.builder.UserIdpDetailsQueryBuilder;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static java.util.Objects.isNull;

@Repository
public class UserIdpDetailsRepository {

    private final NamedParameterJdbcTemplate namedParameterJdbcTemplate;
        this.namedParameterJdbcTemplate = namedParameterJdbcTemplate;
    }

    /**
     * Upserts IDP session and MFA details for a user and writes an audit row.
     * Use after SSO login to avoid full eg_user updates.
     *
     * @param details  the IDP details to persist (id and tenantId required)
     * @param tenantId tenant for schema replacement
     */
    public void upsert(UserIdpDetails details, String tenantId) {
        Date now = new Date();
        Date createdDate = details.getCreatedDate() != null ? details.getCreatedDate() : now;

        Map<String, Object> params = new HashMap<>();
        params.put("id", details.getId());
        params.put("tenantid", tenantId);
        params.put("uuid", details.getUuid());
        params.put("lastmodifieddate", now);
        params.put("createdby", details.getCreatedBy());
        params.put("lastmodifiedby", details.getLastModifiedBy());


        Map<String, Object> auditParams = new HashMap<>();
        auditParams.put("id", UUID.randomUUID());
        auditParams.put("tenantid", tenantId);
        auditParams.put("uuid", details.getUuid());
        auditParams.put("createddate", createdDate);
        auditParams.put("lastmodifieddate", now);
        auditParams.put("createdby", details.getCreatedBy());
        auditParams.put("lastmodifiedby", details.getLastModifiedBy());

    }

}
