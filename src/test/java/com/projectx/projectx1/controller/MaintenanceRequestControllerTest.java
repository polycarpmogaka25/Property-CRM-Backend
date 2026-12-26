package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.MaintenanceCategory;
import com.projectx.projectx1.dto.MaintenancePriority;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.entity.Caretaker;
import com.projectx.projectx1.dto.entity.MaintenanceRequest;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Tenant;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.repo.MaintenanceRequestRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.dto.request.CreateMaintenanceRequest;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

/**
 * Unit tests for creating requests via {@link MaintenanceRequestController}.
 */
class MaintenanceRequestControllerTest {

    @Test
    void occupiedTenantUnitCreatesMaintenanceRequest() {
        MaintenanceRequestRepository repository = mock(MaintenanceRequestRepository.class);
        UnitRepository units = mock(UnitRepository.class);
        UserRepository users = mock(UserRepository.class);
        MaintenanceRequestController controller =
                new MaintenanceRequestController(repository, units, users);

        UUID tenantId = UUID.randomUUID();
        UUID unitId = UUID.randomUUID();
        Tenant tenant = Tenant.builder().id(tenantId).fullName("Tenant").build();
        Caretaker caretaker = Caretaker.builder().id(UUID.randomUUID()).fullName("Caretaker").build();
        Property property = Property.builder().id(UUID.randomUUID()).caretaker(caretaker).build();
        Unit unit = mock(Unit.class);
        when(unit.getId()).thenReturn(unitId);
        when(unit.getStatus()).thenReturn(UnitStatus.OCCUPIED);
        when(unit.getProperty()).thenReturn(property);
        when(unit.getReservedByTenant()).thenReturn(tenant);
        when(units.findById(unitId)).thenReturn(Optional.of(unit));
        when(users.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(repository.save(any(MaintenanceRequest.class))).thenAnswer(invocation -> {
            MaintenanceRequest request = invocation.getArgument(0);
            request.setId(UUID.randomUUID());
            return request;
        });

        Jwt jwt = Jwt.withTokenValue("token").header("alg", "HS256")
                .subject(tenantId.toString()).build();
        var result = controller.createRequest(new CreateMaintenanceRequest(
                unitId, MaintenanceCategory.PLUMBING, MaintenancePriority.HIGH,
                "The kitchen pipe is leaking.", List.of()), jwt);

        assertEquals(201, result.getStatusCode().value());
        verify(repository).save(argThat(request ->
                request.getTenant().equals(tenant)
                        && request.getAssignedTo().equals(caretaker)
                        && request.getUnit().equals(unit)));
    }

    @Test
    void unavailableUnitIsRejected() {
        MaintenanceRequestRepository repository = mock(MaintenanceRequestRepository.class);
        UnitRepository units = mock(UnitRepository.class);
        UserRepository users = mock(UserRepository.class);
        MaintenanceRequestController controller =
                new MaintenanceRequestController(repository, units, users);
        UUID unitId = UUID.randomUUID();
        Unit unit = mock(Unit.class);
        when(unit.getStatus()).thenReturn(UnitStatus.AVAILABLE);
        when(units.findById(unitId)).thenReturn(Optional.of(unit));
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "HS256")
                .subject(UUID.randomUUID().toString()).build();

        var result = controller.createRequest(new CreateMaintenanceRequest(
                unitId, MaintenanceCategory.ELECTRICAL, MaintenancePriority.MEDIUM,
                "The socket is not working.", List.of()), jwt);

        assertEquals(400, result.getStatusCode().value());
        verifyNoInteractions(repository);
    }
}
