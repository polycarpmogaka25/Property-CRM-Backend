package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.User;
import com.projectx.projectx1.dto.repo.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class LandlordRegistrationService extends UserRegistrationService {

    public LandlordRegistrationService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        super(userRepository, passwordEncoder);
    }

    @Override
    public UserRole supportedRole() {
        return UserRole.LANDLORD;
    }

    @Override
    protected User createUser(com.projectx.projectx1.domain.dto.RegisterRequest request, String encodedPassword, Landlord ignored) {
        return Landlord.builder()
                .email(request.email())
                .passwordHash(encodedPassword)
                .fullName(request.fullName())
                .phoneNumber(request.phoneNumber())
                .build();
    }
}