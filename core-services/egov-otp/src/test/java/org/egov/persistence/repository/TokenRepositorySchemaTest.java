package org.egov.persistence.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Map;

import org.egov.common.utils.MultiStateInstanceUtil;
import org.egov.domain.model.Token;
import org.egov.domain.model.TokenSearchCriteria;
import org.egov.domain.model.ValidateRequest;
import org.egov.tracer.model.CustomException;
import org.egov.web.util.OtpConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** Checks the SQL and stored tenant that TokenRepository builds, with central instance off and on. */
class TokenRepositorySchemaTest {

    // the queries exactly as in master (no schema)
    private static final String MASTER_INSERT = "insert into eg_token(id,tenantid,tokennumber,tokenidentity,validated,ttlsecs,createddate,createdby,version,createddatenew) values (:id,:tenantId,:tokenNumber,:tokenIdentity,:validated,:ttlSecs,:createdDate,:createdBy,:version,:createddatenew);";
    private static final String MASTER_FIND = "select * from eg_token where tokenidentity=:tokenIdentity and tenantid=:tenantId and ((:timestamp - createddatenew)/1000)::int <= ttlsecs and validated = 'N'";
    private static final String MASTER_VALIDATE = "update eg_token set validated = 'Y' where id = :id";
    private static final String MASTER_BY_ID = "select * from eg_token where id=:id";
    private static final String MASTER_TTL = "update eg_token set ttlsecs = ((:timestamp - createddatenew) / 1000)::int + :ttl where id = :id";

