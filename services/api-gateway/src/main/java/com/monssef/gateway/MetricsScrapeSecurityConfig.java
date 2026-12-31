package com.monssef.gateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.userdetails.MapReactiveUserDetailsService;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.security.web.server.util.matcher.PathPatternParserServerWebExchangeMatcher;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

/**
 * /actuator/prometheus, read by the Prometheus container with the same account as in the services
 * (metrics.scraper in application.yml).
 * <p>
 * The only security chain of the gateway, limited to this one path: the requests to the services go through
 * without it, their Authorization header untouched, and each service checks the token itself.
 */
@Configuration(proxyBeanMethods = false)
public class MetricsScrapeSecurityConfig {

    private static final String ROLE = "METRICS";

    @Bean
    public SecurityWebFilterChain metricsScrapeChain(ServerHttpSecurity http) {
        // Handed to GatewayErrorAttributes: a 401 in the common JSON format
        ServerAuthenticationEntryPoint unauthorized =
                (exchange, error) -> Mono.error(new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        return http
                .securityMatcher(new PathPatternParserServerWebExchangeMatcher("/actuator/prometheus"))
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance()) // no session
                .authorizeExchange(exchanges -> exchanges.anyExchange().hasRole(ROLE))
                .httpBasic(basic -> basic.authenticationEntryPoint(unauthorized))
                .exceptionHandling(handling -> handling.authenticationEntryPoint(unauthorized))
                .build();
    }

    @Bean
    public MapReactiveUserDetailsService scraperAccount(@Value("${metrics.scraper.username}") String username,
                                                        @Value("${metrics.scraper.password}") String password) {
        return new MapReactiveUserDetailsService(User.withUsername(username)
                .password(PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(password))
                .roles(ROLE)
                .build());
    }
}
