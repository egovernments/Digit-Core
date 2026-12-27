package org.egov.infra.mdms.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.support.serializer.JsonSerializer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchemaDefinitionSerializationTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void preservesEmptyReferenceArrayAcrossKafkaSerialization() throws Exception {
        JsonNode result = roundTrip("[]");
        assertTrue(result.isArray());
        assertEquals(0, result.size());
    }

    @Test
    void preservesReferenceEntriesAcrossKafkaSerialization() throws Exception {
        JsonNode result = roundTrip("[{\"fieldPath\":\"code\",\"schemaCode\":\"Reference\"}]");
        assertTrue(result.isArray());
        assertEquals("Reference", result.get(0).get("schemaCode").asText());
    }

    private JsonNode roundTrip(String references) throws Exception {
        SchemaDefinitionRequest request = mapper.readValue(
                "{\"SchemaDefinition\":{\"definition\":{\"x-ref-schema\":" + references + "}}}",
                SchemaDefinitionRequest.class);
        try (JsonSerializer<SchemaDefinitionRequest> serializer = new JsonSerializer<>();
             JsonDeserializer<Object> deserializer = new JsonDeserializer<>(Object.class, false)) {
            byte[] message = serializer.serialize("save-mdms-schema-definition", request);
            Object decoded = deserializer.deserialize("save-mdms-schema-definition", new RecordHeaders(), message);
            return mapper.valueToTree(decoded).path("SchemaDefinition").path("definition").path("x-ref-schema");
        }
    }
}
