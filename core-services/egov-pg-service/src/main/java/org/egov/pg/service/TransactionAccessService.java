package org.egov.pg.service;

import lombok.extern.slf4j.Slf4j;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.Role;
import org.egov.common.contract.request.User;
import org.egov.pg.config.AppProperties;
import org.egov.pg.models.Transaction;
import org.egov.pg.web.models.TransactionCriteria;
import org.egov.tracer.model.CustomException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Access checks for transaction search and masking of payer contact details in responses.
 * <p>
 * Behaviour is controlled by {@code pg.search.authz.mode}:
 * <ul>
 *     <li>{@code off}: no checks and no masking (previous behaviour)</li>
 *     <li>{@code log}: searches that would be rejected are only logged; masking is applied</li>
 *     <li>{@code enforce}: such searches are rejected; masking is applied</li>
 * </ul>
 * Search rules:
 * <ol>
 *     <li>{@code tenantId} is mandatory.</li>
 *     <li>The caller must hold a role for the requested tenant, its state-level tenant or the central-instance
 *     tenant (the same rule egov-accesscontrol applies). SYSTEM users are exempt.</li>
 *     <li>A citizen must search by at least one of txnId, consumerCode, billId, receipt or their own userUuid.</li>
 * </ol>
 * Masking: when the caller is a citizen (or unknown) and is not the payer of a transaction, the payer's mobile
 * number, user name and email are masked. Employee and system responses are unchanged.
 */
@Slf4j
@Service
public class TransactionAccessService {

    public enum Mode {
        OFF, LOG, ENFORCE;

        static Mode from(String value) {
            if (value != null) {
                for (Mode mode : values()) {
                    if (mode.name().equalsIgnoreCase(value.trim()))
                        return mode;
                }
            }
            log.warn("Invalid pg.search.authz.mode value '{}', falling back to LOG", value);
            return LOG;
        }
    }

    static final String CITIZEN = "CITIZEN";
    static final String SYSTEM = "SYSTEM";

    private static final String MASK = "******";

    private final Mode mode;
    private final int stateLevelTenantLength;
    private final boolean centralInstance;

    @Autowired
    public TransactionAccessService(AppProperties props) {
        this(props.getPgSearchAuthzMode(), props.getStateLevelTenantLength(), props.getIsEnvironmentCentralInstance());
    }

    TransactionAccessService(String mode, Integer stateLevelTenantLength, Boolean centralInstance) {
        this.mode = Mode.from(mode);
        this.stateLevelTenantLength = stateLevelTenantLength == null ? 1 : stateLevelTenantLength;
        this.centralInstance = Boolean.TRUE.equals(centralInstance);
        log.info("pg-service transaction search access mode: {}", this.mode);
    }

    /**
     * Checks that the caller may run this search. Throws in ENFORCE mode, only logs in LOG mode.
     */
    public void validateSearch(RequestInfo requestInfo, TransactionCriteria criteria) {
        if (mode == Mode.OFF)
            return;

        User caller = requestInfo == null ? null : requestInfo.getUserInfo();
        String tenantId = criteria.getTenantId();
        Map<String, String> errors = new LinkedHashMap<>();

        if (isBlank(tenantId))
            errors.put("PG_SEARCH_TENANT_MANDATORY", "tenantId is mandatory for transaction search");

        if (caller == null) {
            errors.put("PG_SEARCH_UNAUTHORIZED", "Caller details are missing in the request");
        } else if (!SYSTEM.equalsIgnoreCase(caller.getType())) {
            if (!isBlank(tenantId) && !hasRoleForTenant(caller, tenantId))
                errors.put("PG_SEARCH_TENANT_NOT_ALLOWED", "Caller is not authorized to search transactions of this tenant");

            if (CITIZEN.equalsIgnoreCase(caller.getType()) && !hasSpecificIdentifier(criteria, caller))
                errors.put("PG_SEARCH_IDENTIFIER_REQUIRED",
                        "Search by txnId, consumerCode, billId, receipt or your own userUuid");
        }

        if (errors.isEmpty())
            return;

        String callerUuid = caller == null ? null : caller.getUuid();
        String callerType = caller == null ? null : caller.getType();

        if (mode == Mode.ENFORCE) {
            log.warn("Transaction search rejected: errors={} callerUuid={} callerType={} tenantId={}",
                    errors.keySet(), callerUuid, callerType, tenantId);
            throw new CustomException(errors);
        }

        log.warn("Transaction search would be rejected in enforce mode: errors={} callerUuid={} callerType={} tenantId={}",
                errors.keySet(), callerUuid, callerType, tenantId);
    }

