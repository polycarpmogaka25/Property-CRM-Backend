package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Tenant;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.repo.TenantRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.service.AuthorityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TenantControllerTest {

    private TenantRepository tenants;
    private UserRepository users;
    private UnitRepository units;
    private AuthorityService authority;
    private TenantController controller;

    @BeforeEach
    void setUp() {
        tenants = mock(TenantRepository.class);
        users = mock(UserRepository.class);
        units = mock(UnitRepository.class);
        authority = mock(AuthorityService.class);
        controller = new TenantController(tenants, users, units, authority);
    }

    @Test
    void createOnboardsTenantWithMaskedIdAndClaimToken() {
        var landlordId = UUID.randomUUID();
        var landlord = Landlord.builder().id(landlordId).email("l@example.com").fullName("Owner").role(UserRole.LANDLORD).build();
        var jwt = mock(Jwt.class);
        when(authority.userId(jwt)).thenReturn(landlordId);
        when(tenants.existsByIdNumberIgnoreCase("ID123456")).thenReturn(false);
        when(users.existsByEmailIgnoreCase("tenant@example.com")).thenReturn(false);
        when(users.findById(landlordId)).thenReturn(Optional.of(landlord));
        when(tenants.saveAndFlush(any(Tenant.class))).thenAnswer(inv -> {
            Tenant t = inv.getArgument(0);
            if (t.getId() == null) t.setId(UUID.randomUUID());
            return t;
        });

        var res = controller.create(new TenantController.CreateTenantRequest(
                "tenant@example.com", "Jane Tenant", "+254712345678", "id 123456", "A-1", "0700"), jwt);

        assertEquals(201, res.getStatusCode().value());
        var body = (Map<?, ?>) res.getBody();
        var dto = (TenantController.TenantResponse) body.get("tenant");
        assertEquals("****3456", dto.idNumber());
        assertNotNull(body.get("claimToken"));
        assertEquals(landlordId, dto.invitedBy());
    }

    @Test
    void createReturnsConflictForDuplicateIdOrEmail() {
        var jwt = mock(Jwt.class);
        when(authority.userId(jwt)).thenReturn(UUID.randomUUID());
        var req = new TenantController.CreateTenantRequest(
                "t@example.com", "Jane", "+254712345678", "AB1234", null, null);

        when(tenants.existsByIdNumberIgnoreCase("AB1234")).thenReturn(true);
        assertEquals(409, controller.create(req, jwt).getStatusCode().value());

        when(tenants.existsByIdNumberIgnoreCase("AB1234")).thenReturn(false);
        when(users.existsByEmailIgnoreCase("t@example.com")).thenReturn(true);
        assertEquals(409, controller.create(req, jwt).getStatusCode().value());
    }

    @Test
    void findByIdNumberEnforcesPropertyScope() {
        var tenantId = UUID.randomUUID();
        var tenant = Tenant.builder().id(tenantId).email("t@example.com").fullName("Jane").idNumber("12345678").build();
        var unit = mock(Unit.class);
        var property = mock(Property.class);
        var actorId = UUID.randomUUID();
        var jwt = mock(Jwt.class);

        when(tenants.findByIdNumberIgnoreCase("12345678")).thenReturn(Optional.of(tenant));
        when(authority.userId(jwt)).thenReturn(actorId);
        when(authority.role(jwt)).thenReturn(UserRole.AGENT);
        when(units.findAllByReservedByTenantId(tenantId)).thenReturn(List.of(unit));
        when(unit.getProperty()).thenReturn(property);
        when(authority.hasPropertyAccess(actorId, UserRole.AGENT, property)).thenReturn(false);

        assertEquals(403, controller.findByIdNumber("12345678", jwt).getStatusCode().value());

        when(authority.hasPropertyAccess(actorId, UserRole.AGENT, property)).thenReturn(true);
        assertEquals(200, controller.findByIdNumber("12345678", jwt).getStatusCode().value());
    }
}
