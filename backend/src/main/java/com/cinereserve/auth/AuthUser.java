package com.cinereserve.auth;

/** The "who is calling" object stored in Spring Security's context after the JWT is verified. */
public record AuthUser(Long id, String email, String role) {
}
