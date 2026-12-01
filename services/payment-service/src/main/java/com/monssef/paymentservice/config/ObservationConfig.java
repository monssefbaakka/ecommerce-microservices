package com.monssef.paymentservice.config;

import com.monssef.paymentservice.messaging.OutboxPublisher;
import io.micrometer.observation.ObservationPredicate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.observation.ClientRequestObservationContext;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.scheduling.support.ScheduledTaskObservationContext;

/**
 * Requests that are not worth a trace: the health checks (Docker every 10 s, Eureka), the Prometheus
 * scrapes, and the calls of the Eureka client itself (heartbeat, registry fetch). Each one would be a
 * trace of its own in Zipkin, burying the requests of the users. They are left out of the
 * http.server.requests and http.client.requests metrics too, which then only count real traffic.
 */
@Configuration(proxyBeanMethods = false)
public class ObservationConfig {

    @Bean
    public ObservationPredicate noObservationForInfrastructureCalls() {
        return (name, context) -> {
            if (context instanceof ServerRequestObservationContext server) {
                return !server.getCarrier().getRequestURI().startsWith("/actuator");
            }
            if (context instanceof ClientRequestObservationContext client && client.getCarrier() != null) {
                return !client.getCarrier().getURI().getPath().startsWith("/eureka");
            }
            // The outbox, read twice a second: each event it publishes goes on in the trace that wrote it
            if (context instanceof ScheduledTaskObservationContext task) {
                return task.getTargetClass() != OutboxPublisher.class;
            }
            return true;
        };
    }
}