    /**
     * Masks the payer's mobile number, user name and email on transactions the caller did not pay,
     * when the caller is a citizen or is unknown. Responses to employees and system users are unchanged.
     * Only the response objects are changed; call this after the transactions have been persisted.
     */
    public List<Transaction> maskPayerDetails(RequestInfo requestInfo, List<Transaction> transactions) {
        if (mode == Mode.OFF || transactions == null)
            return transactions;

        User caller = requestInfo == null ? null : requestInfo.getUserInfo();
        if (caller != null && !CITIZEN.equalsIgnoreCase(caller.getType()))
            return transactions;

        String callerUuid = caller == null ? null : caller.getUuid();

        for (Transaction transaction : transactions) {
            org.egov.pg.web.models.User payer = transaction.getUser();
            if (payer == null)
                continue;
            if (callerUuid != null && callerUuid.equals(payer.getUuid()))
                continue;

            transaction.setUser(org.egov.pg.web.models.User.builder()
                    .uuid(payer.getUuid())
                    .name(payer.getName())
                    .userName(maskKeepLastFour(payer.getUserName()))
                    .mobileNumber(maskKeepLastFour(payer.getMobileNumber()))
                    .emailId(maskEmail(payer.getEmailId()))
                    .tenantId(payer.getTenantId())
                    .build());
        }
        return transactions;
    }

    boolean hasRoleForTenant(User caller, String tenantId) {
        List<Role> roles = caller.getRoles();
        if (roles == null)
            return false;

        String stateLevelTenant = getStateLevelTenant(tenantId);
        String centralInstanceTenant = tenantId.split("\\.")[0];

        for (Role role : roles) {
            String roleTenant = role == null ? null : role.getTenantId();
            if (roleTenant == null)
                continue;
            if (roleTenant.equalsIgnoreCase(tenantId)
                    || roleTenant.equalsIgnoreCase(stateLevelTenant)
                    || roleTenant.equalsIgnoreCase(centralInstanceTenant))
                return true;
        }
        return false;
    }

    /**
     * Same derivation as MultiStateInstanceUtil.getStateLevelTenant in services-common.
     */
    String getStateLevelTenant(String tenantId) {
        String[] parts = tenantId.split("\\.");
        if (!centralInstance)
            return parts[0];
        if (stateLevelTenantLength < parts.length)
            return String.join(".", java.util.Arrays.copyOfRange(parts, 0, stateLevelTenantLength));
        return tenantId;
    }

    private boolean hasSpecificIdentifier(TransactionCriteria criteria, User caller) {
        if (!isBlank(criteria.getTxnId()) || !isBlank(criteria.getConsumerCode())
                || !isBlank(criteria.getBillId()) || !isBlank(criteria.getReceipt()))
            return true;
        return !isBlank(criteria.getUserUuid()) && Objects.equals(criteria.getUserUuid(), caller.getUuid());
    }

    static String maskKeepLastFour(String value) {
        if (isBlank(value))
            return value;
        if (value.length() <= 4)
            return MASK;
        return MASK + value.substring(value.length() - 4);
    }

    static String maskEmail(String email) {
        if (isBlank(email))
            return email;
        int at = email.indexOf('@');
        if (at <= 0)
            return MASK;
        return email.charAt(0) + MASK + email.substring(at);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
