package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.repo.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Base class supplying shared user repository and password encoder dependencies for role registration services.
 */
public abstract class UserRegistrationService {

    protected final UserRepository userRepository;

    protected final PasswordEncoder passwordEncoder;

    protected UserRegistrationService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }


}