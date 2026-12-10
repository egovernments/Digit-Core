package org.egov.user.v2;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.utils.MultiStateInstanceUtil;
import org.egov.user.domain.model.Role;
import org.egov.user.domain.model.User;
import org.egov.user.domain.model.enums.UserType;
import org.egov.user.domain.service.utils.EncryptionDecryptionUtil;
import org.egov.user.domain.service.utils.UserUtils;
import org.egov.user.persistence.repository.RoleRepository;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.web.client.RestTemplate;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Matchers.any;
import static org.mockito.Matchers.anyList;
import static org.mockito.Matchers.anyString;
import static org.mockito.Matchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Runs v2 bulk create against in-memory eg_user / eg_userrole_v1 tables, through the Spring beans
 * (so @Transactional proxies apply). Encryption, MDMS and the id sequence are stubbed.
 */
public class BulkUserCreateDbTest {

    private static final List<String> MDMS_ROLES = Arrays.asList("EMPLOYEE", "DISTRIBUTOR", "CITIZEN");

    private AnnotationConfigApplicationContext context;
    private BulkUserService service;
    private BulkUserRepository repository;
    private MdmsRoles mdms;
    private JdbcTemplate db;

    @Before
    public void setUp() {
        Map<String, Object> props = new HashMap<>();
        props.put("mdms.roles.filter", "[?(@.code IN [$code])]");
        props.put("mdms.roles.masterName", "roles");
        props.put("mdms.roles.moduleName", "ACCESSCONTROL-ROLES");
        props.put("mdms.host", "http://mdms");
        props.put("mdms.path", "/egov-mdms-service/v1/_search");
        context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("bulk-test", props));
        // mocks go in as plain singletons so Spring does not try to fill their @Autowired fields
        context.getBeanFactory().registerSingleton("multiStateInstanceUtil", multiStateInstanceUtil());
        context.getBeanFactory().registerSingleton("encryptionDecryptionUtil", encryptionDecryptionUtil());
        context.register(Config.class);
        context.refresh();
        service = context.getBean(BulkUserService.class);
        repository = context.getBean(BulkUserRepository.class);
        mdms = context.getBean(MdmsRoles.class);
        db = new JdbcTemplate(context.getBean(DataSource.class));
    }

    @After
    public void tearDown() {
        context.close();
    }

    @Test
    public void existing_employee_in_city_tenant_gives_row_error_not_failed_request() {
        existingUser(1L, "emp_taken", "EMPLOYEE", "pb.amritsar");
        // first row is a citizen, so a lookup built from the first row alone checks (pb, CITIZEN)
        List<User> incoming = Arrays.asList(
                user("cit_new", UserType.CITIZEN, "pb.jalandhar"),
                user("emp_taken", UserType.EMPLOYEE, "pb.amritsar"),
                user("emp_new", UserType.EMPLOYEE, "pb.amritsar"));

        BulkUserService.Result result = service.createUsersBulk(incoming, requestInfo(1L));

        assertThat(result.users).hasSize(3);
        assertThat(createdUsernames(result)).containsOnly("cit_new", "emp_new").hasSize(2);
        assertThat(result.errors).hasSize(1);
        assertThat(result.errors.get(0))
                .containsEntry("username", "emp_taken")
                .containsEntry("code", "EGOV_USER_V2_BULK_USERNAME_ALREADY_EXISTS_IN_DB");
        assertThat((String) result.errors.get(0).get("message")).contains("type=EMPLOYEE", "tenantId=pb.amritsar");
        assertThat(userCount()).isEqualTo(2);
    }

    @Test
    public void same_username_with_other_type_or_tenant_is_not_a_duplicate() {
        existingUser(1L, "shared", "CITIZEN", "pb");
        List<User> incoming = Arrays.asList(
                user("shared", UserType.CITIZEN, "pb.amritsar"),    // citizens are stored at pb, so this one exists
                user("shared", UserType.EMPLOYEE, "pb.amritsar"),   // other type
                user("shared", UserType.EMPLOYEE, "pb.jalandhar")); // other tenant

        BulkUserService.Result result = service.createUsersBulk(incoming, requestInfo(1L));

        assertThat(result.users).hasSize(3);
        List<User> created = result.users.stream().filter(u -> u.getId() != null).collect(Collectors.toList());
        assertThat(created).hasSize(2);
        assertThat(created).extracting(User::getType).containsOnly(UserType.EMPLOYEE);
        assertThat(created).extracting(User::getTenantId).containsOnly("pb.amritsar", "pb.jalandhar");
        assertThat(result.errors).hasSize(1);
        assertThat(result.errors.get(0))
                .containsEntry("username", "shared")
                .containsEntry("code", "EGOV_USER_V2_BULK_USERNAME_ALREADY_EXISTS_IN_DB");
        assertThat((String) result.errors.get(0).get("message")).contains("type=CITIZEN", "tenantId=pb");
        assertThat(userCount()).isEqualTo(2);
    }

    @Test
    public void row_with_unknown_or_blank_role_is_rejected_and_other_rows_are_created() {
        List<User> incoming = Arrays.asList(
                user("ok_1", UserType.EMPLOYEE, "pb.amritsar", role("EMPLOYEE")),
                user("bad_role", UserType.EMPLOYEE, "pb.amritsar", role("EMPLOYEE"), role("NOT_A_ROLE")),
                user("blank_role", UserType.EMPLOYEE, "pb.amritsar", role(" ")),
                user("ok_2", UserType.EMPLOYEE, "pb.jalandhar", role("DISTRIBUTOR")));

        BulkUserService.Result result = service.createUsersBulk(incoming, requestInfo(1L));

        assertThat(result.users).hasSize(4);
        assertThat(createdUsernames(result)).containsOnly("ok_1", "ok_2").hasSize(2);
        assertThat(result.errors).hasSize(2);
        Map<String, Map<String, Object>> errorByUsername = result.errors.stream()
                .collect(Collectors.toMap(e -> (String) e.get("username"), e -> e));
        assertThat(errorByUsername.keySet()).containsOnly("bad_role", "blank_role");
        assertThat(errorByUsername.get("bad_role")).containsEntry("code", "EGOV_USER_V2_BULK_INVALID_ROLE");
        assertThat((String) errorByUsername.get("bad_role").get("message")).contains("NOT_A_ROLE");
        assertThat(errorByUsername.get("blank_role")).containsEntry("code", "EGOV_USER_V2_BULK_INVALID_ROLE");
        assertThat(userCount()).isEqualTo(2);
        assertThat(db.queryForList("SELECT role_code FROM eg_userrole_v1", String.class))
                .containsOnly("EMPLOYEE", "DISTRIBUTOR").hasSize(2);
        // both rows are under state tenant pb, so one MDMS lookup covers the batch
        assertThat(mdms.calls.get()).isEqualTo(1);
    }

    @Test
    public void row_with_empty_or_missing_roles_is_still_created() {
        User emptyRoles = user("no_roles", UserType.EMPLOYEE, "pb.amritsar");
        User nullRoles = user("null_roles", UserType.EMPLOYEE, "pb.amritsar");
        nullRoles.setRoles(null);

        BulkUserService.Result result = service.createUsersBulk(Arrays.asList(emptyRoles, nullRoles), requestInfo(1L));

        assertThat(createdUsernames(result)).containsOnly("no_roles", "null_roles").hasSize(2);
        assertThat(result.errors).isEmpty();
        assertThat(userCount()).isEqualTo(2);
    }

    @Test
    public void createdby_and_lastmodifiedby_come_from_request_info_user() {
        service.createUsersBulk(Collections.singletonList(user("audit_1", UserType.EMPLOYEE, "pb.amritsar")),
                requestInfo(42L));

        Map<String, Object> row = db.queryForMap(
                "SELECT createdby, lastmodifiedby FROM eg_user WHERE username = 'audit_1'");
        assertThat(row.get("createdby")).isEqualTo(42L);
        assertThat(row.get("lastmodifiedby")).isEqualTo(42L);
    }

    @Test
    public void failed_role_insert_rolls_back_the_user_insert() {
        // role_code is varchar(50) as in eg_role, so the role batch fails after the eg_user batch ran
        char[] longCode = new char[60];
        Arrays.fill(longCode, 'R');
        List<User> users = Arrays.asList(
                user("tx_1", UserType.EMPLOYEE, "pb.amritsar", role("EMPLOYEE")),
                user("tx_2", UserType.EMPLOYEE, "pb.amritsar", role(new String(longCode))));
        for (User u : users) {
            u.setUuid(UUID.randomUUID().toString());
            u.setPassword("hashed");
        }

        assertThatThrownBy(() -> repository.createBulk(users)).isInstanceOf(DataAccessException.class);

        assertThat(userCount()).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM eg_userrole_v1", Integer.class)).isZero();
    }

    // --- helpers ---

    private void existingUser(long id, String username, String type, String tenantId) {
        db.update("INSERT INTO eg_user (id, uuid, tenantid, username, password, type, active) VALUES (?,?,?,?,?,?,?)",
                id, "existing-" + id, tenantId, username, "x", type, true);
    }

    private int userCount() {
        return db.queryForObject("SELECT count(*) FROM eg_user WHERE uuid NOT LIKE 'existing-%'", Integer.class);
    }

    private static List<String> createdUsernames(BulkUserService.Result result) {
        return result.users.stream().filter(u -> u.getId() != null).map(User::getUsername)
                .collect(Collectors.toList());
    }

    private static User user(String username, UserType type, String tenantId, Role... roles) {
        return User.builder()
                .username(username)
                .name("Name " + username)
                .type(type)
                .tenantId(tenantId)
                .password("plain-pass")
                .active(true)
                .roles(new HashSet<>(Arrays.asList(roles)))
                .build();
    }

    private static Role role(String code) {
        return Role.builder().code(code).build();
    }

    private static RequestInfo requestInfo(Long userId) {
        return RequestInfo.builder()
                .userInfo(org.egov.common.contract.request.User.builder().id(userId).uuid("caller-uuid").build())
                .build();
    }

    private static MultiStateInstanceUtil multiStateInstanceUtil() {
        MultiStateInstanceUtil util = mock(MultiStateInstanceUtil.class);
        when(util.getStateLevelTenant(anyString())).thenAnswer(inv -> ((String) inv.getArguments()[0]).split("\\.")[0]);
        return util;
    }

    private static EncryptionDecryptionUtil encryptionDecryptionUtil() {
        EncryptionDecryptionUtil util = mock(EncryptionDecryptionUtil.class);
        // enc-service hands back new objects, so return copies rather than the same instances
        when(util.encryptObject(anyList(), eq("User"), eq(User.class)))
                .thenAnswer(inv -> copies(inv.getArguments()[0]));
        when(util.decryptObject(anyList(), eq("UserSelf"), eq(User.class), any(RequestInfo.class)))
                .thenAnswer(inv -> copies(inv.getArguments()[0]));
        return util;
    }

    @SuppressWarnings("unchecked")
    private static List<User> copies(Object users) {
        return ((List<User>) users).stream().map(u -> u.toBuilder().build()).collect(Collectors.toList());
    }

    @Configuration
    @EnableTransactionManagement
    @Import({BulkUserService.class, BulkUserRepository.class, RoleRepository.class, UserUtils.class})
    static class Config {

        @Bean
        EmbeddedDatabase dataSource() {
            EmbeddedDatabase database = new EmbeddedDatabaseBuilder()
                    .generateUniqueName(true).setType(EmbeddedDatabaseType.H2).build();
            JdbcTemplate ddl = new JdbcTemplate(database);
            ddl.execute("CREATE TABLE eg_user (id BIGINT NOT NULL, uuid VARCHAR(64), tenantid VARCHAR(256) NOT NULL, "
                    + "salutation VARCHAR(5), dob TIMESTAMP, locale VARCHAR(16), username VARCHAR(180) NOT NULL, "
                    + "password VARCHAR(128) NOT NULL, pwdexpirydate TIMESTAMP, mobilenumber VARCHAR(150), "
                    + "altcontactnumber VARCHAR(150), emailid VARCHAR(300), active BOOLEAN, name VARCHAR(250), "
                    + "gender SMALLINT, pan VARCHAR(65), aadhaarnumber VARCHAR(85), type VARCHAR(50) NOT NULL, "
                    + "guardian VARCHAR(250), guardianrelation VARCHAR(32), signature VARCHAR(36), "
                    + "accountlocked BOOLEAN, bloodgroup VARCHAR(32), photo VARCHAR(36), "
                    + "identificationmark VARCHAR(300), createddate TIMESTAMP, lastmodifieddate TIMESTAMP, "
                    + "createdby BIGINT, lastmodifiedby BIGINT, alternatemobilenumber VARCHAR(150), "
                    + "PRIMARY KEY (id, tenantid), "
                    + "CONSTRAINT eg_user_user_name_tenant UNIQUE (username, type, tenantid))");
            ddl.execute("CREATE TABLE eg_userrole_v1 (role_code VARCHAR(50), role_tenantid VARCHAR(256), "
                    + "user_id BIGINT, user_tenantid VARCHAR(256), lastmodifieddate TIMESTAMP, "
                    + "CONSTRAINT fk_user_role_v1 FOREIGN KEY (user_id, user_tenantid) REFERENCES eg_user (id, tenantid))");
            return database;
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }

        @Bean
        NamedParameterJdbcTemplate namedParameterJdbcTemplate(DataSource dataSource) {
            return new NamedParameterJdbcTemplate(dataSource);
        }

        @Bean
        JdbcTemplate jdbcTemplate(DataSource dataSource) {
            return new SequenceJdbcTemplate(dataSource);
        }

        @Bean
        MdmsRoles restTemplate() {
            return new MdmsRoles();
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        PasswordEncoder passwordEncoder() {
            return new PasswordEncoder() {
                @Override
                public String encode(CharSequence raw) {
                    return "hashed-" + raw;
                }

                @Override
                public boolean matches(CharSequence raw, String encoded) {
                    return encode(raw).equals(encoded);
                }
            };
        }

        @Bean(name = "bcryptPool", destroyMethod = "shutdownNow")
        ExecutorService bcryptPool() {
            return Executors.newFixedThreadPool(2);
        }

    }

    /** H2 cannot run the Postgres sequence query, so ids come from a counter. */
    static class SequenceJdbcTemplate extends JdbcTemplate {
        private final AtomicLong next = new AtomicLong(1000);

        SequenceJdbcTemplate(DataSource dataSource) {
            super(dataSource);
        }

        @Override
        public <T> List<T> queryForList(String sql, Class<T> elementType, Object... args) {
            List<T> ids = new ArrayList<>();
            for (int i = 0; i < (Integer) args[0]; i++) {
                ids.add(elementType.cast(next.getAndIncrement()));
            }
            return ids;
        }
    }

    /** Stands in for the MDMS search: only MDMS_ROLES exist. Counts calls. */
    static class MdmsRoles extends RestTemplate {
        final AtomicInteger calls = new AtomicInteger();

        @Override
        public <T> T postForObject(String url, Object request, Class<T> responseType, Object... uriVariables) {
            calls.incrementAndGet();
            ObjectNode root = new ObjectMapper().createObjectNode();
            ArrayNode roles = root.putObject("MdmsRes").putObject("ACCESSCONTROL-ROLES").putArray("roles");
            for (String code : MDMS_ROLES) {
                roles.addObject().put("code", code).put("name", code);
            }
            return responseType.cast(root);
        }
    }
}
