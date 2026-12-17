package org.egov.wf.producer;

import static org.mockito.Mockito.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.egov.common.exception.InvalidTenantIdFormatException;
import org.egov.common.utils.MultiStateInstanceUtil;
import org.egov.tracer.kafka.CustomKafkaTemplate;
import org.egov.wf.config.WorkflowConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

@ContextConfiguration(classes = {Producer.class})
@ExtendWith(SpringExtension.class)
class ProducerTest {
    @MockBean(name = "customKafkaTemplate")
    private CustomKafkaTemplate<String, Object> customKafkaTemplate;

    @Autowired
    private Producer producer;

    @MockBean
    private WorkflowConfig workflowConfig;

    @MockBean
    private MultiStateInstanceUtil multiStateInstanceUtil;

    @Test
    void testPush() {
        when(workflowConfig.getIsEnvironmentCentralInstance()).thenReturn(true);
        ProducerRecord<String, Object> producerRecord = new ProducerRecord<>("Topic", "Value");

        when(customKafkaTemplate.send((String) any(), (Object) any())).thenReturn(
                new SendResult<>(producerRecord, new RecordMetadata(new TopicPartition("Topic", 1), 1L, 1, 10L, 3, 3)));
        producer.push("42", "Topic", "Value");
        verify(workflowConfig).getIsEnvironmentCentralInstance();
        verify(multiStateInstanceUtil).getStateSpecificTopicName("42", "Topic");
        verify(customKafkaTemplate).send((String) any(), (Object) any());
    }

    @Test
    void testPush2() {
        when(workflowConfig.getIsEnvironmentCentralInstance()).thenReturn(false);
        ProducerRecord<String, Object> producerRecord = new ProducerRecord<>("Topic", "Value");

        when(customKafkaTemplate.send((String) any(), (Object) any())).thenReturn(
                new SendResult<>(producerRecord, new RecordMetadata(new TopicPartition("Topic", 1), 1L, 1, 10L, 3, 3)));
        producer.push("42", "Topic", "Value");
        verify(workflowConfig).getIsEnvironmentCentralInstance();
        verify(multiStateInstanceUtil, never()).getStateSpecificTopicName((String) any(), (String) any());
        verify(customKafkaTemplate).send((String) any(), (Object) any());
    }

    @Test
    void testPush3() {
        when(workflowConfig.getIsEnvironmentCentralInstance()).thenReturn(true);
        ProducerRecord<String, Object> producerRecord = new ProducerRecord<>("Topic", "Value");

        when(customKafkaTemplate.send((String) any(), (Object) any())).thenReturn(
                new SendResult<>(producerRecord, new RecordMetadata(new TopicPartition("Topic", 1), 1L, 1, 10L, 3, 3)));
        producer.push("org.egov.wf.producer.Producer", "Topic", "Value");
        verify(workflowConfig).getIsEnvironmentCentralInstance();
        verify(multiStateInstanceUtil).getStateSpecificTopicName("org.egov.wf.producer.Producer", "Topic");
        verify(customKafkaTemplate).send((String) any(), (Object) any());
    }

    @Test
    void testPushCentralOnSendsToStateSpecificTopic() {
        when(workflowConfig.getIsEnvironmentCentralInstance()).thenReturn(true);
        when(multiStateInstanceUtil.getStateSpecificTopicName("mz.cityx", "save-wf-transitions"))
                .thenReturn("mz-save-wf-transitions");

        producer.push("mz.cityx", "save-wf-transitions", "Value");

        verify(customKafkaTemplate).send("mz-save-wf-transitions", "Value");
    }

    @Test
    void testPushCentralOffSendsToPlainTopicWithoutCallingLibrary() {
        when(workflowConfig.getIsEnvironmentCentralInstance()).thenReturn(false);
        // an id the library rejects must not break a save when central instance is off
        when(multiStateInstanceUtil.getStateSpecificTopicName((String) any(), (String) any()))
                .thenThrow(new InvalidTenantIdFormatException("bad"));

        producer.push("pb.new city", "save-wf-transitions", "Value");

        verify(multiStateInstanceUtil, never()).getStateSpecificTopicName((String) any(), (String) any());
        verify(customKafkaTemplate).send("save-wf-transitions", "Value");
    }
}

