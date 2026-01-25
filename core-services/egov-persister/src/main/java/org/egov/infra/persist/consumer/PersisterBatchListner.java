package org.egov.infra.persist.consumer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.egov.infra.persist.service.PersistService;
import org.egov.tracer.kafka.CustomKafkaTemplate;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.listener.BatchMessageListener;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;


@Service
@Slf4j
public class PersisterBatchListner implements BatchMessageListener<String, Object> {

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PersistService persistService;

    @Autowired
    private CustomKafkaTemplate kafkaTemplate;

    @Value("${audit.persist.kafka.topic}")
    private String persistAuditKafkaTopic;

    @Value("${audit.generate.kafka.topic}")
    private String auditGenerateKafkaTopic;

    @Value("${persister.batch.parallel-topic-processing.thread-pool-size}")
    private Integer topicProcessorThreadPoolSize;

    private ExecutorService topicProcessorExecutor;

    private static final String CORRELATION_ID_MDC = "CORRELATION_ID";

    @PostConstruct
    public void init() {
        topicProcessorExecutor = Executors.newFixedThreadPool(topicProcessorThreadPoolSize);
        log.info("PersisterBatchListner initialized with thread pool size: {}", topicProcessorThreadPoolSize);
    }

    @PreDestroy
    public void shutdown() {
        if (topicProcessorExecutor != null) {
            topicProcessorExecutor.shutdown();
            try {
                if (!topicProcessorExecutor.awaitTermination(60, TimeUnit.SECONDS)) {
                    topicProcessorExecutor.shutdownNow();
                }
            } catch (InterruptedException e) {
                topicProcessorExecutor.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override
    public void onMessage(List<ConsumerRecord<String, Object>> dataList) {
        long startTime = System.currentTimeMillis();

        Map<String, List<String>> topicToDataList = new LinkedHashMap<>();
        dataList.forEach(data -> {
            try {
                String jsonValue = objectMapper.writeValueAsString(data.value());
                topicToDataList.computeIfAbsent(data.topic(), k -> new ArrayList<>()).add(jsonValue);
            } catch (JsonProcessingException e) {
            }
        });

        int[] results = processTopics(topicToDataList);

        long timeTaken = System.currentTimeMillis() - startTime;
                results[0], results[1], topicToDataList.size(), timeTaken);
    }

    private int[] processTopics(Map<String, List<String>> topicToDataList) {
        if (topicToDataList.size() == 1) {
            Map.Entry<String, List<String>> entry = topicToDataList.entrySet().iterator().next();
            return processSingleTopic(entry.getKey(), entry.getValue());
        }

        Map<String, String> mdcContext = MDC.getCopyOfContextMap();
        List<CompletableFuture<Void>> futures = new ArrayList<>();

        for (Map.Entry<String, List<String>> entry : topicToDataList.entrySet()) {
            String topic = entry.getKey();
            List<String> messages = entry.getValue();
                if (mdcContext != null) {
                    MDC.setContextMap(mdcContext);
                }
                try {
                } finally {
                    MDC.clear();
                }
        }

        try {
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
        } catch (CompletionException e) {
        }
    }

    /**
     */
    private int[] processSingleTopic(String topic, List<String> messages) {
        if (messages.isEmpty()) {
            return new int[]{0, 0};
        }

        try {
            persistService.persist(topic, messages);
                    }
                    }
                }

            }
        }

    }

        try {
        } catch (Exception e) {
        }
    }

        try {
        }
    }
}
