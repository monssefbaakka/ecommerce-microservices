package com.monssef.hrservice.auth;

import org.springframework.security.core.Authentication;

/**
 * The caller, as the JWT describes them: the email of their account and whether they are HR_ADMIN.
 * The services use it to narrow what a MANAGER or an EMPLOYEE may read.
 */
public record CurrentUser(String email, boolean hrAdmin) {

    public static CurrentUser from(Authentication authentication) {
        boolean hrAdmin = authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_HR_ADMIN".equals(authority.getAuthority()));
        return new CurrentUser(authentication.getName(), hrAdmin);
    }
}
