package com.monssef.orderservice.order;

import com.monssef.orderservice.messaging.MessagingConfig;
import com.monssef.orderservice.messaging.ProcessedEvents;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

@Component
@RequiredArgsConstructor
public class PaymentSucceededListener {

    private final ProcessedEvents processedEvents;
    private final OrderService orderService;
    private final ObjectMapper objectMapper;

    @RabbitListener(queues = MessagingConfig.PAYMENT_SUCCEEDED_QUEUE)
    @Transactional
    public void onPaymentSucceeded(Message message) {
        if (processedEvents.isFirstDelivery(UUID.fromString(message.getMessageProperties().getMessageId()))) {
            orderService.applyPayment(objectMapper.readValue(message.getBody(), PaymentSucceeded.class));
        }
    }
}
