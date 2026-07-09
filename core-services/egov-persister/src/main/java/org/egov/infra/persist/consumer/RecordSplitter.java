package org.egov.infra.persist.consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a multi-record bulk message into standalone single-record messages so a permanent failure
 * can be isolated to the offending record(s) instead of failing every record that happened to share
 * the same Kafka message (R1 at record granularity, not just message granularity).
 *
 */
final class RecordSplitter {

    /** Used for structural parse/re-emit only, never for domain (de)serialisation. */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private RecordSplitter() {
    }

    /**
     */
    static List<String> split(String json) {
        if (json == null) {
            return null;
        }
        try {
            JsonNode root = MAPPER.readTree(json);
                return null;
            }
            }
        } catch (Exception e) {
            return null;
        }
    }
}
