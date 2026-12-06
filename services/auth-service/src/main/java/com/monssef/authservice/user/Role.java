package com.monssef.authservice.user;

// Written as text in users.role and in the "role" claim of the JWT: the other services read these names
public enum Role {
    USER,
    ADMIN,
    // Roles of the HR module (hr-service). No endpoint gives them yet: they are set in the database
    EMPLOYEE,
    MANAGER,
    HR_ADMIN
}
