package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.ViewingStatus;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Tenant;
import com.projectx.projectx1.dto.entity.ViewingAppointment;
import com.projectx.projectx1.dto.repo.PropertyRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.dto.repo.ViewingAppointmentRepository;
import com.projectx.projectx1.dto.request.UpdateViewingStatusRequest;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

/**
 * Unit tests for viewing status updates and listing in {@link ViewingAppointmentController}.
 */
class ViewingAppointmentControllerTest {

    @Test
    void terminalViewingCannotBeModified() {
        ViewingAppointmentRepository viewings = mock(ViewingAppointmentRepository.class);
        PropertyRepository properties = mock(PropertyRepository.class);
        UnitRepository units = mock(UnitRepository.class);
        UserRepository users = mock(UserRepository.class);
        AuthorityService authority = mock(AuthorityService.class);
        AuditService audit = mock(AuditService.class);
        ViewingAppointmentController controller = new ViewingAppointmentController(
                viewings, properties, units, users, authority, audit);

        UUID viewingId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        ViewingAppointment appointment = ViewingAppointment.builder()
                .id(viewingId)
                .tenant(Tenant.builder().id(actorId).build())
                .property(Property.builder().id(UUID.randomUUID()).build())
                .status(ViewingStatus.COMPLETED)
                .build();
        when(viewings.findById(viewingId)).thenReturn(Optional.of(appointment));
        when(authority.userId(any(Jwt.class))).thenReturn(actorId);

        Jwt jwt = Jwt.withTokenValue("token").header("alg", "HS256")
                .subject(actorId.toString()).build();
        var authentication = new UsernamePasswordAuthenticationToken(
                "tenant", "n/a", List.of(new SimpleGrantedAuthority("ROLE_TENANT")));

        var result = controller.updateStatus(viewingId,
                new UpdateViewingStatusRequest(ViewingStatus.CANCELLED, null, null),
                jwt, authentication);

        assertEquals(409, result.getStatusCode().value());
        verify(viewings, never()).save(any());
        verifyNoInteractions(audit);
    }

    @Test
    void adminListReturnsEveryViewing() {
        ViewingAppointmentRepository viewings = mock(ViewingAppointmentRepository.class);
        AuthorityService authority = mock(AuthorityService.class);
        ViewingAppointmentController controller = new ViewingAppointmentController(
                viewings, mock(PropertyRepository.class), mock(UnitRepository.class),
                mock(UserRepository.class), authority, mock(AuditService.class));

        UUID actorId = UUID.randomUUID();
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "HS256")
                .subject(actorId.toString()).build();
        var authentication = new UsernamePasswordAuthenticationToken(
                "admin", "n/a", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        when(authority.userId(jwt)).thenReturn(actorId);
        when(authority.isAdmin(authentication)).thenReturn(true);
        when(viewings.findAll()).thenReturn(List.of());

        var result = controller.listMyViewings(jwt, authentication);

        assertEquals(200, result.getStatusCode().value());
        verify(viewings).findAll();
        verify(viewings, never()).findAllVisibleToUser(any());
    }
}
