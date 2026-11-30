package com.monssef.notificationservice.notification;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class EmailSender {

    private final JavaMailSender mailSender;
    private final boolean enabled;
    private final String from;
    private final Counter sent;

    public EmailSender(JavaMailSender mailSender, MeterRegistry registry,
                       @Value("${notifications.email-enabled}") boolean enabled,
                       @Value("${notifications.from}") String from) {
        this.mailSender = mailSender;
        this.enabled = enabled;
        this.from = from;
        this.sent = Counter.builder("emails.sent")
                .description("Emails accepted by the SMTP server")
                .register(registry);
    }

    // A MailException goes up: the event is tried again, then ends in the dead letter queue
    public void send(Email email) {
        if (!enabled) {
            log.info("Email not sent, notifications.email-enabled is false: {}", email.subject());
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email.to());
        message.setSubject(email.subject());
        message.setText(email.text());
        mailSender.send(message);
        sent.increment();
    }
}
