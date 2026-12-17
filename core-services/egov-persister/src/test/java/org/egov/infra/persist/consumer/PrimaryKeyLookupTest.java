package org.egov.infra.persist.consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.BatchUpdateException;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;

import static org.egov.infra.persist.consumer.DbExceptionClassifier.Kind;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A unique_violation is BENIGN only when the catalog says the violated constraint is the primary key.
 * HCM names do not follow a rule: demo.household's primary key is uk_household_id and its business key
 * is uk_household_client_reference_id, so these tests use such names on purpose.
 */
class PrimaryKeyLookupTest {

    private JdbcTemplate jdbcTemplate;
    private PrimaryKeyLookup lookup;

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(JdbcTemplate.class);
        lookup = new PrimaryKeyLookup(jdbcTemplate);
    }

    /** A 23505 as pgjdbc reports it, wrapped the way Spring surfaces it from a batch insert. */
    private static RuntimeException uniqueViolation(String schema, String table, String constraint) {
        StringBuilder fields = new StringBuilder("SERROR\0C23505\0Mduplicate key value violates unique constraint\0");
        if (schema != null) {
            fields.append('s').append(schema).append('\0');
        }
        if (table != null) {
            fields.append('t').append(table).append('\0');
        }
        if (constraint != null) {
            fields.append('n').append(constraint).append('\0');
        }
        PSQLException psql = new PSQLException(new ServerErrorMessage(fields.toString()));
        return new DuplicateKeyException("PreparedStatementCallback", psql);
    }

    private void constraintTypeInSchema(String constraint, String schema, String... types) {
        when(jdbcTemplate.queryForList(anyString(), eq(String.class), eq(constraint), eq(schema)))
                .thenReturn(Arrays.asList(types));
    }

    private Kind classify(Throwable t) {
        return DbExceptionClassifier.classify(t, lookup::isPrimaryKeyViolation);
    }

    @Test
    void primaryKeyViolationIsBenign() {
        constraintTypeInSchema("uk_household_id", "demo", "p");

        assertEquals(Kind.BENIGN, classify(uniqueViolation("demo", "household", "uk_household_id")));
    }

    @Test
    void businessUniqueKeyViolationIsPermanent() {
        constraintTypeInSchema("uk_household_client_reference_id", "demo", "u");

        assertEquals(Kind.PERMANENT, classify(uniqueViolation("demo", "household", "uk_household_client_reference_id")));
    }

    @Test
    void uniqueIndexThatIsNotAConstraintIsPermanent() {
        // CREATE UNIQUE INDEX has no pg_constraint row: it is not the primary key.
        constraintTypeInSchema("idx_household_unique", "demo");

        assertEquals(Kind.PERMANENT, classify(uniqueViolation("demo", "household", "idx_household_unique")));
    }

    @Test
    void missingConstraintNameIsPermanentWithoutAQuery() {
        assertEquals(Kind.PERMANENT, classify(uniqueViolation("demo", "household", null)));
        // a plain SQLException carries no server details at all
        assertEquals(Kind.PERMANENT, classify(new RuntimeException(new SQLException("dup", "23505"))));

        verify(jdbcTemplate, never()).queryForList(anyString(), eq(String.class), any(), any());
    }

    @Test
    void failedLookupIsPermanentAndIsNotCached() {
        when(jdbcTemplate.queryForList(anyString(), eq(String.class), any(), any()))
                .thenThrow(new CannotGetJdbcConnectionException("pool exhausted"));
        RuntimeException error = uniqueViolation("demo", "household", "uk_household_id");

        assertEquals(Kind.PERMANENT, classify(error));
        assertEquals(Kind.PERMANENT, classify(error));

        // not cached, so a later attempt can still find out it was the primary key
        verify(jdbcTemplate, times(2)).queryForList(anyString(), eq(String.class), any(), any());
    }

    @Test
    void cachedAnswerAvoidsASecondQuery() {
        constraintTypeInSchema("uk_household_id", "demo", "p");

        assertEquals(Kind.BENIGN, classify(uniqueViolation("demo", "household", "uk_household_id")));
        assertEquals(Kind.BENIGN, classify(uniqueViolation("demo", "household", "uk_household_id")));

        verify(jdbcTemplate, times(1)).queryForList(anyString(), eq(String.class), any(), any());
    }

    @Test
    void sameConstraintNameInAnotherSchemaIsLookedUpSeparately() {
        constraintTypeInSchema("uk_household_id", "demo", "p");
        constraintTypeInSchema("uk_household_id", "other", "u");

        assertEquals(Kind.BENIGN, classify(uniqueViolation("demo", "household", "uk_household_id")));
        assertEquals(Kind.PERMANENT, classify(uniqueViolation("other", "household", "uk_household_id")));
    }

    @Test
    void withoutSchemaTheTableDecidesAndAmbiguityIsPermanent() {
        when(jdbcTemplate.queryForList(anyString(), eq(String.class), eq("uk_household_id"), eq("household")))
                .thenReturn(Collections.singletonList("p"));
        when(jdbcTemplate.queryForList(anyString(), eq(String.class), eq("uk_member_id"), eq("member")))
                .thenReturn(Arrays.asList("p", "p")); // a "member" table in two schemas

        assertEquals(Kind.BENIGN, classify(uniqueViolation(null, "household", "uk_household_id")));
        assertEquals(Kind.PERMANENT, classify(uniqueViolation(null, "member", "uk_member_id")));
        // neither schema nor table: nothing to look up
        assertEquals(Kind.PERMANENT, classify(uniqueViolation(null, null, "uk_household_id")));
    }

    @Test
    void serverDetailsOnTheBatchNextExceptionAreFound() {
        constraintTypeInSchema("uk_household_id", "demo", "p");
        PSQLException psql = new PSQLException(new ServerErrorMessage(
                "SERROR\0C23505\0Mduplicate key\0sdemo\0thousehold\0nuk_household_id\0"));
        BatchUpdateException batch = new BatchUpdateException("Batch entry 0 was aborted", "23505", new int[0]);
        batch.setNextException(psql);

        assertEquals(Kind.BENIGN, classify(new DuplicateKeyException("PreparedStatementCallback", batch)));
    }
}
