package com.flashseat.booking.event;

import com.flashseat.booking.service.PaymentEventService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "booking.payment-consumer.enabled", havingValue = "true")
public class PaymentEventListener {
    private final ObjectMapper objectMapper;
    private final PaymentEventService paymentEventService;

    @KafkaListener(topics = "payment-events")
    public void consume(String payload, @Header(KafkaHeaders.RECEIVED_KEY) String key) {
        PaymentSucceededEvent event = objectMapper.readValue(payload, PaymentSucceededEvent.class);
        if (event.bookingId() == null || !event.bookingId().toString().equals(key)) {
            throw new IllegalArgumentException("Payment event key does not match booking ID");
        }
        paymentEventService.process(event);
    }
}
