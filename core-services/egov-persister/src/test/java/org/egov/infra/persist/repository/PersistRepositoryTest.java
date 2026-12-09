package org.egov.infra.persist.repository;

import ch.qos.logback.core.util.COWArrayList;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.Configuration;
import com.jayway.jsonpath.PathNotFoundException;
import org.egov.infra.persist.web.contract.JsonMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

@ContextConfiguration(classes = {PersistRepository.class})
@ExtendWith(SpringExtension.class)
class PersistRepositoryTest {
    @MockBean
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private ObjectMapper objectMapper;

    @Autowired
    private PersistRepository persistRepository;

    @Test
    void testPersist() {

        this.persistRepository.persist("Query", new ArrayList<>());
    }


    @Test
    void testPersist2() throws DataAccessException {
        when(this.jdbcTemplate.batchUpdate((String) any(), (java.util.List<Object[]>) any()))
                .thenReturn(new int[]{1, 1, 1, 1});

        ArrayList<Object[]> objectArrayList = new ArrayList<>();
        objectArrayList.add(new Object[]{"42"});
        this.persistRepository.persist("Query", objectArrayList);
        verify(this.jdbcTemplate).batchUpdate((String) any(), (java.util.List<Object[]>) any());
    }

    @Test
    void testPersist3() {
        PersistRepository persistRepository = new PersistRepository();
        persistRepository.persist("Query", new ArrayList<>(), "Json Obj", "*");
    }

    @Test
    void testPersist4() {

        PersistRepository persistRepository = new PersistRepository();
        ArrayList<JsonMap> jsonMaps = new ArrayList<>();
        COWArrayList<Object> objectList = (COWArrayList<Object>) mock(COWArrayList.class);
        when(objectList.get(anyInt())).thenReturn(null);
        when(objectList.size()).thenReturn(3);
        persistRepository.persist("Query", jsonMaps, objectList, "*");
        verify(objectList, atLeast(1)).size();
        verify(objectList, atLeast(1)).get(anyInt());
    }

    @Test
    void testGetRows() {
        assertTrue(this.persistRepository.getRows(new ArrayList<>(), "Json Obj", "*").isEmpty());
    }

    @Test
    void testGetRows2() {
        assertTrue(this.persistRepository.getRows(new ArrayList<>(), "Json Obj", "*.").isEmpty());
    }

    @Test
    void testGetRows3() {
        assertTrue(this.persistRepository.getRows(new ArrayList<>(), "Json Obj", ".*").isEmpty());
    }


    private static final String DOC = "{\"h\":{\"name\":\"n\"},"
            + "\"arr\":[{\"b\":\"x\"},{},{\"b\":\"z\"}],"
            + "\"items\":[{\"id\":\"1\",\"name\":\"a\"},{\"id\":\"2\"}]}";

    private static JsonMap jsonMap(String jsonPath) {
        JsonMap jsonMap = new JsonMap();
        jsonMap.setJsonPath(jsonPath);
        return jsonMap;
    }

    private List<Object[]> rowsFor(String json, String basePath, String jsonPath) {
        Object document = Configuration.defaultConfiguration().jsonProvider().parse(json);
        return this.persistRepository.getRows(Arrays.asList(jsonMap(jsonPath)), document, basePath);
    }

    @Test
    void missingLeafOfAPlainPathIsSavedAsNull() {
        List<Object[]> rows = rowsFor(DOC, "$.h", "$.h.nickname");

        assertEquals(1, rows.size());
        assertNull(rows.get(0)[0]);
    }

    @Test
    void missingParentOfAPlainPathStillFailsTheRecord() {
        assertThrows(PathNotFoundException.class, () -> rowsFor(DOC, "$.h", "$.h.addr.city"));
    }

    @Test
    void wildcardPathLeavesOutMissingLeavesLikeMaster() {
        List<Object[]> rows = rowsFor(DOC, "$.h", "$.arr[*].b");

        // master gives ["x","z"]; a null for the element without "b" would be the lenient read
        assertEquals(Arrays.asList("x", "z"), rows.get(0)[0]);
    }

    @Test
    void filterPathWithAMissingLeafFailsTheRecordLikeMaster() {
        // the first item has a name
        List<Object[]> first = rowsFor("{\"items\":[{\"id\":\"1\",\"name\":\"a\"}]}", "$.items.*", "$.items[?(@.id=={id})].name");
        assertEquals("a", first.get(0)[0]);

        // the second has none: master finds no match and get(0) fails; the lenient read would give null
        assertThrows(IndexOutOfBoundsException.class, () -> rowsFor(DOC, "$.items.*", "$.items[?(@.id=={id})].name"));
    }

    @Test
    void multiplePropertiesPathDoesNotAddMissingKeysAsNull() {
        List<Object[]> rows = rowsFor(DOC, "$.h", "$.h['name','nickname']");

        Map<?, ?> value = (Map<?, ?>) rows.get(0)[0];
        assertEquals("n", value.get("name"));
        assertFalse(value.containsKey("nickname"));
    }
}

