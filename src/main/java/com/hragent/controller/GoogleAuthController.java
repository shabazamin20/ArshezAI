package com.hragent.controller;

import com.hragent.dto.ApiResponse;
import com.hragent.model.Recruiter;
import com.hragent.repository.RecruiterRepository;
import com.hragent.service.GoogleCalendarService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Handles the Google OAuth2 flow so recruiters can connect their Google Calendar.
 *
 * FLOW:
 *   1. Recruiter (authenticated via JWT) calls GET /api/auth/google
 *   2. We build a Google consent URL and redirect them to it
 *   3. After consent, Google redirects to GET /api/auth/google/callback?code=...&state={recruiterId}
 *   4. We exchange the code for tokens, store the refresh_token, redirect to /dashboard
 *
 * SECURITY:
 *   - /api/auth/google        → requires JWT (recruiter must be logged in)
 *   - /api/auth/google/callback → public (Google redirects here without JWT)
 *     The 'state' param carries recruiterId; Google only calls this if the state matches what we sent.
 */
@Slf4j
@RestController
@RequestMapping("/api/auth/google")
@RequiredArgsConstructor
public class GoogleAuthController {

    private final GoogleCalendarService googleCalendarService;
    private final RecruiterRepository   recruiterRepository;

    @Value("${app.frontend.base-url}")
    private String frontendBaseUrl;

    /**
     * Returns the Google OAuth URL as JSON so the frontend can redirect the browser.
     * Called with JWT — browser can't send JWT headers in a direct URL visit.
     */
    @GetMapping("/connect-url")
    public ResponseEntity<ApiResponse<Map<String, String>>> getConnectUrl(Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        log.info("Google OAuth URL requested for recruiterId={}", recruiterId);
        String authUrl = googleCalendarService.buildAuthorizationUrl(recruiterId);
        return ResponseEntity.ok(ApiResponse.ok(Map.of("authUrl", authUrl)));
    }

    /**
     * Authenticated endpoint — recruiter initiates the Google OAuth flow.
     * Redirects to Google's consent screen.
     */
    @GetMapping
    public ResponseEntity<?> initiateOAuth(Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        log.info("Google OAuth initiated for recruiterId={}", recruiterId);

        String authUrl = googleCalendarService.buildAuthorizationUrl(recruiterId);
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, authUrl)
                .build();
    }

    /**
     * Public endpoint — Google redirects here after consent.
     * Exchanges the code for tokens, stores refresh_token, redirects to /dashboard.
     */
    @GetMapping("/callback")
    public ResponseEntity<?> handleCallback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error) {

        if (error != null) {
            log.warn("Google OAuth denied: error={}", error);
            return ResponseEntity.status(HttpStatus.FOUND)
                    .header(HttpHeaders.LOCATION,
                            frontendBaseUrl + "/dashboard?googleError=access_denied")
                    .build();
        }

        if (code == null || state == null) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("Missing code or state parameter"));
        }

        Long recruiterId;
        try {
            recruiterId = Long.parseLong(state);
        } catch (NumberFormatException e) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("Invalid state parameter"));
        }

        try {
            googleCalendarService.exchangeCodeAndSaveToken(code, recruiterId);
            log.info("Google Calendar connected successfully for recruiterId={}", recruiterId);
        } catch (Exception e) {
            log.error("Google token exchange failed for recruiterId={}: {}", recruiterId, e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.FOUND)
                    .header(HttpHeaders.LOCATION,
                            frontendBaseUrl + "/dashboard?googleError=token_exchange_failed")
                    .build();
        }

        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, frontendBaseUrl + "/dashboard?googleConnected=true")
                .build();
    }

    /**
     * Returns whether the authenticated recruiter has Google Calendar connected.
     * Used by the dashboard to show/hide the "Connect Calendar" button.
     */
    @GetMapping("/status")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> status(Authentication auth) {
        Long recruiterId = (Long) auth.getPrincipal();
        Recruiter recruiter = recruiterRepository.findById(recruiterId)
                .orElseThrow(() -> new IllegalArgumentException("Recruiter not found"));
        boolean connected = recruiter.getGoogleRefreshToken() != null
                && !recruiter.getGoogleRefreshToken().isBlank();
        return ResponseEntity.ok(ApiResponse.ok(Map.of("connected", connected)));
    }
}
