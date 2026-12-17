package org.egov.user.v2;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.stream.Collectors;

import org.egov.common.contract.request.RequestInfo;
import org.egov.common.utils.MultiStateInstanceUtil;
import org.egov.tracer.model.CustomException;
import org.egov.user.domain.model.Role;
import org.egov.user.domain.model.User;
import org.egov.user.domain.service.utils.EncryptionDecryptionUtil;
import org.egov.user.domain.service.utils.UserUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import lombok.extern.slf4j.Slf4j;

/**
 * Bulk create orchestrator.
 * <p>
 * One flow, one User model end-to-end. Steps:
 * <ol>
 *   <li>sanitize + enrich (null out server-owned fields, apply defaults)</li>
 *   <li>bulk PII encrypt (one call to enc-service)</li>
 *   <li>bulk uniqueness check (one SQL per (tenant, type) in the batch)</li>
 *   <li>role check against MDMS (one call per state tenant)</li>
 *   <li>parallel BCrypt on survivors (fixed thread pool)</li>
 *   <li>batch INSERT eg_user + batch INSERT eg_userrole_v1</li>
 *   <li>bulk PII decrypt (one call to enc-service)</li>
 * </ol>
 * Failed users are returned with id=null (successful users have id populated).
 * v1 {@code UserService} is untouched.
 */
@Service
@Slf4j
public class BulkUserService {

    private final BulkUserRepository bulkUserRepository;
    private final PasswordEncoder passwordEncoder;                      // v1 bean, reused
    private final EncryptionDecryptionUtil encryptionDecryptionUtil;   // v1 bean, reused
    private final MultiStateInstanceUtil multiStateInstanceUtil;       // v1 bean, reused
    private final UserUtils userUtils;                                 // v1 bean, reused
    private final ExecutorService bcryptPool;

    @Value("${default.password.expiry.in.days:90}")
    private int defaultPasswordExpiryInDays;

    @Value("${egov.user.bulk.max:100}")
    private int maxBulkSize;

    @Autowired
    public BulkUserService(BulkUserRepository bulkUserRepository,
                           PasswordEncoder passwordEncoder,
                           EncryptionDecryptionUtil encryptionDecryptionUtil,
                           MultiStateInstanceUtil multiStateInstanceUtil,
                           UserUtils userUtils,
                           @Qualifier("bcryptPool") ExecutorService bcryptPool) {
        this.bulkUserRepository = bulkUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.encryptionDecryptionUtil = encryptionDecryptionUtil;
        this.multiStateInstanceUtil = multiStateInstanceUtil;
        this.userUtils = userUtils;
        this.bcryptPool = bcryptPool;
    }

    /**
     * Result of a bulk create call. Users successfully created appear first in
     * {@link #users} with id/uuid populated. Users that were dropped by dedup
     * (either against the DB or in-batch) or by the role check appear in {@link #users} with
     * id=null AND have a matching per-row entry in {@link #errors}. Callers
     * correlate by username.
     */
    public static class Result {
        public final List<User> users;
        public final List<java.util.Map<String, Object>> errors;
        public Result(List<User> users, List<java.util.Map<String, Object>> errors) {
            this.users = users;
            this.errors = errors;
        }
    }

