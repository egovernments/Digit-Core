package org.egov.infra.persist.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.egov.infra.persist.service.PersistService;
import org.egov.tracer.kafka.CustomKafkaTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Routing tests for the single-record listener: benign duplicates are idempotent successes, transient
 * failures retry in place (rethrow, never dead-lettered), permanent failures go to the DLQ and then to
 * parking once the retry budget is spent, and a pre-serialised String body is never double-encoded.
 */
class PersisterMessageListenerTest {

    private static final String DLQ = "dlq";
    private static final String PARK = "park";
    private static final int MAX_RETRIES = 5;
    private static final String AUDIT_TOPIC = "audit-create";
    private static final String AUDIT_GENERATE = "process-audit-records";

    private PersistService persistService;
    private ObjectMapper objectMapper;
    private CustomKafkaTemplate<String, Object> kafkaTemplate;
    private PrimaryKeyLookup primaryKeyLookup;
    private PersisterMessageListener listener;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        persistService = mock(PersistService.class);
        objectMapper = mock(ObjectMapper.class);
        kafkaTemplate = mock(CustomKafkaTemplate.class);
        primaryKeyLookup = mock(PrimaryKeyLookup.class); // false by default: a unique violation on a business key

        listener = new PersisterMessageListener();
        ReflectionTestUtils.setField(listener, "persistService", persistService);
        ReflectionTestUtils.setField(listener, "objectMapper", objectMapper);
        ReflectionTestUtils.setField(listener, "kafkaTemplate", kafkaTemplate);
        ReflectionTestUtils.setField(listener, "primaryKeyLookup", primaryKeyLookup);
        ReflectionTestUtils.setField(listener, "persistAuditKafkaTopic", AUDIT_TOPIC);
        ReflectionTestUtils.setField(listener, "auditGenerateKafkaTopic", AUDIT_GENERATE);
        ReflectionTestUtils.setField(listener, "deadLetterTopic", DLQ);
        ReflectionTestUtils.setField(listener, "parkingTopic", PARK);
        ReflectionTestUtils.setField(listener, "maxRetries", MAX_RETRIES);
    }

    /** Wrap a SQLState in the kind of unchecked exception JdbcTemplate would surface. */
    private static RuntimeException dbError(String sqlState) {
        return new RuntimeException("db failure", new SQLException("db failure", sqlState));
    }

    private static ConsumerRecord<String, Object> record(String topic, Object value) {
        return new ConsumerRecord<>(topic, 0, 0L, "key", value);
    }

    @Test
    void benignDuplicateIsIdempotentSuccessAndNotDeadLettered() {
        doThrow(dbError("23505")).when(persistService).persist(anyString(), anyString());
        when(primaryKeyLookup.isPrimaryKeyViolation(any())).thenReturn(true);

        listener.onMessage(record("orig", "{\"id\":\"1\"}"));

        // No dead-letter, no park, no audit: a duplicate is a silent idempotent success.
        verify(kafkaTemplate, never()).send(anyString(), any());
    }

    @Test
    void transientFailureIsRethrownForInPlaceRetryAndNeverDeadLettered() {
        doThrow(dbError("08006")).when(persistService).persist(anyString(), anyString());

        assertThrows(TransientPersistException.class,
                () -> listener.onMessage(record("orig", "{\"id\":\"1\"}")));

        // Crucial: a transient (DB-down) failure must NOT be diverted to DLQ or parking.
        verify(kafkaTemplate, never()).send(anyString(), any());
    }

    @Test
    void permanentFreshRecordIsDeadLettered() {
        doThrow(dbError("23502")).when(persistService).persist(anyString(), anyString());

        listener.onMessage(record("orig", "{\"id\":\"1\"}"));

        verify(kafkaTemplate).send(eq(DLQ), any());
        verify(kafkaTemplate, never()).send(eq(PARK), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void permanentRecordFromDlqAtRetryCeilingIsParked() {
        doThrow(dbError("23502")).when(persistService).persist(anyString(), anyString());

        LinkedHashMap<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("source", "orig");
        envelope.put("body", "{\"id\":\"1\"}");
        envelope.put("attempts", MAX_RETRIES); // budget already spent

        listener.onMessage(record(DLQ, envelope));

        // Terminal park, and NOT re-queued to the DLQ -> no infinite loop (R4).
        verify(kafkaTemplate).send(eq(PARK), any());
        verify(kafkaTemplate, never()).send(eq(DLQ), any());
    }

    @Test
    void permanentPoisonInBulkArrayIsIsolatedAndGoodSiblingsPersist() {
        doAnswer(inv -> {
            String json = inv.getArgument(1);
            if (json.contains("bad")) {
                throw dbError("23502"); // not_null_violation - fails the whole array, then only [bad]
            }
            return null;
        }).when(persistService).persist(anyString(), anyString());

        listener.onMessage(record("orig", "[{\"id\":\"g1\"},{\"id\":\"bad\"},{\"id\":\"g2\"}]"));

        // Whole array first, then each of the 3 records individually.
        verify(persistService).persist("orig", "[{\"id\":\"g1\"},{\"id\":\"bad\"},{\"id\":\"g2\"}]");
        verify(persistService).persist("orig", "[{\"id\":\"g1\"}]");
        verify(persistService).persist("orig", "[{\"id\":\"bad\"}]");
        verify(persistService).persist("orig", "[{\"id\":\"g2\"}]");
        // Exactly ONE dead-letter: the poison record alone; nothing parked.
        verify(kafkaTemplate).send(eq(DLQ), argThat(payload ->
                ((java.util.Map<?, ?>) payload).get("body").toString().contains("bad")
                        && !((java.util.Map<?, ?>) payload).get("body").toString().contains("g1")));
        verify(kafkaTemplate, never()).send(eq(PARK), any());
    }

    /**
     * A duplicate row inside a bulk array aborts the whole-array insert with unique_violation
     * (BENIGN). Treating that as a message-level idempotent success would silently drop the
     * not-yet-persisted siblings - they must be persisted individually instead.
     */
    @Test
    void benignDuplicateInBulkArrayDoesNotSilentlyDropSiblings() {
        doAnswer(inv -> {
            String json = inv.getArgument(1);
            if (json.contains("dup")) {
                throw dbError("23505"); // unique_violation on the duplicate row
            }
            return null;
        }).when(persistService).persist(anyString(), anyString());
        when(primaryKeyLookup.isPrimaryKeyViolation(any())).thenReturn(true);

        listener.onMessage(record("orig", "[{\"id\":\"new1\"},{\"id\":\"dup\"},{\"id\":\"new2\"}]"));

        // The two new records are persisted individually; the duplicate is an idempotent success.
        verify(persistService).persist("orig", "[{\"id\":\"new1\"}]");
        verify(persistService).persist("orig", "[{\"id\":\"new2\"}]");
        // Nothing is dead-lettered or parked for a duplicate.
        verify(kafkaTemplate, never()).send(eq(DLQ), any());
        verify(kafkaTemplate, never()).send(eq(PARK), any());
    }

    /** A transient failure mid-isolation must abort the sweep and retry the ORIGINAL message in place. */
    @Test
    void transientFailureDuringIsolationRethrowsAndNothingIsDeadLettered() {
        doAnswer(inv -> {
            String json = inv.getArgument(1);
            if (json.contains("bad") && json.contains("slow")) {
                throw dbError("23502"); // full array fails permanent -> triggers isolation
            }
            if (json.contains("slow")) {
                throw dbError("08006"); // DB dies when this record is retried individually
            }
            if (json.contains("bad")) {
                throw dbError("23502");
            }
            return null;
        }).when(persistService).persist(anyString(), anyString());

        assertThrows(TransientPersistException.class,
                () -> listener.onMessage(record("orig", "[{\"id\":\"slow\"},{\"id\":\"bad\"}]")));

        // The outage must not burn the retry budget of any record.
        verify(kafkaTemplate, never()).send(anyString(), any());
    }

    /**
     * A multi-record body replayed from the DLQ at the retry ceiling: only the still-failing record
     * is parked; its sibling persists (no wholesale parking of good data).
     */
    @Test
    @SuppressWarnings("unchecked")
    void multiRecordDlqBodyAtCeilingParksOnlyTheOffendingRecord() {
        doAnswer(inv -> {
            String json = inv.getArgument(1);
            if (json.contains("bad")) {
                throw dbError("23502");
            }
            return null;
        }).when(persistService).persist(anyString(), anyString());

        LinkedHashMap<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("source", "orig");
        envelope.put("body", "[{\"id\":\"good\"},{\"id\":\"bad\"}]");
        envelope.put("attempts", MAX_RETRIES); // budget already spent

        listener.onMessage(record(DLQ, envelope));

        verify(persistService).persist("orig", "[{\"id\":\"good\"}]");
        verify(kafkaTemplate).send(eq(PARK), argThat(payload ->
                ((java.util.Map<?, ?>) payload).get("body").toString().contains("bad")));
        verify(kafkaTemplate, never()).send(eq(DLQ), any());
    }

    @Test
    void preSerialisedStringBodyIsNotDoubleEncoded() throws Exception {
        doNothing().when(persistService).persist(anyString(), anyString());

        listener.onMessage(record("orig", "{\"id\":\"1\"}"));

        // A String body is passed through verbatim; re-serialising it would double-encode the JSON and
        // PersistService would silently extract no rows.
        verify(objectMapper, never()).writeValueAsString(any());
        verify(persistService).persist(eq("orig"), eq("{\"id\":\"1\"}"));
    }

    @Test
    void structuredObjectBodyIsSerialisedExactlyOnce() throws Exception {
        LinkedHashMap<String, Object> body = new LinkedHashMap<>();
        body.put("id", "1");
        when(objectMapper.writeValueAsString(any())).thenReturn("{\"id\":\"1\"}");
        doNothing().when(persistService).persist(anyString(), anyString());

        listener.onMessage(record("orig", body));

        verify(objectMapper).writeValueAsString(body);
        verify(persistService).persist(eq("orig"), eq("{\"id\":\"1\"}"));
    }

    /** A NEW record that clashes on a business unique key is not "already stored": it must be dead-lettered. */
    @Test
    void businessKeyClashOfANewRecordIsDeadLetteredNotDropped() {
        doThrow(dbError("23505")).when(persistService).persist(anyString(), anyString());
        when(primaryKeyLookup.isPrimaryKeyViolation(any())).thenReturn(false);

        listener.onMessage(record("orig", "{\"id\":\"1\"}"));

        verify(kafkaTemplate).send(eq(DLQ), any());
        verify(kafkaTemplate, never()).send(eq(AUDIT_GENERATE), any());
    }

    /** The audit guard must look at the unwrapped source topic, not the dead-letter topic the replay came on. */
    @Test
    @SuppressWarnings("unchecked")
    void deadLetterReplayOfAnAuditTopicRecordIsNotAudited() {
        doNothing().when(persistService).persist(anyString(), anyString());

        LinkedHashMap<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("source", AUDIT_TOPIC);
        envelope.put("body", "{\"id\":\"1\"}");
        envelope.put("attempts", 1);

        listener.onMessage(record(DLQ, envelope));

        verify(persistService).persist(AUDIT_TOPIC, "{\"id\":\"1\"}");
        verify(kafkaTemplate, never()).send(eq(AUDIT_GENERATE), any());
    }

    /** Records saved one by one after a bulk message failed are audited like the normal path, as objects. */
    @Test
    void recordsPersistedInIsolationAreAudited() {
        ReflectionTestUtils.setField(listener, "objectMapper", new ObjectMapper());
        doAnswer(inv -> {
            String json = inv.getArgument(1);
            if (json.contains("bad")) {
                throw dbError("23502");
            }
            return null;
        }).when(persistService).persist(anyString(), anyString());

        listener.onMessage(record("orig", "[{\"id\":\"g1\"},{\"id\":\"bad\"},{\"id\":\"g2\"}]"));

        verify(kafkaTemplate).send(eq(AUDIT_GENERATE), argThat(payload -> isAuditOf(payload, "orig", "g1")));
        verify(kafkaTemplate).send(eq(AUDIT_GENERATE), argThat(payload -> isAuditOf(payload, "orig", "g2")));
        verify(kafkaTemplate, times(2)).send(eq(AUDIT_GENERATE), any());
        verify(kafkaTemplate, times(1)).send(eq(DLQ), any());
    }

    @Test
    void auditTopicItselfIsNeverAudited() {
        doAnswer(inv -> {
            String json = inv.getArgument(1);
            if (json.contains("bad")) {
                throw dbError("23502");
            }
            return null;
        }).when(persistService).persist(anyString(), anyString());

        listener.onMessage(record(AUDIT_TOPIC, "{\"id\":\"1\"}"));                       // normal path
        listener.onMessage(record(AUDIT_TOPIC, "[{\"id\":\"g1\"},{\"id\":\"bad\"}]"));  // isolation path

        verify(kafkaTemplate, never()).send(eq(AUDIT_GENERATE), any());
    }

    /** An audit send failure after an isolated record was saved must not dead-letter that record. */
    @Test
    void auditFailureInIsolationDoesNotDeadLetterThePersistedRecord() {
        ReflectionTestUtils.setField(listener, "objectMapper", new ObjectMapper());
        doAnswer(inv -> {
            String json = inv.getArgument(1);
            if (json.contains("bad")) {
                throw dbError("23502");
            }
            return null;
        }).when(persistService).persist(anyString(), anyString());
        doThrow(new RuntimeException("broker down")).when(kafkaTemplate).send(eq(AUDIT_GENERATE), any());

        listener.onMessage(record("orig", "[{\"id\":\"g1\"},{\"id\":\"bad\"}]"));

        // only the bad record is dead-lettered
        verify(kafkaTemplate, times(1)).send(eq(DLQ), any());
        verify(kafkaTemplate).send(eq(DLQ), argThat(payload -> ((Map<?, ?>) payload).get("body").toString().contains("bad")));
    }

    /** Audit value is the parsed record: [{"id": <id>}] for the given source topic. */
    private static boolean isAuditOf(Object payload, String topic, String id) {
        Map<?, ?> audit = (Map<?, ?>) payload;
        Object value = audit.get("value");
        return topic.equals(audit.get("topic"))
                && value instanceof java.util.List
                && ((java.util.List<?>) value).size() == 1
                && id.equals(((Map<?, ?>) ((java.util.List<?>) value).get(0)).get("id"));
    }
}
