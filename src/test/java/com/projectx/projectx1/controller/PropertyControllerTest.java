package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.ApprovalMode;
import com.projectx.projectx1.dto.UnitType;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Agent;
import com.projectx.projectx1.dto.entity.Caretaker;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.repo.PropertyRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PropertyControllerTest {

    private PropertyRepository properties;
    private UnitRepository units;
    private UserRepository users;
    private AuthorityService authority;
    private AuditService audit;
    private PropertyController controller;

    @BeforeEach
    void setUp() {
        properties = mock(PropertyRepository.class);
        units = mock(UnitRepository.class);
        users = mock(UserRepository.class);
        authority = mock(AuthorityService.class);
        audit = mock(AuditService.class);
        controller = new PropertyController(properties, units, users, authority, audit);
    }

    @Test
    void createPropertyValidatesLandlordScopeAndCreatesListedProperty() {
        var landlordId = UUID.randomUUID();
        var agentId = UUID.randomUUID();
        var caretakerId = UUID.randomUUID();
        var landlord = Landlord.builder().id(landlordId).taxPin("A123456789B").payoutAccount("PAY-1").build();
        var agent = Agent.builder().id(agentId).agencyName("Agency").licenseNumber("LIC-1").commissionRate(BigDecimal.valueOf(5)).build();
        var caretaker = Caretaker.builder().id(caretakerId).build();
        var jwt = mock(Jwt.class);

        when(authority.userId(jwt)).thenReturn(landlordId);
        when(authority.role(jwt)).thenReturn(UserRole.LANDLORD);
        when(users.findById(landlordId)).thenReturn(Optional.of(landlord));
        when(users.findById(agentId)).thenReturn(Optional.of(agent));
        when(users.findById(caretakerId)).thenReturn(Optional.of(caretaker));
        when(properties.existsByPropertyCodeIgnoreCase("PROP-99")).thenReturn(false);
        when(properties.findAllByCaretakerId(caretakerId)).thenReturn(List.of());
        when(properties.saveAndFlush(any(Property.class))).thenAnswer(inv -> {
            Property p = inv.getArgument(0);
            p.setId(UUID.randomUUID());
            p.getUnits().forEach(u -> u.setId(UUID.randomUUID()));
            return p;
        });

        var unitReq = new PropertyController.UnitRequest("a-1", UnitType.ONE_BEDROOM, 200_000, 200_000, "KES", true);

        var forbidden = controller.createProperty(new PropertyController.CreatePropertyRequest(
                "PROP-99", "Towers", "Nairobi", "Desc", "+254700000000", UUID.randomUUID(),
                agentId, caretakerId, true, List.of(unitReq), ApprovalMode.OWNER_DIRECT, null, null), jwt);
        assertEquals(403, forbidden.getStatusCode().value());

        var missingStaff = controller.createProperty(new PropertyController.CreatePropertyRequest(
                "PROP-99", "Towers", "Nairobi", "Desc", "+254700000000", landlordId,
                null, null, true, List.of(unitReq), ApprovalMode.OWNER_DIRECT, null, null), jwt);
        assertEquals(400, missingStaff.getStatusCode().value());

        var created = controller.createProperty(new PropertyController.CreatePropertyRequest(
                "PROP-99", "Towers", "Nairobi", "Desc", "+254700000000", landlordId,
                agentId, caretakerId, true, List.of(unitReq), ApprovalMode.OWNER_DIRECT, null, null), jwt);
        assertEquals(201, created.getStatusCode().value());
        var body = (PropertyController.PropertyResponse) created.getBody();
        assertEquals("PROP-99", body.propertyCode());
        assertEquals(1, body.units().size());
        assertEquals("A-1", body.units().getFirst().unitNumber());
    }

    @Test
    void createUnitRejectsDuplicatesAndPersistsValidUnit() {
        var propertyId = UUID.randomUUID();
        var landlordId = UUID.randomUUID();
        var property = Property.builder().id(propertyId).landlord(Landlord.builder().id(landlordId).build()).build();
        var jwt = mock(Jwt.class);

        when(authority.userId(jwt)).thenReturn(landlordId);
        when(authority.role(jwt)).thenReturn(UserRole.LANDLORD);
        when(properties.findById(propertyId)).thenReturn(Optional.of(property));
        when(authority.hasPropertyAccess(landlordId, UserRole.LANDLORD, property)).thenReturn(true);

        var req = new PropertyController.UnitRequest("B-02", UnitType.TWO_BEDROOM, 300_000, 300_000, "KES", true);
        when(units.existsByPropertyIdAndUnitNumberIgnoreCase(propertyId, "B-02")).thenReturn(true);
        assertEquals(409, controller.createUnit(propertyId, req, jwt).getStatusCode().value());

        when(units.existsByPropertyIdAndUnitNumberIgnoreCase(propertyId, "B-02")).thenReturn(false);
        when(units.saveAndFlush(any(Unit.class))).thenAnswer(inv -> {
            Unit u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });
        assertEquals(201, controller.createUnit(propertyId, req, jwt).getStatusCode().value());
    }

    @Test
    void updateApprovalSettingsEnforcesScopeAndAudits() {
        var propertyId = UUID.randomUUID();
        var landlordId = UUID.randomUUID();
        var property = Property.builder().id(propertyId).landlord(Landlord.builder().id(landlordId).build()).build();
        var jwt = mock(Jwt.class);

        when(authority.userId(jwt)).thenReturn(landlordId);
        when(authority.role(jwt)).thenReturn(UserRole.LANDLORD);
        when(properties.findById(propertyId)).thenReturn(Optional.of(property));
        when(authority.hasPropertyAccess(landlordId, UserRole.LANDLORD, property)).thenReturn(true);
        when(properties.save(property)).thenReturn(property);

        var res = controller.updateApprovalSettings(propertyId,
                new PropertyController.ApprovalSettingsRequest(ApprovalMode.AGENCY_THRESHOLD, 50_000L, 100_000L), jwt);

        assertEquals(200, res.getStatusCode().value());
        assertEquals(ApprovalMode.AGENCY_THRESHOLD, property.getApprovalMode());
        verify(audit).recordChange(eq("PROPERTY_APPROVAL"), eq(propertyId), eq("SETTINGS_UPDATED"),
                isNull(), isNull(), isNull(), isNull(), eq(landlordId), eq(UserRole.LANDLORD), eq(propertyId), any(), isNull());
    }
}
