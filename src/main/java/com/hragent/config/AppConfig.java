package com.hragent.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.concurrent.Executor;

/**
 * General Spring beans that don't belong to a specific sub-system config.
 */
@Configuration
public class AppConfig {

    /**
     * Jackson ObjectMapper with Java 8 date/time support.
     * Used by services to serialize/deserialize conversation state JSON.
     */
    @Bean
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        return mapper;
    }

    /**
     * WebClient for calling external HTTP APIs (Tavily).
     * Using WebClient even for synchronous calls because it has better
     * timeout/retry handling than RestTemplate.
     */
    @Bean
    public WebClient webClient() {
        return WebClient.builder()
                .codecs(configurer -> configurer
                        .defaultCodecs()
                        .maxInMemorySize(2 * 1024 * 1024)) // 2 MB response buffer
                .build();
    }

    /**
     * Thread pool for @Async sourcing and grading tasks.
     * Sourcing + grading can take 30–120 seconds per job, so they run
     * in background threads to keep the REST response fast.
     */
    @Bean(name = "taskExecutor")
    public Executor taskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("HrAgent-Async-");
        executor.initialize();
        return executor;
    }
}
