package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.UserRole;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class UserRegistrationFactory {

    private final Map<UserRole, UserRegistrationService> handlers;

    public UserRegistrationFactory(List<UserRegistrationService> services) {
        this.handlers = services.stream()
                .collect(Collectors.toUnmodifiableMap(UserRegistrationService::supportedRole, Function.identity()));
    }

    public UserRegistrationService getHandler(UserRole role) {
        UserRegistrationService handler = handlers.get(role);
        if (handler == null) {
            throw new IllegalArgumentException("Unsupported registration role: " + role);
        }
        return handler;
    }
}