    @SuppressWarnings("unchecked")
    public Result createUsersBulk(List<User> incoming, RequestInfo requestInfo) {

        if (incoming == null || incoming.isEmpty()) {
            return new Result(Collections.emptyList(), Collections.emptyList());
        }
        if (incoming.size() > maxBulkSize) {
            throw new CustomException(
                    "EGOV_USER_V2_BULK_SIZE_EXCEEDED",
                    "Bulk size " + incoming.size() + " exceeds configured maximum of " + maxBulkSize
                            + " (set via egov.user.bulk.max). "
                            + "Split the request into batches of at most " + maxBulkSize + " users.");
        }

        long t0 = System.currentTimeMillis();

        // 1. sanitize + enrichCreate: server owns id/uuid/audit; caller cannot set them.
        Long loggedInUserId = requestInfo != null && requestInfo.getUserInfo() != null
                ? requestInfo.getUserInfo().getId() : null;
        String loggedInUserUuid = requestInfo != null && requestInfo.getUserInfo() != null
                ? requestInfo.getUserInfo().getUuid() : null;
        Date now = new Date();

        for (User u : incoming) {
            u.setId(null);
            u.setUuid(null);
            u.setCreatedBy(loggedInUserId);
            u.setCreatedDate(now);
            u.setLastModifiedBy(loggedInUserId);
            u.setLastModifiedDate(now);
            // the insert writes createdby/lastmodifiedby from loggedInUserId, same as v1
            u.setLoggedInUserId(loggedInUserId);
            if (u.getActive() == null) u.setActive(true);
            if (u.getTenantId() != null) {
                u.setTenantId(userUtils.getStateLevelTenantForCitizen(u.getTenantId(), u.getType()));
            }
        }

        // 2. bulk PII encrypt. encryptionDecryptionUtil.encryptObject already handles Collections<T>.
        List<User> encrypted = (List<User>) encryptionDecryptionUtil
                .encryptObject(incoming, "User", User.class);
        long tEnc = System.currentTimeMillis();

        // 3. bulk uniqueness check: one SQL per (tenant, type) group, then also
        //    dedup within the batch itself. Keep the FIRST occurrence of each key.
        //    Then the role check. Track each reason per row so callers see WHY the row was dropped.
        Set<String> existingKeys = findExistingKeys(encrypted);
        java.util.Map<String, Set<String>> validRoleCodes = findValidRoleCodes(encrypted);
        long tUniq = System.currentTimeMillis();

        Set<String> takenKeys = new HashSet<>();
        List<User> survivors = new ArrayList<>();
        // reasonByRow: row index -> [code, reasonTag, invalid role codes (INVALID_ROLE only)]
        // The final message (including the plaintext username value) is built later
        // where the plaintext is available. See error-construction block below.
        java.util.Map<Integer, String[]> reasonByRow = new HashMap<>();
        for (int i = 0; i < encrypted.size(); i++) {
            User u = encrypted.get(i);
            String key = keyOf(u);
            if (existingKeys.contains(key)) {
                log.debug("Skipping duplicate (already exists in DB): {}", u.getUsername());
                reasonByRow.put(i, new String[]{"EGOV_USER_V2_BULK_USERNAME_ALREADY_EXISTS_IN_DB", "DB_DUP"});
                continue;
            }
            if (!takenKeys.add(key)) {
                log.debug("Skipping duplicate within batch: {}", u.getUsername());
                reasonByRow.put(i, new String[]{"EGOV_USER_V2_BULK_USERNAME_DUPLICATE_IN_REQUEST", "BATCH_DUP"});
                continue;
            }
            String invalidRoles = findInvalidRoles(u, validRoleCodes);
            if (invalidRoles != null) {
                log.debug("Skipping user with invalid role code(s) {}: {}", invalidRoles, u.getUsername());
                reasonByRow.put(i, new String[]{"EGOV_USER_V2_BULK_INVALID_ROLE", "INVALID_ROLE", invalidRoles});
                continue;
            }
            survivors.add(u);
        }

        // 4. Password preparation: generate random if missing, then hash IN PARALLEL.
        for (User u : survivors) {
            if (!StringUtils.hasText(u.getPassword())) {
                u.setPassword(UUID.randomUUID().toString());
            }
        }
        hashPasswordsInParallel(survivors);
        long tHash = System.currentTimeMillis();

        // 5. Batch INSERT eg_user + batch INSERT eg_userrole_v1. Server-assigned id/uuid populated in-place.
        for (User u : survivors) {
            u.setUuid(UUID.randomUUID().toString());
            u.setDefaultPasswordExpiry(defaultPasswordExpiryInDays);
        }
        bulkUserRepository.createBulk(survivors);
        long tIns = System.currentTimeMillis();

        // 6. bulk PII decrypt for response.
        List<User> decryptedSurvivors = (List<User>) encryptionDecryptionUtil
                .decryptObject(survivors, "UserSelf", User.class, requestInfo);
        long tDec = System.currentTimeMillis();

        // Build response: preserve original order and count. Failed users have id=null,
        // and each failed row has a matching entry in `errors` describing WHY.
        Set<String> savedUsernames = decryptedSurvivors.stream()
                .map(User::getUsername).collect(Collectors.toSet());
        List<User> response = new ArrayList<>(incoming.size());
        List<java.util.Map<String, Object>> errors = new ArrayList<>();
        response.addAll(decryptedSurvivors);
        // Reverse-index encrypted -> plaintext so we can attach the reason using
        // the plaintext username (that's what callers correlate by).
        java.util.Map<String, String> plaintextByEncrypted = new HashMap<>();
        for (int i = 0; i < incoming.size() && i < encrypted.size(); i++) {
            plaintextByEncrypted.put(encrypted.get(i).getUsername(), incoming.get(i).getUsername());
        }
        for (int i = 0; i < incoming.size(); i++) {
            User original = incoming.get(i);
            String[] reason = reasonByRow.get(i);
            // rows are matched by index: the same username may be saved for another type or tenant
            if (reason != null || !savedUsernames.contains(original.getUsername())) {
                response.add(original);  // id remains null → caller sees this row failed
                String plaintextUsername = original.getUsername();
                String tenantId = original.getTenantId();
                String type = original.getType() != null ? original.getType().toString() : "null";
                java.util.Map<String, Object> err = new HashMap<>();
                err.put("username", plaintextUsername);
                if (reason != null && "DB_DUP".equals(reason[1])) {
                    err.put("code", reason[0]);
                    err.put("message", String.format(
                            "A user with username='%s' (type=%s, tenantId=%s) already exists in eg_user. "
                                    + "Dedup dropped this row before the INSERT step. "
                                    + "Choose a different username, or update the existing user via /users/_updatenovalidate.",
                            plaintextUsername, type, tenantId));
                } else if (reason != null && "BATCH_DUP".equals(reason[1])) {
                    err.put("code", reason[0]);
                    err.put("message", String.format(
                            "username='%s' (type=%s, tenantId=%s) appears more than once in the incoming batch. "
                                    + "Only the first occurrence was kept; subsequent ones were dropped by in-batch dedup. "
                                    + "Deduplicate the request payload before retrying.",
                            plaintextUsername, type, tenantId));
                } else if (reason != null && "INVALID_ROLE".equals(reason[1])) {
                    err.put("code", reason[0]);
                    err.put("message", String.format(
                            "User with username='%s' (type=%s, tenantId=%s) has role code(s) '%s' that are blank "
                                    + "or not found in MDMS. This row was not inserted. "
                                    + "Fix the role codes and retry this user.",
                            plaintextUsername, type, tenantId, reason[2]));
                } else {
                    err.put("code", "EGOV_USER_V2_BULK_UNKNOWN_FAILURE");
                    err.put("message", String.format(
                            "User with username='%s' was not inserted but no dedup reason was recorded. "
                                    + "Likely a downstream INSERT failure — check egov-user logs for this row.",
                            plaintextUsername));
                }
                errors.add(err);
            }
        }

        log.info("v2 bulk timings (ms) — encrypt: {}, uniqueness: {}, bcrypt: {}, insert: {}, decrypt: {}, total: {}",
                tEnc - t0, tUniq - tEnc, tHash - tUniq, tIns - tHash, tDec - tIns, tDec - t0);

        return new Result(response, errors);
    }

