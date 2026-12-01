package com.flashseat.payment.event;

import com.flashseat.payment.service.RefundService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "payment.refund-consumer.enabled", havingValue = "true")
public class RefundEventListener {
    private final ObjectMapper mapper;
    private final RefundService refunds;

    @KafkaListener(topics = "booking-events")
    public void consume(String payload, @Header(KafkaHeaders.RECEIVED_KEY) String key) {
        var event = parse(payload);
        if (event == null || event.bookingId() == null || !event.bookingId().toString().equals(key))
            throw new IllegalArgumentException("Refund event key mismatch");
        refunds.refund(event);
    }

    private RefundRequestedEvent parse(String payload) {
        try {
            return mapper.readValue(payload, RefundRequestedEvent.class);
        } catch (tools.jackson.core.JacksonException ex) {
            throw new IllegalArgumentException("Invalid event JSON", ex);
        }
    }
}
