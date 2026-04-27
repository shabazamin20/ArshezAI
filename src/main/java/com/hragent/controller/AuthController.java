package com.hragent.controller;

import com.hragent.dto.ApiResponse;
import com.hragent.dto.auth.AuthResponse;
import com.hragent.dto.auth.LoginRequest;
import com.hragent.dto.auth.RecruiterResponse;
import com.hragent.dto.auth.RegisterRequest;
import com.hragent.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    /** Register a new recruiter account. Returns JWT on success. */
    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(
            @Valid @RequestBody RegisterRequest req) {
        AuthResponse res = authService.register(req);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(res));
    }

    /** Log in with email + password. Returns JWT on success. */
    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest req) {
        return ResponseEntity.ok(ApiResponse.ok(authService.login(req)));
    }

    /**
     * Returns the authenticated recruiter's profile.
     * The JWT filter puts the recruiter ID into auth.getPrincipal() before this runs.
     */
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<RecruiterResponse>> me(Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        return ResponseEntity.ok(ApiResponse.ok(authService.me(recruiterId)));
    }
}
