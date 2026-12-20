package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Caretaker;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.User;
import com.projectx.projectx1.dto.repo.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.Objects;

@Service
public class CaretakerRegistrationService extends UserRegistrationService {

    public CaretakerRegistrationService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        super(userRepository, passwordEncoder);
    }

    @Override
    public UserRole supportedRole() {
        return UserRole.CARETAKER;
    }

    @Override
    protected User createUser(com.projectx.projectx1.domain.dto.RegisterRequest request, String encodedPassword, Landlord landlord) {
        Objects.requireNonNull(landlord, "A Landlord must be provided when registering a Caretaker.");
        return Caretaker.builder()
                .email(request.email())
                .passwordHash(encodedPassword)
                .fullName(request.fullName())
                .phoneNumber(request.phoneNumber())
                .employer(landlord)
                .assignedPropertyCode(request.assignedPropertyCode())
                .hireDate(LocalDate.now())
                .build();
    }
}