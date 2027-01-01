package digit.repository.rowmapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.egov.tracer.model.CustomException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.ResultSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BoundaryEntityRowMapperMalformedJsonTest {

    @ParameterizedTest
    @ValueSource(strings = {"geometry", "additionaldetails"})
    void rejectsMalformedJsonWithParseError(String column) throws Exception {
        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.next()).thenReturn(true, false);
        when(resultSet.getString("id")).thenReturn("boundary-id");
        when(resultSet.getString("code")).thenReturn("boundary-code");
        when(resultSet.getString("tenantid")).thenReturn("pb");
        when(resultSet.getString("createdby")).thenReturn("creator");
        when(resultSet.getString("lastmodifiedby")).thenReturn("modifier");
        when(resultSet.getLong("createdtime")).thenReturn(1L);
        when(resultSet.getLong("lastmodifiedtime")).thenReturn(1L);

        when(resultSet.getString("geometry")).thenReturn("{\"type\":\"Point\",\"coordinates\":[10,20]}");
        when(resultSet.getString("additionaldetails")).thenReturn("{\"name\":\"Boundary\"}");
        when(resultSet.getString(column)).thenReturn("{invalid");

        BoundaryEntityRowMapper mapper = new BoundaryEntityRowMapper(new ObjectMapper());

        CustomException error = assertThrows(CustomException.class, () -> mapper.extractData(resultSet));
        assertEquals("JSON_PARSE_ERROR", error.getCode());
        assertEquals("Failed to parse either additional details or geometry json", error.getMessage());
    }
}
