package com.hragent.config;

import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.json.JsonFactory;
import com.google.api.client.json.gson.GsonFactory;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.security.GeneralSecurityException;

/**
 * Configures shared Google API infrastructure.
 *
 * Credentials are read from environment variables:
 *   GOOGLE_CLIENT_ID     — from Google Cloud Console OAuth2 client
 *   GOOGLE_CLIENT_SECRET — from Google Cloud Console OAuth2 client
 *   APP_BASE_URL         — e.g. https://yourapp.up.railway.app (no trailing slash)
 *
 * The redirect URI is constructed as APP_BASE_URL + /api/auth/google/callback.
 * Register this exact URI in Google Cloud Console → Credentials → OAuth 2.0 Client IDs.
 */
@Slf4j
@Configuration
@Getter
public class GoogleCalendarConfig {

    @Value("${google.oauth.client-id}")
    private String clientId;

    @Value("${google.oauth.client-secret}")
    private String clientSecret;

    @Value("${google.oauth.redirect-uri}")
    private String redirectUri;

    /**
     * Shared JSON factory — GsonFactory is the recommended implementation in google-api-client 2.x.
     */
    @Bean
    public JsonFactory jsonFactory() {
        return GsonFactory.getDefaultInstance();
    }

    /**
     * Shared HTTP transport — handles SSL certificate verification.
     */
    @Bean
    public HttpTransport httpTransport() {
        try {
            return GoogleNetHttpTransport.newTrustedTransport();
        } catch (GeneralSecurityException | IOException e) {
            log.error("Failed to create Google HTTP transport", e);
            throw new IllegalStateException("Cannot initialize Google HTTP transport", e);
        }
    }
}
