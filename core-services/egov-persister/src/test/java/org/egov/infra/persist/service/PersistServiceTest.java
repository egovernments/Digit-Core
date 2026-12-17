package org.egov.infra.persist.service;

import com.github.zafarkhaja.semver.Version;
import com.jayway.jsonpath.PathNotFoundException;
import org.egov.infra.persist.repository.PersistRepository;
import org.egov.infra.persist.utils.Utils;
import org.egov.infra.persist.web.contract.Mapping;
import org.egov.infra.persist.web.contract.QueryMap;
import org.egov.infra.persist.web.contract.TopicMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import org.mockito.InOrder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ContextConfiguration(classes = {PersistService.class})
@ExtendWith(SpringExtension.class)
class PersistServiceTest {
    @MockBean
    private PersistRepository persistRepository;

    @Autowired
    private PersistService persistService;

    @MockBean
    private TopicMap topicMap;

    @MockBean
    private Utils utils;

    @Test
    void testPersist() throws Exception  {
        when(this.utils.getSemVer((String) any())).thenReturn(Version.forIntegers(1));
        when(this.topicMap.getTopicMap()).thenReturn(new HashMap<>());
    }


    @Test
    void testPersistPathNotFound() {
        when(this.utils.getSemVer((String) any())).thenReturn(Version.forIntegers(1));
        when(this.topicMap.getTopicMap()).thenThrow(new PathNotFoundException("An error occurred"));
        assertThrows(PathNotFoundException.class, () -> this.persistService.persist("Topic", "Json"));
        verify(this.topicMap).getTopicMap();
    }

    @Test
    void testPersistWithTopicOnly() {
        when(this.topicMap.getTopicMap()).thenReturn(new HashMap<>());
        this.persistService.persist("Topic", new ArrayList<>());
        verify(this.topicMap).getTopicMap();
    }


    @Test
    void testPersistError() {
        when(this.utils.getSemVer((String) any())).thenThrow(new PathNotFoundException("An error occurred"));
        when(this.topicMap.getTopicMap()).thenReturn(new HashMap<>());

        ArrayList<String> stringList = new ArrayList<>();
        stringList.add("foo");
        assertThrows(PathNotFoundException.class, () -> this.persistService.persist("Topic", stringList));
        verify(this.utils).getSemVer((String) any());
        verify(this.topicMap).getTopicMap();
    }

    private static final String GOOD = "{\"id\":\"good\"}";
    private static final String BAD = "{\"id\":\"bad\"}";

    private static QueryMap queryMap(String query, String basePath) {
        QueryMap queryMap = new QueryMap();
        queryMap.setQuery(query);
        queryMap.setBasePath(basePath);
        return queryMap;
    }

    private static Mapping mapping(String name, QueryMap... queryMaps) {
        Mapping mapping = new Mapping();
        mapping.setName(name);
        mapping.setVersion(">=1.0.0");
        mapping.setQueryMaps(Arrays.asList(queryMaps));
        return mapping;
    }

    private void topicHasMappings(Mapping... mappings) {
        Map<String, List<Mapping>> topics = new HashMap<>();
        topics.put("Topic", Arrays.asList(mappings));
        when(this.topicMap.getTopicMap()).thenReturn(topics);
        when(this.utils.getSemVer((String) any())).thenReturn(Version.forIntegers(1));
    }

    /** Rows are one cell holding the message id, so the tests can see whose rows were written. */
    private void rowsAreTheMessageId(String basePath) {
        when(this.persistRepository.getRows(anyList(), any(), eq(basePath))).thenAnswer(inv ->
                new ArrayList<>(Collections.singletonList(new Object[]{((Map<?, ?>) inv.getArgument(1)).get("id")})));
    }

    private static List<Object> firstCells(List<Object[]> rows) {
        List<Object> cells = new ArrayList<>();
        rows.forEach(row -> cells.add(row[0]));
        return cells;
    }

    @SuppressWarnings("unchecked")
    private List<Object> rowsWrittenBy(String query) {
        org.mockito.ArgumentCaptor<List<Object[]>> rows = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(this.persistRepository).persist(eq(query), rows.capture());
        return firstCells(rows.getValue());
    }

