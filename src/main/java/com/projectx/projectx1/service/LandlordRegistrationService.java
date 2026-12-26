package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.repo.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Provides landlord-specific registration support inheriting shared user persistence and password encoding.
 */
@Service
public class LandlordRegistrationService extends UserRegistrationService {

    public LandlordRegistrationService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        super(userRepository, passwordEncoder);
    }

}