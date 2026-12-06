package com.monssef.authservice.auth;

import com.monssef.authservice.support.TestKeys;
import com.monssef.authservice.user.Role;
import com.monssef.authservice.user.User;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

// Plain unit test: no Spring context, real JwtService with a test key
class JwtAuthenticationFilterTest {

    private final JwtService jwtService = new JwtService(TestKeys.PRIVATE_KEY, Duration.ofHours(1));
    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService);

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void shouldAuthenticate_whenTokenIsValid() throws Exception {
        String token = jwtService.generateToken(user("admin@example.com", Role.ADMIN));
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(requestWithHeader("Bearer " + token), new MockHttpServletResponse(), chain);

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isNotNull();
        assertThat(authentication.getPrincipal()).isEqualTo("admin@example.com");
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_ADMIN");
        assertThat(chain.getRequest()).isNotNull(); // the chain went on
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"EMPLOYEE", "MANAGER", "HR_ADMIN"})
    void shouldGrantTheHrRole_whenTheTokenCarriesIt(Role role) throws Exception {
        String token = jwtService.generateToken(user("staff@example.com", role));

        filter.doFilter(requestWithHeader("Bearer " + token), new MockHttpServletResponse(), new MockFilterChain());

        assertThat(SecurityContextHolder.getContext().getAuthentication().getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_" + role.name());
    }

    @Test
    void shouldStayAnonymous_whenNoAuthorizationHeader() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void shouldStayAnonymous_whenHeaderIsNotBearer() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(requestWithHeader("Basic am9objpzZWNyZXQ="), new MockHttpServletResponse(), chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void shouldStayAnonymous_whenTokenIsInvalid() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(requestWithHeader("Bearer not-a-jwt"), new MockHttpServletResponse(), chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).isNotNull(); // no exception, the request goes on
    }

    @Test
    void shouldStayAnonymous_whenTokenIsExpired() throws Exception {
        JwtService expiredService = new JwtService(TestKeys.PRIVATE_KEY, Duration.ofSeconds(-1));
        String token = expiredService.generateToken(user("john@example.com", Role.USER));
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(requestWithHeader("Bearer " + token), new MockHttpServletResponse(), chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(chain.getRequest()).isNotNull();
    }

    private MockHttpServletRequest requestWithHeader(String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.AUTHORIZATION, value);
        return request;
    }

    private User user(String email, Role role) {
        User user = new User();
        user.setEmail(email);
        user.setRole(role);
        return user;
    }
}
