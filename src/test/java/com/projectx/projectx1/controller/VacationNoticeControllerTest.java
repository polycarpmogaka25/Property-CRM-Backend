package com.projectx.projectx1.controller;

import com.projectx.projectx1.config.DeadlinePolicy;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.entity.entity.DepositSettlement;
import com.projectx.projectx1.dto.entity.entity.VacationNotice;
import com.projectx.projectx1.dto.repo.DepositSettlementRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.VacationNoticeRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class VacationNoticeControllerTest {

    private VacationNoticeRepository notices;
    private DepositSettlementRepository settlements;
    private UnitRepository units;
    private AuthorityService authority;
    private AuditService audit;
    private VacationNoticeController controller;

    @BeforeEach
    void setUp() {
        notices = mock(VacationNoticeRepository.class);
        settlements = mock(DepositSettlementRepository.class);
        units = mock(UnitRepository.class);
        authority = mock(AuthorityService.class);
        audit = mock(AuditService.class);
        controller = new VacationNoticeController(notices, settlements, units, authority, audit);
    }

    @Test
    void submitRejectsPastMoveOutDate() {
        var jwt = mock(Jwt.class);
        when(authority.userId(jwt)).thenReturn(UUID.randomUUID());

        var res = controller.submit(new VacationNoticeController.SubmitNoticeRequest(
                UUID.randomUUID(), LocalDate.now(DeadlinePolicy.NAIROBI).minusDays(1), "Relocating", null), jwt);

        assertEquals(400, res.getStatusCode().value());
    }

    @Test
    void submitCreatesShortNoticeAndAudits() {
        var tenantId = UUID.randomUUID();
        var unitId = UUID.randomUUID();
        var propertyId = UUID.randomUUID();
        var jwt = mock(Jwt.class);
        var unit = mock(Unit.class);
        var property = mock(Property.class);

        when(authority.userId(jwt)).thenReturn(tenantId);
        when(authority.role(jwt)).thenReturn(UserRole.TENANT);
        when(units.findById(unitId)).thenReturn(Optional.of(unit));
        when(unit.getId()).thenReturn(unitId);
        when(unit.getStatus()).thenReturn(UnitStatus.OCCUPIED);
        when(unit.getReservedByTenantId()).thenReturn(tenantId);
        when(unit.getProperty()).thenReturn(property);
        when(property.getId()).thenReturn(propertyId);
        when(notices.existsByTenantIdAndUnitIdAndStatusIn(eq(tenantId), eq(unitId), any())).thenReturn(false);
        when(notices.save(any(VacationNotice.class))).thenAnswer(inv -> {
            VacationNotice n = inv.getArgument(0);
            n.setId(UUID.randomUUID());
            return n;
        });

        var res = controller.submit(new VacationNoticeController.SubmitNoticeRequest(
                unitId, LocalDate.now(DeadlinePolicy.NAIROBI).plusDays(5), "Job move", "0700000000"), jwt);

        assertEquals(201, res.getStatusCode().value());
        var body = (VacationNotice) res.getBody();
        assertTrue(body.isShortNotice());
        assertEquals("SUBMITTED", body.getStatus());
        verify(audit).record(eq("VACATION_NOTICE"), eq(body.getId()), eq("NEW"), eq("SUBMITTED"),
                eq(tenantId), eq(UserRole.TENANT), eq(propertyId), eq("shortNotice=true"), any());
    }

    @Test
    void withdrawRejectsNonOwnerAndAllowsOwner() {
        var ownerId = UUID.randomUUID();
        var notice = VacationNotice.builder().id(UUID.randomUUID()).tenantId(ownerId).propertyId(UUID.randomUUID()).status("SUBMITTED").build();
        var jwt = mock(Jwt.class);
        when(notices.findById(notice.getId())).thenReturn(Optional.of(notice));

        when(authority.userId(jwt)).thenReturn(UUID.randomUUID());
        assertEquals(403, controller.update(notice.getId(), new VacationNoticeController.UpdateNoticeRequest("WITHDRAWN", "no"), jwt).getStatusCode().value());

        when(authority.userId(jwt)).thenReturn(ownerId);
        when(authority.role(jwt)).thenReturn(UserRole.TENANT);
        var ok = controller.update(notice.getId(), new VacationNoticeController.UpdateNoticeRequest("WITHDRAWN", "staying"), jwt);
        assertEquals(200, ok.getStatusCode().value());
        assertEquals("WITHDRAWN", notice.getStatus());
    }

    @Test
    void completeReleasesUnitAndOpensSettlement() {
        var actorId = UUID.randomUUID();
        var unitId = UUID.randomUUID();
        var notice = VacationNotice.builder().id(UUID.randomUUID()).unitId(unitId).tenantId(UUID.randomUUID()).propertyId(UUID.randomUUID()).status("ACKNOWLEDGED").build();
        var unit = mock(Unit.class);
        var property = mock(Property.class);
        var jwt = mock(Jwt.class);
        var settlementId = UUID.randomUUID();

        when(authority.userId(jwt)).thenReturn(actorId);
        when(authority.role(jwt)).thenReturn(UserRole.LANDLORD);
        when(notices.findById(notice.getId())).thenReturn(Optional.of(notice));
        when(units.findByIdForUpdate(unitId)).thenReturn(Optional.of(unit));
        when(unit.getId()).thenReturn(unitId);
        when(unit.getProperty()).thenReturn(property);
        when(unit.isReadyForListing()).thenReturn(true);
        when(unit.getDepositMinor()).thenReturn(500_000L);
        when(authority.canCompleteDeparture(actorId, UserRole.LANDLORD, property)).thenReturn(true);
        when(settlements.save(any(DepositSettlement.class))).thenAnswer(inv -> {
            DepositSettlement s = inv.getArgument(0);
            s.setId(settlementId);
            return s;
        });

        var res = controller.update(notice.getId(), new VacationNoticeController.UpdateNoticeRequest("COMPLETED", "done"), jwt);

        assertEquals(200, res.getStatusCode().value());
        assertEquals("COMPLETED", notice.getStatus());
        assertEquals(settlementId, ((Map<?, ?>) res.getBody()).get("settlementId"));
        verify(unit).setStatus(UnitStatus.AVAILABLE);
        verify(units).save(unit);
    }

    @Test
    void clearVacantUnitBlocksOccupiedAndMarksReady() {
        var unitId = UUID.randomUUID();
        var unit = mock(Unit.class);
        var property = mock(Property.class);
        var jwt = mock(Jwt.class);
        when(units.findByIdForUpdate(unitId)).thenReturn(Optional.of(unit));
        when(unit.getId()).thenReturn(unitId);
        when(unit.getProperty()).thenReturn(property);
        when(property.getId()).thenReturn(UUID.randomUUID());

        when(unit.getStatus()).thenReturn(UnitStatus.OCCUPIED);
        assertEquals(409, controller.clearVacantUnit(unitId, new VacationNoticeController.ClearanceRequest(true, null, "ok"), jwt).getStatusCode().value());

        when(unit.getStatus()).thenReturn(UnitStatus.MAINTENANCE);
        when(unit.isReadyForListing()).thenReturn(true);
        var res = controller.clearVacantUnit(unitId, new VacationNoticeController.ClearanceRequest(true, null, "painted"), jwt);
        assertEquals(200, res.getStatusCode().value());
        verify(unit).setReadyForListing(true);
        verify(unit).setStatus(UnitStatus.AVAILABLE);
    }
}
