package com.monssef.hrsyncservice.client;

import feign.Response;
import feign.codec.ErrorDecoder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;

/**
 * Turns an error answer of hr-service into an exception.
 * A 400, 404 or 409 is about the employee sent (an email already used, a manager not known yet): passed on with its
 * message, the import counts that employee as failed and goes on. It is an answer: the circuit breaker counts it as
 * a success. Anything else (401 / 403 between services, 5xx, no instance in Eureka) is a 503.
 */
@Slf4j
public class RemoteErrorDecoder implements ErrorDecoder {

    private final String service;
    private final ObjectMapper objectMapper;

    // service: the name shown in the 503 message and in the logs, e.g. "HR service"
    public RemoteErrorDecoder(String service, ObjectMapper objectMapper) {
        this.service = service;
        this.objectMapper = objectMapper;
    }

    @Override
    public Exception decode(String methodKey, Response response) {
        int status = response.status();
        if (status == HttpStatus.BAD_REQUEST.value() || status == HttpStatus.NOT_FOUND.value()
                || status == HttpStatus.CONFLICT.value()) {
            return new ResponseStatusException(HttpStatus.valueOf(status), messageOf(response));
        }
        log.warn("{} answered {} to {}", service, status, methodKey);
        return new ServiceUnavailableException(service);
    }

    // The ErrorResponse of the other service: { "status", "error", "message", ... }
    private String messageOf(Response response) {
        if (response.body() == null) {
            return null;
        }
        try (InputStream body = response.body().asInputStream()) {
            return objectMapper.readTree(body).path("message").asString(null);
        } catch (IOException | JacksonException e) {
            // Not JSON (an HTML error page of a proxy...): Jackson 3 throws its own unchecked exception
            return null;
        }
    }
}
