package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.RegisterRequest;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.Tenant;
import com.projectx.projectx1.dto.entity.User;
import com.projectx.projectx1.dto.repo.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class TenantRegistrationService extends UserRegistrationService {

    public TenantRegistrationService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        super(userRepository, passwordEncoder);
    }

    @Override
    public UserRole supportedRole() {
        return UserRole.TENANT;
    }

    @Override
    protected User createUser(RegisterRequest request, String encodedPassword, Landlord landlord) {
        return Tenant.builder()
                .email(request.email())
                .passwordHash(encodedPassword)
                .fullName(request.fullName())
                .phoneNumber(request.phoneNumber())
                .unitNumber(request.unitNumber())
                .build();
    }
}