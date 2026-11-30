package com.monssef.paymentservice.payment;

import com.monssef.paymentservice.messaging.MessagingConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

// The compensation of the payment saga. Delivered twice, the event changes nothing more: a refund is made once
@Component
@RequiredArgsConstructor
public class PaymentRejectedListener {

    private final PaymentService paymentService;
    private final ObjectMapper objectMapper;

    @RabbitListener(queues = MessagingConfig.PAYMENT_REJECTED_QUEUE)
    public void onPaymentRejected(Message message) {
        PaymentRejected event = objectMapper.readValue(message.getBody(), PaymentRejected.class);
        paymentService.refund(event.paymentId(), event.reason());
    }
}
