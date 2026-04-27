package com.hragent.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * Thin wrapper around the Tavily search API.
 * POST https://api.tavily.com/search → returns a list of web results.
 */
@Slf4j
@Service
public class TavilySearchClient {

    private final RestClient restClient;
    private final String apiKey;
    private final int defaultMaxResults;

    public TavilySearchClient(
            @Value("${tavily.api-key}") String apiKey,
            @Value("${tavily.base-url:https://api.tavily.com}") String baseUrl,
            @Value("${tavily.max-results:10}") int defaultMaxResults) {
        this.apiKey = apiKey;
        this.defaultMaxResults = defaultMaxResults;
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Content-Type", "application/json")
                .build();
    }

    public List<SearchResult> search(String query, int maxResults) {
        log.debug("Tavily search: query='{}' maxResults={}", query, maxResults);

        var body = Map.of(
                "api_key",      apiKey,
                "query",        query,
                "max_results",  Math.min(maxResults, defaultMaxResults),
                "search_depth", "basic",
                "include_raw_content", false
        );

        try {
            TavilyResponse response = restClient.post()
                    .uri("/search")
                    .body(body)
                    .retrieve()
                    .body(TavilyResponse.class);

            List<SearchResult> results = response != null && response.results() != null
                    ? response.results() : List.of();

            log.debug("Tavily returned {} results for query='{}'", results.size(), query);
            return results;
        } catch (Exception e) {
            log.error("Tavily search failed for query='{}': {}", query, e.getMessage());
            return List.of();
        }
    }

    // ── Response types ──────────────────────────────────────────────────────────

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TavilyResponse(List<SearchResult> results) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SearchResult(
            String title,
            String url,
            String content,
            @JsonProperty("raw_content") String rawContent,
            double score
    ) {}
}