    @Test
    void batchRunsEveryMappingEvenWithTheSameNameAndVersion() {
        // two mappings without a name (same key "null:>=1.0.0") for one topic
        topicHasMappings(mapping(null, queryMap("INSERT A", "$.a")), mapping(null, queryMap("INSERT B", "$.b")));
        rowsAreTheMessageId("$.a");
        rowsAreTheMessageId("$.b");

        Map<String, Exception> unbuildable = this.persistService.persist("Topic", Arrays.asList(GOOD, "{\"id\":\"other\"}"));

        assertTrue(unbuildable.isEmpty());
        // each message once per mapping: no row built twice, and the second mapping is not dropped
        assertEquals(Arrays.asList("good", "other"), rowsWrittenBy("INSERT A"));
        assertEquals(Arrays.asList("good", "other"), rowsWrittenBy("INSERT B"));
        verify(this.persistRepository, times(2)).getRows(anyList(), any(), eq("$.a"));
        verify(this.persistRepository, times(2)).getRows(anyList(), any(), eq("$.b"));
    }

    @Test
    void batchRunsQueriesInYamlOrderForAllMessages() {
        topicHasMappings(mapping("one", queryMap("INSERT PARENT", "$.p"), queryMap("INSERT CHILD", "$.c")));
        rowsAreTheMessageId("$.p");
        rowsAreTheMessageId("$.c");

        this.persistService.persist("Topic", Arrays.asList(GOOD, "{\"id\":\"other\"}"));

        InOrder inOrder = inOrder(this.persistRepository);
        inOrder.verify(this.persistRepository).persist(eq("INSERT PARENT"), anyList());
        inOrder.verify(this.persistRepository).persist(eq("INSERT CHILD"), anyList());
    }

    @Test
    void batchReturnsMessageWhoseRowsCannotBeBuiltAndSavesTheRest() {
        topicHasMappings(mapping("one", queryMap("INSERT A", "$.a")));
        IllegalStateException cause = new IllegalStateException("cannot build");
        when(this.persistRepository.getRows(anyList(), any(), eq("$.a"))).thenAnswer(inv -> {
            Object id = ((Map<?, ?>) inv.getArgument(1)).get("id");
            if ("bad".equals(id)) {
                throw cause;
            }
            return new ArrayList<>(Collections.singletonList(new Object[]{id}));
        });

        Map<String, Exception> unbuildable = this.persistService.persist("Topic", Arrays.asList(GOOD, BAD));

        assertEquals(Collections.singleton(BAD), unbuildable.keySet());
        assertSame(cause, unbuildable.get(BAD));
        assertEquals(Collections.singletonList("good"), rowsWrittenBy("INSERT A"));
    }

    @Test
    void batchDropsAMessageFromAllItsQueriesWhenOneQueryCannotBeBuilt() {
        topicHasMappings(mapping("one", queryMap("INSERT PARENT", "$.p"), queryMap("INSERT CHILD", "$.c")));
        rowsAreTheMessageId("$.p");
        // the bad message builds its parent row but not its child row
        when(this.persistRepository.getRows(anyList(), any(), eq("$.c"))).thenAnswer(inv -> {
            Object id = ((Map<?, ?>) inv.getArgument(1)).get("id");
            if ("bad".equals(id)) {
                throw new IllegalStateException("cannot build child");
            }
            return new ArrayList<>(Collections.singletonList(new Object[]{id}));
        });

        Map<String, Exception> unbuildable = this.persistService.persist("Topic", Arrays.asList(BAD, GOOD));

        assertEquals(Collections.singleton(BAD), unbuildable.keySet());
        // no parent row without its child row
        assertEquals(Collections.singletonList("good"), rowsWrittenBy("INSERT PARENT"));
        assertEquals(Collections.singletonList("good"), rowsWrittenBy("INSERT CHILD"));
    }

    @Test
    void batchWritesNothingWhenEveryMessageIsUnbuildable() {
        topicHasMappings(mapping("one", queryMap("INSERT A", "$.a")));
        when(this.persistRepository.getRows(anyList(), any(), anyString())).thenThrow(new IllegalStateException("cannot build"));

        Map<String, Exception> unbuildable = this.persistService.persist("Topic", Arrays.asList(GOOD, BAD));

        assertEquals(Arrays.asList(GOOD, BAD), new ArrayList<>(unbuildable.keySet()));
        verify(this.persistRepository, never()).persist(anyString(), anyList());
    }
}

