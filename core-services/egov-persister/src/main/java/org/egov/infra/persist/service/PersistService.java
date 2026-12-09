package org.egov.infra.persist.service;

import com.github.zafarkhaja.semver.Version;
import com.jayway.jsonpath.Configuration;
import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.PathNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.egov.infra.persist.repository.PersistRepository;
import org.egov.infra.persist.utils.Utils;
import org.egov.infra.persist.web.contract.JsonMap;
import org.egov.infra.persist.web.contract.Mapping;
import org.egov.infra.persist.web.contract.QueryMap;
import org.egov.infra.persist.web.contract.TopicMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@Slf4j
public class PersistService {

	@Autowired
	private TopicMap topicMap;

	@Autowired
	private PersistRepository persistRepository;

	@Autowired
	private Utils utils;

	@Transactional
	public void persist(String topic, String json) {

		Map<String, List<Mapping>> map = topicMap.getTopicMap();

		Object document = Configuration.defaultConfiguration().jsonProvider().parse(json);
		List<Mapping> applicableMappings = filterMappings(map.get(topic), document);
		log.info("{} applicable configs found!", applicableMappings.size());

		for (Mapping mapping : applicableMappings) {
			List<QueryMap> queryMaps = mapping.getQueryMaps();
			for (QueryMap queryMap : queryMaps) {
				String query = queryMap.getQuery();
				List<JsonMap> jsonMaps = queryMap.getJsonMaps();
				String basePath = queryMap.getBasePath();
				persistRepository.persist(query, jsonMaps, document, basePath);

			}

		}
	}

	/**
	 * Optimized batch persist with query-level row aggregation.
	 *
	 * Instead of executing batchUpdate per message per QueryMap,
	 * this aggregates rows across all messages for each QueryMap
	 * and executes a single batchUpdate per QueryMap.
	 *
	 * Order preservation:
	 * 1. QueryMaps are processed in YAML-defined order (critical for FK dependencies)
	 * 2. Rows within each QueryMap preserve message order (first message's rows first)
	 *
	 * Every mapping that applies to a message is run. A message whose rows cannot be built is
	 * left out whole (never saved in part) and returned with its cause; the rest of the batch is saved.
	 *
	 * @param topic Kafka topic name
	 * @param jsons List of JSON messages from batch
	 * @return the messages left out because their rows could not be built, with the cause
	 */
	@Transactional
	public Map<String, Exception> persist(String topic, List<String> jsons) {

		Map<String, List<Mapping>> map = topicMap.getTopicMap();

		// Step 1: Parse all documents and pair with their applicable mappings
		// Using LinkedHashMap to preserve message order
		Map<Object, List<Mapping>> documentToMappings = new LinkedHashMap<>();
		Map<Object, String> documentToJson = new IdentityHashMap<>();

		for (String json : jsons) {
			Object document = Configuration.defaultConfiguration().jsonProvider().parse(json);
			documentToMappings.put(document, filterMappings(map.get(topic), document));
			documentToJson.put(document, json);
		}

		// Step 2: Group documents by mapping (Mapping has no equals, so every mapping of the topic stays separate)
		Map<Mapping, List<Object>> mappingToDocuments = new LinkedHashMap<>();

		for (Map.Entry<Object, List<Mapping>> entry : documentToMappings.entrySet()) {
			for (Mapping mapping : entry.getValue()) {
				mappingToDocuments.computeIfAbsent(mapping, k -> new ArrayList<>()).add(entry.getKey());
			}
		}

		// Step 3: Build the rows of every mapping and QueryMap before writing anything, so that a message
		// that cannot be built is dropped from all its queries, not saved in part
		Map<Object, Exception> unbuildable = new IdentityHashMap<>();
		List<PendingQuery> pendingQueries = new ArrayList<>();

		for (Map.Entry<Mapping, List<Object>> mappingEntry : mappingToDocuments.entrySet()) {
			Mapping mapping = mappingEntry.getKey();
			List<Object> documents = mappingEntry.getValue();

			log.info("Processing mapping '{}:{}' with {} documents", mapping.getName(), mapping.getVersion(), documents.size());

			// QueryMaps in YAML-defined order (critical for FK/delete-insert order)
			for (QueryMap queryMap : mapping.getQueryMaps()) {
				List<List<Object[]>> rowsPerDocument = new ArrayList<>();

				for (Object document : documents) {
					List<Object[]> rows = Collections.emptyList();
					if (!unbuildable.containsKey(document)) {
						try {
							rows = persistRepository.getRows(queryMap.getJsonMaps(), document, queryMap.getBasePath());
						} catch (Exception e) {
							unbuildable.put(document, e);
							log.warn("Failed to extract rows for basePath '{}': {}", queryMap.getBasePath(), e.getMessage());
						}
					}
					rowsPerDocument.add(rows);
				}
				pendingQueries.add(new PendingQuery(queryMap, documents, rowsPerDocument));
			}
		}

		// Step 4: One batchUpdate per QueryMap for the rows of all documents that could be built.
		// Preserves document order: first message's rows appear first
		for (PendingQuery pending : pendingQueries) {
			String basePath = pending.queryMap.getBasePath();
			List<Object[]> aggregatedRows = new ArrayList<>();
			int skippedDocuments = 0;

			for (int i = 0; i < pending.documents.size(); i++) {
				List<Object[]> rows = pending.rowsPerDocument.get(i);
				if (rows.isEmpty() || unbuildable.containsKey(pending.documents.get(i))) {
					skippedDocuments++;
				} else {
					aggregatedRows.addAll(rows);
				}
			}

			if (!aggregatedRows.isEmpty()) {
				log.info("Executing aggregated batch: {} rows for query (skipped {} docs, basePath: {})",
						aggregatedRows.size(), skippedDocuments, basePath);
				persistRepository.persist(pending.queryMap.getQuery(), aggregatedRows);
			} else if (skippedDocuments > 0) {
				log.warn("No rows to persist for basePath '{}' - all {} documents were skipped",
						basePath, skippedDocuments);
			}
		}

		Map<String, Exception> unbuildableMessages = new LinkedHashMap<>();
		for (Object document : documentToMappings.keySet()) {
			Exception cause = unbuildable.get(document);
			if (cause != null) {
				unbuildableMessages.put(documentToJson.get(document), cause);
			}
		}
		return unbuildableMessages;
	}

	/** The rows built for one QueryMap, one list per document (same order as documents). */
	private static class PendingQuery {
		private final QueryMap queryMap;
		private final List<Object> documents;
		private final List<List<Object[]>> rowsPerDocument;

		private PendingQuery(QueryMap queryMap, List<Object> documents, List<List<Object[]>> rowsPerDocument) {
			this.queryMap = queryMap;
			this.documents = documents;
			this.rowsPerDocument = rowsPerDocument;
		}
	}

	private List<Mapping> filterMappings(List<Mapping> mappings, Object json){
		List<Mapping> filteredMaps = new ArrayList<>();
		String version = "";
		try {
			version = JsonPath.read(json, "$.RequestInfo.ver");
		}catch (PathNotFoundException ignore){
		}
		Version semVer = utils.getSemVer(version);
		for (Mapping map: mappings) {
			if(semVer.satisfies(map.getVersion()))
				filteredMaps.add(map);
		}

		return filteredMaps;
	}

}