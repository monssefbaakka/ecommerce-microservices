package com.monssef.hrsyncservice.hr;

import com.monssef.hrsyncservice.auth.ServiceTokenInterceptor;
import com.monssef.hrsyncservice.auth.ServiceTokenProvider;
import com.monssef.hrsyncservice.client.RemoteErrorDecoder;
import feign.RequestInterceptor;
import feign.codec.ErrorDecoder;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.ObjectMapper;

/**
 * Beans of the hr-service Feign client only. Not a @Configuration on purpose: picked up by the component scan,
 * its beans would apply to every Feign client of the service.
 */
public class HrServiceFeignConfig {

    @Bean
    RequestInterceptor serviceTokenInterceptor(ServiceTokenProvider tokens) {
        return new ServiceTokenInterceptor(tokens);
    }

    @Bean
    ErrorDecoder hrServiceErrorDecoder(ObjectMapper objectMapper) {
        return new RemoteErrorDecoder(HrClient.SERVICE, objectMapper);
    }
}
