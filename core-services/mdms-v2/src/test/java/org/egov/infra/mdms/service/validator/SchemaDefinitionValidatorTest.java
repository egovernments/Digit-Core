package org.egov.infra.mdms.service.validator;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.egov.infra.mdms.model.SchemaDefinition;
import org.egov.infra.mdms.model.SchemaDefinitionRequest;
import org.egov.infra.mdms.repository.SchemaDefinitionRepository;
import org.egov.tracer.model.CustomException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class SchemaDefinitionValidatorTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final SchemaDefinitionValidator validator = new SchemaDefinitionValidator(mock(SchemaDefinitionRepository.class));

    private SchemaDefinitionRequest request(String references) throws Exception {
        ObjectNode definition = (ObjectNode) mapper.readTree("{\"required\":[\"code\"],\"x-unique\":[\"code\"]}");
        if (references != null) {
            definition.set("x-ref-schema", mapper.readTree(references));
        }
        return SchemaDefinitionRequest.builder().schemaDefinition(SchemaDefinition.builder()
                .tenantId("pb").code("Test").definition(definition).build()).build();
    }

    @Test
    void acceptsMissingReferences() throws Exception {
        SchemaDefinitionRequest request = request(null);
        assertDoesNotThrow(() -> validator.validateCreateRequest(request));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "{}", "[{\"fieldPath\":\"code\",\"schemaCode\":\"Reference\"}]"})
    void acceptsReferenceArraysAndLegacyEmptyObject(String references) throws Exception {
        SchemaDefinitionRequest request = request(references);
        assertDoesNotThrow(() -> validator.validateCreateRequest(request));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "\"abc\"", "42", "{\"unexpected\":true}"})
    void rejectsMalformedReferencesAtSchemaCreate(String references) throws Exception {
        SchemaDefinitionRequest request = request(references);
        assertThrows(CustomException.class, () -> validator.validateCreateRequest(request));
    }
}