    /**
     * Hash all survivors' passwords in parallel via the fixed-size bcryptPool.
     * Each hash is independent; passwords are set in place on the User objects.
     */
    private void hashPasswordsInParallel(List<User> survivors) {
        if (survivors.isEmpty()) return;

        List<CompletableFuture<Void>> tasks = survivors.stream()
                .filter(u -> StringUtils.hasText(u.getPassword()))
                .map(u -> CompletableFuture.runAsync(
                        () -> u.setPassword(passwordEncoder.encode(u.getPassword())),
                        bcryptPool))
                .collect(Collectors.toList());

        CompletableFuture
                .allOf(tasks.toArray(new CompletableFuture[0]))
                .join();
    }

    /**
     * eg_user is unique on (username, type, tenantid), so each (tenant, type) group of the
     * batch is looked up on its own. Returns {@link #keyOf} keys of rows already in eg_user.
     */
    private Set<String> findExistingKeys(List<User> users) {
        java.util.Map<String, java.util.Map<String, Set<String>>> usernamesByTenantAndType = new HashMap<>();
        for (User u : users) {
            usernamesByTenantAndType
                    .computeIfAbsent(u.getTenantId(), t -> new HashMap<>())
                    .computeIfAbsent(typeOf(u), t -> new HashSet<>())
                    .add(u.getUsername());
        }
        Set<String> existingKeys = new HashSet<>();
        usernamesByTenantAndType.forEach((tenantId, usernamesByType) ->
                usernamesByType.forEach((type, usernames) -> {
                    for (String username : bulkUserRepository.findExistingUsernames(usernames, tenantId, type)) {
                        existingKeys.add(keyOf(tenantId, type, username));
                    }
                }));
        return existingKeys;
    }

