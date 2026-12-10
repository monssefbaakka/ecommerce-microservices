package com.monssef.hrservice.config;

import com.monssef.hrservice.auth.JwtAuthenticationFilter;
import com.monssef.hrservice.auth.JwtService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import tools.jackson.databind.ObjectMapper;

@Configuration
public class SecurityConfig {

    // The roles auth-service gives to the staff, the HR module's users
    private static final String[] HR_ROLES = {"EMPLOYEE", "MANAGER", "HR_ADMIN"};

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService,
                                                   ObjectMapper objectMapper) throws Exception {
        JsonSecurityErrorHandler errorHandler = new JsonSecurityErrorHandler(objectMapper);
        http
            .csrf(AbstractHttpConfigurer::disable) // no cookie session, so no CSRF risk
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            // Rules are checked in order: the first match wins
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                .requestMatchers("/error").permitAll() // otherwise Spring Boot error pages turn into 401
                // Health checks come from Docker, Eureka or the gateway, without a token
                .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                .requestMatchers("/actuator/**").hasRole("ADMIN")
                // Calls from the other services, with a token they sign themselves (role SERVICE).
                // auth-service never gives this role to an account, and the gateway only routes /api/**
                .requestMatchers("/internal/**").hasRole("SERVICE")
                // HR data: never for a shop account (USER) nor the platform ADMIN, only for the HR roles.
                // Any employee reads their own record, the organization and the kinds of leave
                .requestMatchers(HttpMethod.GET, "/api/hr/employees/me", "/api/hr/employees/me/**",
                        "/api/hr/departments/**", "/api/hr/positions/**", "/api/hr/leave-types/**")
                        .hasAnyRole(HR_ROLES)
                // A MANAGER reads the employees they manage (EmployeeService narrows the list), HR_ADMIN all of them
                .requestMatchers(HttpMethod.GET, "/api/hr/employees", "/api/hr/employees/*")
                        .hasAnyRole("MANAGER", "HR_ADMIN")
                // The same for the leave requests to review, and the leave balances, attendance, availability and
                // onboarding tasks of an employee
                .requestMatchers(HttpMethod.GET, "/api/hr/leave-requests", "/api/hr/employees/*/leave-balances",
                        "/api/hr/employees/*/attendance", "/api/hr/employees/*/attendance/summary",
                        "/api/hr/employees/*/availability", "/api/hr/employees/*/tasks")
                        .hasAnyRole("MANAGER", "HR_ADMIN")
                // A MANAGER ticks the onboarding tasks of their direct reports: OnboardingTaskService checks it
                .requestMatchers(HttpMethod.PATCH, "/api/hr/employees/*/tasks/*").hasAnyRole("MANAGER", "HR_ADMIN")
                // Any employee asks for a leave, reads, cancels it; LeaveRequestService checks the request is theirs,
                // or that they are the direct manager of its employee
                .requestMatchers("/api/hr/leave-requests", "/api/hr/leave-requests/**").hasAnyRole(HR_ROLES)
                // A payslip is read by HR_ADMIN and the employee it is for: PayrollService checks it is theirs
                .requestMatchers(HttpMethod.GET, "/api/hr/payroll/*/*/*", "/api/hr/payroll/*/*/*/pdf")
                        .hasAnyRole(HR_ROLES)
                // Any employee checks in and out, for themselves
                .requestMatchers(HttpMethod.POST, "/api/hr/attendance/check-in", "/api/hr/attendance/check-out")
                        .hasAnyRole(HR_ROLES)
                // Every other HR endpoint (writes, contracts and salaries): HR_ADMIN only
                .requestMatchers("/api/hr/**").hasRole("HR_ADMIN")
                // Anything not listed above needs a token: nothing is open by mistake
                .anyRequest().authenticated())
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint(errorHandler) // 401
                .accessDeniedHandler(errorHandler))     // 403
            .addFilterBefore(new JwtAuthenticationFilter(jwtService), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
