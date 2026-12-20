package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.RegisterResponse;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.User;
import com.projectx.projectx1.dto.repo.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;

public abstract class UserRegistrationService {

    protected final UserRepository userRepository;

    protected final PasswordEncoder passwordEncoder;

    protected UserRegistrationService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }


    public final RegisterResponse register(com.projectx.projectx1.domain.dto.RegisterRequest request, Landlord landlord) {
        validateRequest(request);
        String encodedPassword = passwordEncoder.encode(request.password());
        User user = createUser(request, encodedPassword, landlord);
        User saved = userRepository.save(user);
        return new RegisterResponse(saved.getId(), saved.getEmail(), saved.getFullName(), saved.getRole());
    }

    protected void validateRequest(com.projectx.projectx1.domain.dto.RegisterRequest request) {
        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            throw new IllegalArgumentException("Email is already registered: " + request.email());
        }
    }

    public abstract UserRole supportedRole();
    protected abstract User createUser(com.projectx.projectx1.domain.dto.RegisterRequest request, String encodedPassword, Landlord landlord);
}