    private NamedParameterJdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc = mock(NamedParameterJdbcTemplate.class);
    }

    // constructor args: stateLevelTenantIdLength, isEnvironmentCentralInstance, stateSchemaIndexPositionInTenantId
    private TokenRepository repository(int stateLevelLength, boolean central, int schemaIndex) {
        return new TokenRepository(jdbc, new MultiStateInstanceUtil(stateLevelLength, central, schemaIndex),
                new OtpConfiguration(900, 6, true));
    }

    private static Token token(String tenantId) {
        return Token.builder().uuid("id-1").tenantId(tenantId).identity("9999999999").number("123456")
                .timeToLiveInSeconds(900L).build();
    }

    private String savedSql() {
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(sql.capture(), anyMap());
        return sql.getValue();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> savedParams() {
        ArgumentCaptor<Map<String, Object>> params = ArgumentCaptor.forClass(Map.class);
        verify(jdbc).update(anyString(), params.capture());
        return params.getValue();
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<Map<String, Object>> findParams(String expectedSql) {
        ArgumentCaptor<Map<String, Object>> params = ArgumentCaptor.forClass(Map.class);
        verify(jdbc).query(eq(expectedSql), params.capture(), any(RowMapper.class));
        return params;
    }

    // ---- central instance OFF: same SQL and same stored tenant as master ----

    @Test
    void off_save_keepsMasterSqlAndTrimsTenantAtFirstDot() {
        Token saved = repository(1, false, 1).save(token("pb.citya"));

        assertEquals(MASTER_INSERT, savedSql());
        assertEquals("pb", savedParams().get("tenantId"));
        assertEquals("pb", saved.getTenantId());
        assertEquals("id-1", saved.getUuid());
    }

    @Test
    void off_save_stateLevelTenantIsStoredAsIs() {
        repository(1, false, 1).save(token("pb"));

        assertEquals(MASTER_INSERT, savedSql());
        assertEquals("pb", savedParams().get("tenantId"));
    }

    @Test
    void off_save_ignoresStateLevelLengthSetting() {
        // master always cuts at the first dot, whatever STATE_LEVEL_TENANTID_LENGTH says
        repository(2, false, 1).save(token("pg.citya"));

        assertEquals("pg", savedParams().get("tenantId"));
    }

    @Test
    void off_save_tenantWithHyphenIsStillAccepted() {
        // master did not check the tenantId format
        repository(1, false, 1).save(token("pb.city-a"));

        assertEquals(MASTER_INSERT, savedSql());
        assertEquals("pb", savedParams().get("tenantId"));
    }

    @Test
    void off_find_keepsMasterSqlAndTrimsTenantAtFirstDot() {
        when(jdbc.query(anyString(), anyMap(), any(RowMapper.class))).thenReturn(Collections.emptyList());

        repository(1, false, 1).findByIdentityAndTenantId(ValidateRequest.builder().otp("123456")
                .identity("9999999999").tenantId("pb.citya").build());

        assertEquals("pb", findParams(MASTER_FIND).getValue().get("tenantId"));
    }

    @Test
    void off_otherQueries_keepMasterSql() {
        TokenRepository repository = repository(1, false, 1);
        when(jdbc.update(anyString(), anyMap())).thenReturn(1);
        when(jdbc.query(anyString(), anyMap(), any(RowMapper.class))).thenReturn(Collections.emptyList());

        repository.markAsValidated(token("pb"));
        repository.updateTTL(token("pb"));
        // _search never checked the tenantId, so a missing one must still work
        repository.findBy(new TokenSearchCriteria("id-1", null));

        verify(jdbc).update(eq(MASTER_VALIDATE), anyMap());
        verify(jdbc).update(eq(MASTER_TTL), anyMap());
        verify(jdbc).query(eq(MASTER_BY_ID), anyMap(), any(RowMapper.class));
    }

    // ---- central instance ON (HCM settings: length 1, schema index 0) ----

    @Test
    void on_save_usesSchemaFromTenantAndStoresStateTenant() {
        Token saved = repository(1, true, 0).save(token("mz.cityx"));

        assertEquals(MASTER_INSERT.replace("eg_token(", "mz.eg_token("), savedSql());
        assertEquals("mz", savedParams().get("tenantId"));
        assertEquals("mz", saved.getTenantId());
    }

    @Test
    void on_save_stateLevelTenantUsesItsOwnSchema() {
        repository(1, true, 0).save(token("demo"));

        assertEquals(MASTER_INSERT.replace("eg_token(", "demo.eg_token("), savedSql());
        assertEquals("demo", savedParams().get("tenantId"));
    }

    @Test
    void on_save_keepsMoreThanFirstPartWhenStateLevelLengthIsTwo() {
        repository(2, true, 1).save(token("pg.citya"));

        assertEquals(MASTER_INSERT.replace("eg_token(", "citya.eg_token("), savedSql());
        assertEquals("pg.citya", savedParams().get("tenantId"));
    }

    @Test
    void on_find_usesSchemaFromTenant() {
        when(jdbc.query(anyString(), anyMap(), any(RowMapper.class))).thenReturn(Collections.emptyList());

        repository(1, true, 0).findByIdentityAndTenantId(ValidateRequest.builder().otp("123456")
                .identity("9999999999").tenantId("mz.cityx").build());

        assertEquals("mz", findParams(MASTER_FIND.replace("from eg_token", "from mz.eg_token")).getValue().get("tenantId"));
    }

    @Test
    void on_otherQueries_useSchemaFromTenant() {
        TokenRepository repository = repository(1, true, 0);
        when(jdbc.update(anyString(), anyMap())).thenReturn(1);
        when(jdbc.query(anyString(), anyMap(), any(RowMapper.class))).thenReturn(Collections.emptyList());

        repository.markAsValidated(token("mz"));
        repository.updateTTL(token("mz"));
        repository.findBy(new TokenSearchCriteria("id-1", "mz.cityx"));

        verify(jdbc).update(eq(MASTER_VALIDATE.replace("update eg_token", "update mz.eg_token")), anyMap());
        verify(jdbc).update(eq(MASTER_TTL.replace("update eg_token", "update mz.eg_token")), anyMap());
        verify(jdbc).query(eq(MASTER_BY_ID.replace("from eg_token", "from mz.eg_token")), anyMap(), any(RowMapper.class));
    }

    @Test
    void on_badTenantId_givesInvalidTenantIdErrorAndNoSql() {
        TokenRepository repository = repository(1, true, 0);

        for (String bad : new String[] {"mz.city-x", "mz.1city", "mz.new city", ".", "", null}) {
            CustomException ex = assertThrows(CustomException.class, () -> repository.save(token(bad)), "save " + bad);
            assertEquals("INVALID_TENANT_ID", ex.getCode());
        }
        assertThrows(CustomException.class, () -> repository.findByIdentityAndTenantId(
                ValidateRequest.builder().otp("1").identity("i").tenantId("mz.city-x").build()));
        assertThrows(CustomException.class, () -> repository.findBy(new TokenSearchCriteria("id-1", null)));
        assertThrows(CustomException.class, () -> repository.markAsValidated(token("mz.city-x")));
        assertThrows(CustomException.class, () -> repository.updateTTL(token("mz.city-x")));

        verifyNoInteractions(jdbc);
    }
}