    /**
     * Role codes must exist in MDMS, as in v1 create. All codes of the batch are
     * looked up with one call per state tenant. Returns state tenant -> valid codes.
     */
    private java.util.Map<String, Set<String>> findValidRoleCodes(List<User> users) {
        java.util.Map<String, Set<String>> codesByStateTenant = new HashMap<>();
        for (User u : users) {
            if (u.getRoles() == null) continue;
            for (Role role : u.getRoles()) {
                if (role != null && StringUtils.hasText(role.getCode())) {
                    codesByStateTenant
                            .computeIfAbsent(multiStateInstanceUtil.getStateLevelTenant(u.getTenantId()),
                                    t -> new HashSet<>())
                            .add(role.getCode());
                }
            }
        }
        java.util.Map<String, Set<String>> validByStateTenant = new HashMap<>();
        codesByStateTenant.forEach((stateTenant, codes) ->
                validByStateTenant.put(stateTenant, bulkUserRepository.findValidRoleCodes(codes, stateTenant)));
        return validByStateTenant;
    }

    /**
     * Returns the user's role codes that are blank or not in MDMS, comma separated,
     * or null when all are valid. An empty role list is allowed, as before.
     */
    private String findInvalidRoles(User u, java.util.Map<String, Set<String>> validRoleCodes) {
        if (u.getRoles() == null || u.getRoles().isEmpty()) return null;
        Set<String> valid = validRoleCodes.getOrDefault(
                multiStateInstanceUtil.getStateLevelTenant(u.getTenantId()), Collections.emptySet());
        List<String> invalid = new ArrayList<>();
        for (Role role : u.getRoles()) {
            String code = role == null ? null : role.getCode();
            if (!StringUtils.hasText(code) || !valid.contains(code)) {
                invalid.add(String.valueOf(code));
            }
        }
        return invalid.isEmpty() ? null : String.join(",", invalid);
    }

    private String keyOf(User u) {
        return keyOf(u.getTenantId(), typeOf(u), u.getUsername());
    }

    private String keyOf(String tenantId, String type, String username) {
        return String.format("%s|%s|%s", tenantId, type, username);
    }

    private String typeOf(User u) {
        return u.getType() == null ? "" : u.getType().toString();
    }
}
