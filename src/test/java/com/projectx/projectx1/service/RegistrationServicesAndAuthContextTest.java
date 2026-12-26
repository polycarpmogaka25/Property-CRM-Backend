package com.projectx.projectx1.service;

import com.projectx.projectx1.AuthContext;
import com.projectx.projectx1.dto.CurrentUser;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.repo.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class RegistrationServicesAndAuthContextTest {

    @Test
    void registrationServicesAreInstantiableSubclasses() {
        var repo = mock(UserRepository.class);
        var encoder = mock(PasswordEncoder.class);

        assertInstanceOf(UserRegistrationService.class, new TenantRegistrationService(repo, encoder));
        assertInstanceOf(UserRegistrationService.class, new LandlordRegistrationService(repo, encoder));
        assertInstanceOf(UserRegistrationService.class, new CaretakerRegistrationService(repo, encoder));
    }

    @Test
    void authContextBindsCurrentUserViaScopedValue() {
        var current = new CurrentUser(UUID.randomUUID(), "user@example.com", UserRole.TENANT);

        assertFalse(AuthContext.CURRENT_USER.isBound());
        var observed = ScopedValue.where(AuthContext.CURRENT_USER, current)
                .call(() -> AuthContext.CURRENT_USER.get());

        assertEquals(current, observed);
        assertFalse(AuthContext.CURRENT_USER.isBound());
    }
}
