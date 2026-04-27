package com.hragent.dto.auth;

// Returned by GET /api/auth/me — same shape as AuthResponse but without the token.
public record RecruiterResponse(
        Long id,
        String email,
        String name
) {}
