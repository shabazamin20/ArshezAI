package com.hragent.service;

import com.hragent.dto.auth.AuthResponse;
import com.hragent.dto.auth.LoginRequest;
import com.hragent.dto.auth.RecruiterResponse;
import com.hragent.dto.auth.RegisterRequest;
import com.hragent.exception.HrAgentException;
import com.hragent.model.Recruiter;
import com.hragent.repository.RecruiterRepository;
import com.hragent.util.JwtUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final RecruiterRepository recruiterRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    @Transactional
    public AuthResponse register(RegisterRequest req) {
        if (recruiterRepository.existsByEmail(req.email())) {
            throw HrAgentException.conflict("Email is already registered");
        }

        Recruiter recruiter = new Recruiter();
        recruiter.setEmail(req.email().toLowerCase().strip());
        recruiter.setName(req.name().strip());
        recruiter.setPasswordHash(passwordEncoder.encode(req.password()));
        recruiter = recruiterRepository.save(recruiter);

        log.info("New recruiter registered: id={} email={}", recruiter.getId(), recruiter.getEmail());
        return toAuthResponse(recruiter);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest req) {
        Recruiter recruiter = recruiterRepository.findByEmail(req.email().toLowerCase().strip())
                .orElseThrow(() -> HrAgentException.badRequest("Invalid email or password"));

        if (!passwordEncoder.matches(req.password(), recruiter.getPasswordHash())) {
            log.warn("Failed login attempt for email={}", req.email());
            throw HrAgentException.badRequest("Invalid email or password");
        }

        log.info("Recruiter logged in: id={} email={}", recruiter.getId(), recruiter.getEmail());
        return toAuthResponse(recruiter);
    }

    @Transactional(readOnly = true)
    public RecruiterResponse me(Long recruiterId) {
        Recruiter r = recruiterRepository.findById(recruiterId)
                .orElseThrow(() -> HrAgentException.notFound("Recruiter not found"));
        return new RecruiterResponse(r.getId(), r.getEmail(), r.getName());
    }

    private AuthResponse toAuthResponse(Recruiter r) {
        String token = jwtUtil.generateToken(r.getId(), r.getEmail());
        return new AuthResponse(token, r.getId(), r.getEmail(), r.getName());
    }
}
