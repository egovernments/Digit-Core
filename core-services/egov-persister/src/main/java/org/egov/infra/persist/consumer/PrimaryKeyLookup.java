package org.egov.infra.persist.consumer;

import lombok.extern.slf4j.Slf4j;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tells whether a unique_violation (23505) hit the table's primary key, so a redelivered record (same
 * primary key, already stored) can be told apart from a NEW record that collides on a business key.
 *
 * <p>The answer comes from the database catalog, not from the constraint name: HCM tables follow no
 * naming rule (the primary key of household is {@code uk_household_id}, its business key is
 * {@code uk_household_client_reference_id}). The catalog is read only when a unique violation happens,
 * and the answer is cached per constraint. A missing constraint name or a failed lookup counts as
 * "not the primary key", so the record goes to the dead-letter topic instead of being dropped.</p>
 */
@Component
@Slf4j
public class PrimaryKeyLookup {

    private static final String CONSTRAINT_TYPE_IN_SCHEMA = "SELECT c.contype FROM pg_constraint c"
            + " JOIN pg_namespace n ON n.oid = c.connamespace WHERE c.conname = ? AND n.nspname = ?";

    private static final String CONSTRAINT_TYPE_ON_TABLE = "SELECT c.contype FROM pg_constraint c"
            + " JOIN pg_class t ON t.oid = c.conrelid WHERE c.conname = ? AND t.relname = ?";

    private final JdbcTemplate jdbcTemplate;

    /** Key: schema, table, constraint (schema can be null). Failed lookups are not cached. */
    private final Map<List<String>, Boolean> cache = new ConcurrentHashMap<>();

    @Autowired
    public PrimaryKeyLookup(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean isPrimaryKeyViolation(Throwable t) {
        ServerErrorMessage error = serverError(t);
        if (error == null || error.getConstraint() == null
                || (error.getSchema() == null && error.getTable() == null)) {
            return false;
        }
        List<String> key = Arrays.asList(error.getSchema(), error.getTable(), error.getConstraint());
        Boolean cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        try {
            boolean primaryKey = lookup(error.getSchema(), error.getTable(), error.getConstraint());
            cache.put(key, primaryKey);
            return primaryKey;
        } catch (Exception e) {
            log.warn("Could not read constraint {} from the catalog - treating the unique violation as a new record",
                    error.getConstraint(), e);
            return false;
        }
    }

    private boolean lookup(String schema, String table, String constraint) {
        if (schema != null) {
            // A primary key and a unique key cannot share a name in one schema (each owns an index of that name).
            return jdbcTemplate.queryForList(CONSTRAINT_TYPE_IN_SCHEMA, String.class, constraint, schema).contains("p");
        }
        List<String> types = jdbcTemplate.queryForList(CONSTRAINT_TYPE_ON_TABLE, String.class, constraint, table);
        // Same table name in more than one schema: we cannot tell which one failed.
        return types.size() == 1 && "p".equals(types.get(0));
    }

    /** Walks the cause chain like the classifier; a batch failure keeps the server details on the next exception. */
    private static ServerErrorMessage serverError(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            for (Throwable e = c; e != null; e = (e instanceof SQLException) ? ((SQLException) e).getNextException() : null) {
                if (e instanceof PSQLException && ((PSQLException) e).getServerErrorMessage() != null) {
                    return ((PSQLException) e).getServerErrorMessage();
                }
            }
        }
        return null;
    }
}
