package com.monssef.paymentservice.messaging;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Keeps one trace from the request that wrote an event to the services that handle it: the trace is stored
 * with the event, and taken up again when it is published, later and on another thread.
 */
@Component
public class EventTracing {

    private static final String TRACE_PARENT = "traceparent"; // W3C header

    private final Tracer tracer;
    private final Propagator propagator;

    public EventTracing(ObjectProvider<Tracer> tracer, ObjectProvider<Propagator> propagator) {
        this.tracer = tracer.getIfAvailable(() -> Tracer.NOOP);
        this.propagator = propagator.getIfAvailable(() -> Propagator.NOOP);
    }

    // null outside of a trace
    public String current() {
        Span span = tracer.currentSpan();
        if (span == null) {
            return null;
        }
        Map<String, String> carrier = new HashMap<>();
        propagator.inject(span.context(), carrier, Map::put);
        return carrier.get(TRACE_PARENT);
    }

    public void runIn(String traceParent, String spanName, Runnable task) {
        if (traceParent == null) {
            task.run();
            return;
        }
        Span span = propagator.extract(Map.of(TRACE_PARENT, traceParent), Map::get).name(spanName).start();
        try (Tracer.SpanInScope ignored = tracer.withSpan(span)) {
            task.run();
        } catch (RuntimeException e) {
            span.error(e);
            throw e;
        } finally {
            span.end();
        }
    }
}
