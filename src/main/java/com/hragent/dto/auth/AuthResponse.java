package com.hragent.dto.auth;

// Returned on successful login or register.
// The frontend stores `token` in localStorage and attaches it as Bearer on every request.
public record AuthResponse(
        String token,
        Long recruiterId,
        String email,
        String name
) {}
