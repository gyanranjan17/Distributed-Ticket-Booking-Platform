package com.flashseat.payment.config;

import org.junit.jupiter.api.Test;
import org.springframework.util.backoff.BackOffExecution;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KafkaRecoveryConfigTest {
    @Test
    void shouldRetryThreeTimesWithExponentialDelay() {
        var execution = KafkaRecoveryConfig.retryBackOff().start();
        assertEquals(1000L, execution.nextBackOff());
        assertEquals(2000L, execution.nextBackOff());
        assertEquals(4000L, execution.nextBackOff());
        assertEquals(BackOffExecution.STOP, execution.nextBackOff());
    }

    @Test
    void shouldProvisionMatchingDeadLetterPartitions() {
        var topic = new KafkaRecoveryConfig().consumerDeadLetterTopic();
        assertEquals("booking-events.DLT", topic.name());
        assertEquals(3, topic.numPartitions());
    }
}
