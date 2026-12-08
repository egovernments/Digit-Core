package org.egov.id.service;

import org.egov.id.model.IdRequest;
import org.egov.id.model.RequestInfo;
import org.egov.tracer.model.CustomException;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class IdGenerationServiceSequenceNameTest {

    private List<String> generateIds(JdbcTemplate jdbcTemplate, String format) throws Exception {
        IdGenerationService idGenerationService = new IdGenerationService();
        ReflectionTestUtils.setField(idGenerationService, "jdbcTemplate", jdbcTemplate);
        IdRequest idRequest = new IdRequest(null, "pb.amritsar", format, 1);
        return ReflectionTestUtils.invokeMethod(idGenerationService, "getFormattedId",
                idRequest, new RequestInfo(), false);
    }

    @Test
    void testSequenceNameWithSqlIsRejectedBeforeAnyQuery() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        String[] maliciousFormats = {
                "PT-[SEQ_X') FROM GENERATE_SERIES(1,1); DROP TABLE id_generator; --]",
                "PT-[seq_x'||(select version())||']",
                "PT-[SEQ_A; CREATE ROLE x]",
                "PT-[SEQ A]",
                "PT-[SEQ-A]",
                "PT-[SEQ_A.B.C]"
        };
        for (String format : maliciousFormats) {
            CustomException ex = assertThrows(CustomException.class, () -> generateIds(jdbcTemplate, format));
            assertEquals("INVALID_SEQ_NAME", ex.getCode());
        }
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void testValidSequenceNameIsQueried() throws Exception {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        List<String> seq = new ArrayList<>();
        seq.add("7");
        when(jdbcTemplate.queryForList(eq("SELECT NEXTVAL ('SEQ_EG_PT_PTID') FROM GENERATE_SERIES(1,?)"),
                any(Object[].class), eq(String.class))).thenReturn(seq);

        List<String> ids = generateIds(jdbcTemplate, "PT-[SEQ_EG_PT_PTID]");

        assertEquals(1, ids.size());
        assertEquals("PT-000007", ids.get(0));
    }
}
