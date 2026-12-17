package org.egov.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.egov.common.contract.request.RequestInfo;
import org.egov.common.contract.request.User;
import org.egov.domain.model.AuthenticatedUser;
import org.egov.domain.model.Message;
import org.egov.domain.model.Tenant;
import org.egov.domain.service.MessageService;
import org.egov.web.contract.UpsertMessagesEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LocalizationUpsertListenerTest {

    private static final String REPLY_TOPIC = "localization-upsert-reply";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private MessageService messageService;
    private KafkaTemplate<String, Object> kafkaTemplate;
    private LocalizationUpsertListener listener;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        messageService = mock(MessageService.class);
        kafkaTemplate = mock(KafkaTemplate.class);
        ObjectProvider<KafkaTemplate<String, Object>> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(kafkaTemplate);
        listener = new LocalizationUpsertListener(messageService, objectMapper, provider);
    }

    private ConsumerRecord<String, Object> record(String correlation, String code, Long deadlineMs, boolean withUser,
            boolean withReplyTopic) {
        UpsertMessagesEvent event = UpsertMessagesEvent.builder()
                .requestInfo(RequestInfo.builder().userInfo(withUser ? User.builder().id(7L).build() : null).build())
                .tenantId("pb")
                .messages(Collections.singletonList(UpsertMessagesEvent.MessagePayload.builder().code(code)
                        .message("text").module("m").locale("hi_IN").build()))
                .deadlineMs(deadlineMs).build();
        // the real consumer hands over the JSON as a Map, so go through the same shape
        ConsumerRecord<String, Object> r = new ConsumerRecord<>("save-localization-messages", 0, 0L, "pb:hi_IN:m",
                objectMapper.convertValue(event, Map.class));
        if (withReplyTopic) {
            r.headers().add(KafkaHeaders.REPLY_TOPIC, REPLY_TOPIC.getBytes(StandardCharsets.UTF_8));
            r.headers().add(KafkaHeaders.CORRELATION_ID, correlation.getBytes(StandardCharsets.UTF_8));
        }
        return r;
    }

    private ConsumerRecord<String, Object> record(String correlation, String code) {
        return record(correlation, code, System.currentTimeMillis() + 60_000, true, true);
    }

    @SuppressWarnings("unchecked")
    private List<ProducerRecord<String, Object>> replies(int expected) {
        ArgumentCaptor<ProducerRecord<String, Object>> captor = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafkaTemplate, times(expected)).send(captor.capture());
        return captor.getAllValues();
    }

    private static String correlation(ProducerRecord<String, Object> reply) {
        return new String(reply.headers().lastHeader(KafkaHeaders.CORRELATION_ID).value(), StandardCharsets.UTF_8);
    }

    private static boolean hasCode(List<Message> messages, String code) {
        return messages.stream().anyMatch(m -> code.equals(m.getCode()));
    }

    @Test
    void a_good_record_is_applied_and_its_caller_gets_ok() {
        listener.onMessage(Collections.singletonList(record("c1", "good")));

        verify(messageService).upsert(eq(new Tenant("pb")), anyList(), eq(new AuthenticatedUser(7L)));
        List<ProducerRecord<String, Object>> replies = replies(1);
        assertEquals("OK", replies.get(0).value());
        assertEquals(REPLY_TOPIC, replies.get(0).topic());
        assertEquals("c1", correlation(replies.get(0)));
    }

    @Test
    void one_bad_record_does_not_fail_or_delay_the_others_and_its_caller_gets_an_error_reply() {
        doThrow(new IllegalStateException("database said no")).when(messageService)
                .upsert(any(), argThat(list -> hasCode(list, "bad")), any());

        assertDoesNotThrow(() -> listener.onMessage(Arrays.asList(record("c1", "good1"), record("c2", "bad"),
                record("c3", "good2"))));

        // all three were tried, in order, in the same poll
        verify(messageService, times(3)).upsert(any(), anyList(), any());
        List<ProducerRecord<String, Object>> replies = replies(3);
        assertEquals("OK", replies.get(0).value());
        assertEquals("c1", correlation(replies.get(0)));
        assertTrue(replies.get(1).value().toString().startsWith("ERROR: IllegalStateException: database said no"));
        assertEquals("c2", correlation(replies.get(1)));
        assertEquals("OK", replies.get(2).value());
        assertEquals("c3", correlation(replies.get(2)));
    }

    @Test
    void an_unreadable_record_gets_an_error_reply_and_the_rest_of_the_poll_is_still_applied() {
        ConsumerRecord<String, Object> unreadable = new ConsumerRecord<>("save-localization-messages", 0, 0L, "k", null);
        unreadable.headers().add(KafkaHeaders.REPLY_TOPIC, REPLY_TOPIC.getBytes(StandardCharsets.UTF_8));
        unreadable.headers().add(KafkaHeaders.CORRELATION_ID, "c1".getBytes(StandardCharsets.UTF_8));

        assertDoesNotThrow(() -> listener.onMessage(Arrays.asList(unreadable, record("c2", "good"))));

        verify(messageService, times(1)).upsert(any(), anyList(), any());
        List<ProducerRecord<String, Object>> replies = replies(2);
        assertTrue(replies.get(0).value().toString().startsWith("ERROR:"));
        assertEquals("OK", replies.get(1).value());
    }

    @Test
    void a_record_without_a_user_gets_an_error_reply_and_is_not_applied() {
        assertDoesNotThrow(() -> listener.onMessage(Collections.singletonList(
                record("c1", "good", System.currentTimeMillis() + 60_000, false, true))));

        verify(messageService, never()).upsert(any(), anyList(), any());
        assertTrue(replies(1).get(0).value().toString().startsWith("ERROR:"));
    }

    @Test
    void a_record_past_its_deadline_is_skipped_without_reply_and_the_next_record_is_still_applied() {
        ConsumerRecord<String, Object> expired = record("c1", "late", System.currentTimeMillis() - 1, true, true);

        listener.onMessage(Arrays.asList(expired, record("c2", "fresh")));

        verify(messageService, times(1)).upsert(any(), argThat(list -> hasCode(list, "fresh")), any());
        verify(messageService, never()).upsert(any(), argThat(list -> hasCode(list, "late")), any());
        List<ProducerRecord<String, Object>> replies = replies(1);
        assertEquals("c2", correlation(replies.get(0)));
    }

    @Test
    void a_record_before_its_deadline_is_applied() {
        listener.onMessage(Collections.singletonList(
                record("c1", "good", System.currentTimeMillis() + 5_000, true, true)));

        verify(messageService, times(1)).upsert(any(), anyList(), any());
    }

    @Test
    void a_record_from_an_older_build_without_a_deadline_is_applied() {
        listener.onMessage(Collections.singletonList(record("c1", "good", null, true, true)));

        verify(messageService, times(1)).upsert(any(), anyList(), any());
        assertEquals("OK", replies(1).get(0).value());
    }

    @Test
    void a_record_without_a_reply_topic_is_applied_and_nothing_is_sent() {
        listener.onMessage(Collections.singletonList(record("c1", "good", null, true, false)));

        verify(messageService, times(1)).upsert(any(), anyList(), any());
        verify(kafkaTemplate, never()).send(any(ProducerRecord.class));
    }

    @Test
    void a_failing_reply_send_does_not_stop_the_poll_or_mark_the_applied_record_as_failed() {
        when(kafkaTemplate.send(any(ProducerRecord.class))).thenThrow(new IllegalStateException("broker gone"));

        assertDoesNotThrow(() -> listener.onMessage(Arrays.asList(record("c1", "good1"), record("c2", "good2"))));

        verify(messageService, times(2)).upsert(any(), anyList(), any());
        // one send attempt per record: the OK reply that failed was not followed by an ERROR reply
        verify(kafkaTemplate, times(2)).send(any(ProducerRecord.class));
    }
}
