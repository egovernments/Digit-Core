package org.egov.infra.mdms.service.validator;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.egov.infra.mdms.model.Mdms;
import org.egov.infra.mdms.model.MdmsRequest;
import org.egov.infra.mdms.repository.MdmsDataRepository;
import org.egov.infra.mdms.service.SchemaDefinitionService;
import org.egov.tracer.model.CustomException;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MdmsReferenceValidationTest {
    private final MdmsDataRepository repository = mock(MdmsDataRepository.class);
    private final MdmsDataValidator validator = new MdmsDataValidator(mock(SchemaDefinitionService.class), repository);

    private MdmsRequest request() {
        return MdmsRequest.builder().mdms(Mdms.builder()
                .tenantId("pb").schemaCode("Test")
                .data(new ObjectMapper().createObjectNode().put("code", "TEST001"))
                .build()).build();
    }

    private JSONObject schema() throws Exception {
        return new JSONObject().put("type", "object")
                .put("properties", new JSONObject().put("code", new JSONObject().put("type", "string")))
                .put("x-unique", new JSONArray().put("code"));
    }

    @Test
    void acceptsMissingReferenceConfiguration() {
        when(repository.searchV2(any())).thenReturn(Collections.emptyList());
        assertDoesNotThrow(() -> validator.validateCreateRequest(request(), schema()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"abc\"", "null", "42", "{\"unexpected\":true}"})
    void rejectsMalformedReferenceConfiguration(String value) throws Exception {
        when(repository.searchV2(any())).thenReturn(Collections.emptyList());
        JSONObject schema = schema().put("x-ref-schema", new JSONObject("{\"value\":" + value + "}").get("value"));
        assertThrows(CustomException.class, () -> validator.validateCreateRequest(request(), schema));
    }

    @Test
    void acceptsExistingReference() throws Exception {
        when(repository.searchV2(argThat(criteria -> criteria != null && "ReferenceSchema".equals(criteria.getSchemaCode()))))
                .thenReturn(Collections.singletonList(Mdms.builder().build()));
        JSONObject reference = new JSONObject().put("fieldPath", "code").put("schemaCode", "ReferenceSchema");
        JSONObject schema = schema().put("x-ref-schema", new JSONArray().put(reference));
        assertDoesNotThrow(() -> validator.validateCreateRequest(request(), schema));
        verify(repository).searchV2(argThat(criteria -> criteria != null
                && "ReferenceSchema".equals(criteria.getSchemaCode())
                && criteria.getUniqueIdentifiersForRefVerification().contains("TEST001")));
    }
}
