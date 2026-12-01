package com.monssef.productservice.stock;

import com.monssef.productservice.messaging.MessagingConfig;
import com.monssef.productservice.messaging.ProcessedEvents;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

// A cancelled order gives its units back, once, however many times the event is delivered
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderCancelledListener {

    private final ProcessedEvents processedEvents;
    private final StockService stockService;
    private final ObjectMapper objectMapper;

    @RabbitListener(queues = MessagingConfig.ORDER_CANCELLED_QUEUE)
    @Transactional
    public void onOrderCancelled(Message message) {
        if (!processedEvents.isFirstDelivery(UUID.fromString(message.getMessageProperties().getMessageId()))) {
            return;
        }
        OrderCancelled event = objectMapper.readValue(message.getBody(), OrderCancelled.class);
        if (event.reservationId() != null) {
            stockService.release(event.reservationId());
        } else {
            stockService.giveBack(event.items());
        }
        log.info("Order {} cancelled: its stock is given back", event.orderId());
    }
}
