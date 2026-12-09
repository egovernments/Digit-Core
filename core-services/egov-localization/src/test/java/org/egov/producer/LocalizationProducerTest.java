package org.egov.producer;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.egov.web.contract.UpsertMessagesEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.requestreply.ReplyingKafkaTemplate;
import org.springframework.kafka.requestreply.RequestReplyFuture;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LocalizationProducerTest {

    private static final long REPLY_TIMEOUT_MS = 60_000L;

    private ReplyingKafkaTemplate<String, Object, String> template;
    private LocalizationProducer producer;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        template = mock(ReplyingKafkaTemplate.class);
        producer = new LocalizationProducer(template);
        ReflectionTestUtils.setField(producer, "upsertTopic", "save-localization-messages");
        ReflectionTestUtils.setField(producer, "replyTopic", "localization-upsert-reply");
        ReflectionTestUtils.setField(producer, "replyTimeoutMs", REPLY_TIMEOUT_MS);
        ReflectionTestUtils.setField(producer, "degradedCooldownMs", 30_000L);
    }

    private static UpsertMessagesEvent event() {
        return UpsertMessagesEvent.builder().tenantId("pb").messages(Collections.singletonList(
                UpsertMessagesEvent.MessagePayload.builder().code("A").message("t").module("m").locale("hi_IN").build()))
                .build();
    }

    private void replyWith(String quotedValue) {
        RequestReplyFuture<String, Object, String> future = new RequestReplyFuture<>();
        future.complete(new ConsumerRecord<>("localization-upsert-reply", 0, 0L, "k", quotedValue));
        when(template.sendAndReceive(any(ProducerRecord.class))).thenReturn(future);
    }

    @SuppressWarnings("unchecked")
    @Test
    void the_queued_record_carries_a_deadline_equal_to_the_reply_timeout_after_enqueue() {
        replyWith("\"OK\"");
        UpsertMessagesEvent event = event();
        assertNull(event.getDeadlineMs());

        long before = System.currentTimeMillis();
        producer.pushUpsertAndAwaitCommit(event);
        long after = System.currentTimeMillis();

        ArgumentCaptor<ProducerRecord<String, Object>> sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(template).sendAndReceive(sent.capture());
        Long deadline = ((UpsertMessagesEvent) sent.getValue().value()).getDeadlineMs();
        assertNotNull(deadline);
        assertTrue(deadline >= before + REPLY_TIMEOUT_MS && deadline <= after + REPLY_TIMEOUT_MS);
    }

    @Test
    void an_ok_reply_returns_normally_and_keeps_the_queue_healthy() {
        replyWith("\"OK\"");

        producer.pushUpsertAndAwaitCommit(event());

        assertFalse(producer.isDegraded());
    }

    @Test
    void an_error_reply_fails_this_request_but_does_not_turn_the_queue_off() {
        replyWith("\"ERROR: IllegalStateException: database said no\"");

        IllegalStateException e = assertThrows(IllegalStateException.class, () -> producer.pushUpsertAndAwaitCommit(event()));

        assertTrue(e.getMessage().contains("database said no"));
        assertFalse(producer.isDegraded());
        // next request still goes to Kafka
        replyWith("\"OK\"");
        producer.pushUpsertAndAwaitCommit(event());
        verify(template, times(2)).sendAndReceive(any(ProducerRecord.class));
    }

    @Test
    void no_reply_in_time_turns_the_queue_off_and_later_requests_skip_kafka() {
        ReflectionTestUtils.setField(producer, "replyTimeoutMs", 50L);
        when(template.sendAndReceive(any(ProducerRecord.class))).thenReturn(new RequestReplyFuture<>());

        assertThrows(IllegalStateException.class, () -> producer.pushUpsertAndAwaitCommit(event()));
        assertTrue(producer.isDegraded());

        assertThrows(IllegalStateException.class, () -> producer.pushUpsertAndAwaitCommit(event()));
        verify(template, times(1)).sendAndReceive(any(ProducerRecord.class));
        verify(template, never()).send(any(ProducerRecord.class));
    }
}
