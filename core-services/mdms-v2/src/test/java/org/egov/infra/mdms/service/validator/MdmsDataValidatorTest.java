
package org.egov.infra.mdms.service.validator;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.egov.infra.mdms.model.Mdms;
import org.egov.infra.mdms.model.MdmsRequest;
import org.egov.infra.mdms.repository.MdmsDataRepository;
import org.egov.infra.mdms.service.SchemaDefinitionService;
import org.egov.tracer.model.CustomException;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
class MdmsDataValidatorTest {

    @Test
    void shouldSkipReferenceValidationWhenXRefSchemaIsEmptyObject() throws Exception {

        // Arrange: Create test data
        ObjectMapper objectMapper = new ObjectMapper();

        Mdms mdms = Mdms.builder()
                .tenantId("pb")
                .schemaCode("Test")
                .data(objectMapper.readTree("{\"code\":\"TEST001\"}"))
                .build();

        MdmsRequest request = MdmsRequest.builder()
                .mdms(mdms)
                .build();

        // Arrange: Create schema with empty x-ref-schema object
        JSONObject schema = new JSONObject()
                .put("type", "object")
                .put("properties", new JSONObject()
                        .put("code", new JSONObject().put("type", "string")))
                .put("x-unique", new org.json.JSONArray().put("code"))
                .put("x-ref-schema", new JSONObject());

        // Mock database repository
        MdmsDataRepository repository = mock(MdmsDataRepository.class);

        when(repository.searchV2(any()))
                .thenReturn(Collections.emptyList());

        MdmsDataValidator validator = new MdmsDataValidator(
                mock(SchemaDefinitionService.class),
                repository
        );

        // Act and Assert
      assertDoesNotThrow(() ->
        validator.validateCreateRequest(request, schema)
);
    }
    @Test
void shouldSkipReferenceValidationWhenXRefSchemaIsEmptyArray() throws Exception {

    ObjectMapper objectMapper = new ObjectMapper();

    Mdms mdms = Mdms.builder()
            .tenantId("pb")
            .schemaCode("Test")
            .data(objectMapper.readTree("{\"code\":\"TEST002\"}"))
            .build();

    MdmsRequest request = MdmsRequest.builder()
            .mdms(mdms)
            .build();

    JSONObject schema = new JSONObject()
            .put("type", "object")
            .put("properties", new JSONObject()
                    .put("code", new JSONObject().put("type", "string")))
            .put("x-unique", new org.json.JSONArray().put("code"))
            .put("x-ref-schema", new org.json.JSONArray());

    MdmsDataRepository repository = mock(MdmsDataRepository.class);

    when(repository.searchV2(any()))
            .thenReturn(Collections.emptyList());

    MdmsDataValidator validator = new MdmsDataValidator(
            mock(SchemaDefinitionService.class),
            repository
    );

    assertDoesNotThrow(() ->
            validator.validateCreateRequest(request, schema)
    );
}
@Test
void shouldThrowExceptionWhenReferencedDataDoesNotExist() throws Exception {

    ObjectMapper objectMapper = new ObjectMapper();

    Mdms mdms = Mdms.builder()
            .tenantId("pb")
            .schemaCode("Test")
            .data(objectMapper.readTree("{\"code\":\"TEST003\"}"))
            .build();

    MdmsRequest request = MdmsRequest.builder()
            .mdms(mdms)
            .build();

    JSONObject reference = new JSONObject()
            .put("fieldPath", "code")
            .put("schemaCode", "ReferenceSchema");

    JSONObject schema = new JSONObject()
            .put("type", "object")
            .put("properties", new JSONObject()
                    .put("code", new JSONObject().put("type", "string")))
            .put("x-unique", new org.json.JSONArray().put("code"))
            .put("x-ref-schema", new org.json.JSONArray().put(reference));

    MdmsDataRepository repository = mock(MdmsDataRepository.class);

    when(repository.searchV2(any()))
            .thenReturn(Collections.emptyList());

    MdmsDataValidator validator = new MdmsDataValidator(
            mock(SchemaDefinitionService.class),
            repository
    );

    assertThrows(CustomException.class, () ->
            validator.validateCreateRequest(request, schema)
    );
}
}