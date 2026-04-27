package com.hragent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Main entry point for the AI HR Recruiter Agent application.
 *
 * @EnableAsync    — background sourcing/grading jobs (@Async)
 * @EnableScheduling — reminder email scheduler (@Scheduled)
 */
@SpringBootApplication
@EnableAsync
@EnableScheduling
public class HrAgentApplication {

    public static void main(String[] args) {
        SpringApplication.run(HrAgentApplication.class, args);
    }
}
