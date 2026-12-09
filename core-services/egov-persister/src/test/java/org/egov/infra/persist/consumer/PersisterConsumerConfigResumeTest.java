package org.egov.infra.persist.consumer;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.kafka.listener.KafkaMessageListenerContainer;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * DB-health resume must also clear a pause that was requested but not yet applied (consumer thread was busy),
 * otherwise Kafka applies it on the next rebalance and the persister stays paused.
 */
class PersisterConsumerConfigResumeTest {

    @SuppressWarnings("unchecked")
    private PersisterConsumerConfig configWith(KafkaMessageListenerContainer<String, String> container) {
        PersisterConsumerConfig config = new PersisterConsumerConfig();
        ReflectionTestUtils.setField(config, "listenerContainer", container);
        return config;
    }

    @Test
    void resumeClearsAPausePendingOnTheConsumer() {
        KafkaMessageListenerContainer<String, String> container = mock(KafkaMessageListenerContainer.class);
        when(container.isPauseRequested()).thenReturn(true);
        when(container.isContainerPaused()).thenReturn(false);

        assertTrue(configWith(container).resumeContainer());
        verify(container).resume();
    }

    @Test
    void resumeClearsAnAppliedPause() {
        KafkaMessageListenerContainer<String, String> container = mock(KafkaMessageListenerContainer.class);
        when(container.isPauseRequested()).thenReturn(true);
        when(container.isContainerPaused()).thenReturn(true);

        assertTrue(configWith(container).resumeContainer());
        verify(container).resume();
    }

    @Test
    void resumeDoesNothingWhenNoPauseWasRequested() {
        KafkaMessageListenerContainer<String, String> container = mock(KafkaMessageListenerContainer.class);
        when(container.isPauseRequested()).thenReturn(false);

        assertFalse(configWith(container).resumeContainer());
        verify(container, never()).resume();
    }

    @Test
    void resumeWithoutAContainerIsANoOp() {
        assertFalse(configWith(null).resumeContainer());
    }
}
