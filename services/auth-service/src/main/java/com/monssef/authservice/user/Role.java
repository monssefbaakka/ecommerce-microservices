package com.monssef.authservice.user;

// Written as text in users.role and in the "role" claim of the JWT: the other services read these names
public enum Role {
    USER,
    ADMIN,
    // Staff account, for the HR module to come. No endpoint gives it yet: it is set in the database
    EMPLOYEE
}
