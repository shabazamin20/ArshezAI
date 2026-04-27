package com.hragent.config;

import com.hragent.model.JobRequisition;
import com.hragent.model.Recruiter;
import com.hragent.model.enums.RequisitionStatus;
import com.hragent.repository.JobRequisitionRepository;
import com.hragent.repository.RecruiterRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@Profile("dev")
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private final RecruiterRepository recruiterRepository;
    private final JobRequisitionRepository jobRequisitionRepository;
    private final PasswordEncoder passwordEncoder;

    private static final String DEV_EMAIL = "recruiter@arshezai.dev";

    @Override
    public void run(String... args) {
        if (recruiterRepository.existsByEmail(DEV_EMAIL)) {
            log.info("DataSeeder: seed data already present, skipping.");
            return;
        }

        Recruiter recruiter = seedRecruiter();
        seedJobRequisition(recruiter);
        log.info("DataSeeder: seed complete — recruiter='{}', use password 'password123' to log in.",
                DEV_EMAIL);
    }

    private Recruiter seedRecruiter() {
        Recruiter r = new Recruiter();
        r.setEmail(DEV_EMAIL);
        r.setName("Dev Recruiter");
        r.setPasswordHash(passwordEncoder.encode("password123"));
        return recruiterRepository.save(r);
    }

    private void seedJobRequisition(Recruiter recruiter) {
        JobRequisition req = new JobRequisition();
        req.setRecruiter(recruiter);
        req.setTitle("Senior Backend Engineer");
        req.setDescription("""
                We are looking for a Senior Backend Engineer to join our growing platform team.
                You will design and build scalable APIs, mentor junior engineers, and collaborate
                closely with product and frontend teams to ship features that delight users.
                """);
        req.setRequirementsJson("""
                {
                  "must_have": ["Java 17+", "Spring Boot", "MySQL", "REST APIs"],
                  "nice_to_have": ["Kotlin", "Kafka", "AWS", "Docker"],
                  "experience_years": 4,
                  "location": "Remote (UTC-5 to UTC+3)"
                }
                """);
        req.setStatus(RequisitionStatus.ACTIVE);
        jobRequisitionRepository.save(req);
    }
}
