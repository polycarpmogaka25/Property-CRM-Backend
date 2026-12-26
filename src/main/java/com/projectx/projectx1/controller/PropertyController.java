package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.UnitType;
import com.projectx.projectx1.dto.ApprovalMode;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.Agent;
import com.projectx.projectx1.dto.entity.Caretaker;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.repo.PropertyRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.*;

/**
 * Manages property and unit creation, listing, updates, staff assignment, and lifecycle controls.
 */
@RestController
@RequestMapping("/api/properties")
@RequiredArgsConstructor
public class PropertyController {

    private static final long MAX_MINOR_AMOUNT = 999_999_999_999L;

    private final PropertyRepository properties;

    private final UnitRepository units;

    private final UserRepository users;

    private final AuthorityService authority;

    private final AuditService audit;

    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PostMapping
    public ResponseEntity<?> createProperty(@Valid @RequestBody CreatePropertyRequest request, @AuthenticationPrincipal Jwt jwt) {
        var actorId = authority.userId(jwt);
        var actorRole = authority.role(jwt);

        var landlordId = actorRole == UserRole.LANDLORD ? actorId : request.landlordId();
        if (landlordId == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "landlordId is required for ADMIN property creation."));
        }
        if (actorRole == UserRole.LANDLORD && request.landlordId() != null
                && !actorId.equals(request.landlordId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Landlords may only create properties for themselves."));
        }

        var landlordUser = users.findById(landlordId).orElse(null);
        if (!(landlordUser instanceof Landlord landlord)) {
            return ResponseEntity.badRequest().body(Map.of("error", "landlordId must identify a landlord account."));
        }

        String propertyCode = request.propertyCode() == null || request.propertyCode().isBlank()
                ? "PROP-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT)
                : request.propertyCode().trim().toUpperCase(Locale.ROOT);
        if (properties.existsByPropertyCodeIgnoreCase(propertyCode)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Property code is already in use."));
        }
        var duplicateUnitNumber = findDuplicateUnitNumber(request.units());
        if (duplicateUnitNumber != null) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Duplicate unit number in property: " + duplicateUnitNumber));
        }

        Agent agent = null;
        if (request.agentId() != null) {
            var agentUser = users.findById(request.agentId()).orElse(null);
            if (!(agentUser instanceof Agent assignedAgent)) {
                return ResponseEntity.badRequest().body(Map.of("error", "agentId must identify an agent account."));
            }
            agent = assignedAgent;
        }
        Caretaker caretaker = null;
        if (request.caretakerId() != null) {
            var caretakerUser = users.findById(request.caretakerId()).orElse(null);
            if (!(caretakerUser instanceof Caretaker assignedCaretaker)) {
                return ResponseEntity.badRequest().body(Map.of("error", "caretakerId must identify a caretaker account."));
            }
            caretaker = assignedCaretaker;
        }
        var listed = request.listed() == null || request.listed();
        if (listed && (agent == null || caretaker == null)) {
            var fields = new LinkedHashMap<String, String>();
            if (agent == null) fields.put("agentId", "An agent is required before listing a property.");
            if (caretaker == null) fields.put("caretakerId", "A caretaker is required before listing a property.");
            return ResponseEntity.badRequest().body(Map.of("error", "Listed properties require an assigned agent and caretaker.", "fields", fields));
        }
        if (listed && !landlordProfileReady(landlord)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "A landlord tax PIN and payout account are required before listing.",
                    "fields", Map.of("taxPin", "Required before listing.", "payoutAccount", "Required before listing.")));
        }
        if (listed && !agentProfileReady(agent)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "The assigned agent profile must include agency, license, and commission details."));
        }
        if (agent != null && agent.getLandlord() != null
                && !agent.getLandlord().getId().equals(landlord.getId())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Assigned agent belongs to a different landlord."));
        }
        if (caretaker != null && caretaker.getEmployer() != null
                && !caretaker.getEmployer().getId().equals(landlord.getId())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Assigned caretaker belongs to a different landlord."));
        }

        Property property = Property.builder()
                .propertyCode(propertyCode)
                .name(request.name().trim())
                .location(request.location().trim())
                .description(request.description())
                .emergencyPhone(request.emergencyPhone())
                .landlord(landlord)
                .agent(agent)
                .caretaker(caretaker)
                .listed(listed)
                .approvalMode(request.approvalMode() == null ? ApprovalMode.OWNER_DIRECT : request.approvalMode())
                .routineApprovalCapMinor(request.routineApprovalCapMinor())
                .emergencySpendCapMinor(request.emergencySpendCapMinor())
                .units(new ArrayList<>())
                .build();
        for (UnitRequest unitRequest : request.units()) {
            property.getUnits().add(toUnit(property, unitRequest));
        }

        Property saved = properties.saveAndFlush(property);
        if (agent != null) {
            agent.setLandlord(landlord);
            users.save(agent);
        }
        if (caretaker != null) {
            linkCaretaker(saved, caretaker);
        }
        audit.record("PROPERTY", saved.getId(), "NEW", "CREATED", actorId, actorRole,
                saved.getId(), "Created property with " + saved.getUnits().size() + " units", 0L);
        for (Unit unit : saved.getUnits()) {
            audit.record("UNIT", unit.getId(), "NEW", "AVAILABLE", actorId, actorRole,
                    saved.getId(), "Created with property", unit.getVersion());
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(saved));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PatchMapping("/{propertyId}/listing")
    public ResponseEntity<?> updateListing(@PathVariable UUID propertyId,
                                           @Valid @RequestBody ListingRequest request,
                                           @AuthenticationPrincipal Jwt jwt) {
        var property = properties.findById(propertyId).orElse(null);
        if (property == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Property not found."));
        }
        if (!authority.hasPropertyAccess(authority.userId(jwt), authority.role(jwt), property)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Out of property scope."));
        }
        if (request.listed() && (property.getAgent() == null || property.getCaretaker() == null)) {
            var fields = new LinkedHashMap<String, String>();
            if (property.getAgent() == null) fields.put("agentId", "An agent is required before listing a property.");
            if (property.getCaretaker() == null) fields.put("caretakerId", "A caretaker is required before listing a property.");
            return ResponseEntity.badRequest().body(Map.of("error", "Listed properties require an assigned agent and caretaker.", "fields", fields));
        }
        if (request.listed() && !landlordProfileReady(property.getLandlord())) {
            return ResponseEntity.badRequest().body(Map.of("error", "A landlord tax PIN and payout account are required before listing."));
        }
        if (request.listed() && !agentProfileReady(property.getAgent())) {
            return ResponseEntity.badRequest().body(Map.of("error", "The assigned agent profile must include agency, license, and commission details."));
        }
        property.setListed(request.listed());
        if (request.listed()) {
            if (property.getAgent() != null) {
                property.getAgent().setLandlord(property.getLandlord());
                users.save(property.getAgent());
            }
            if (property.getCaretaker() != null) linkCaretaker(property, property.getCaretaker());
        }
        return ResponseEntity.ok(toResponse(properties.save(property)));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PatchMapping("/{propertyId}/approval-settings")
    public ResponseEntity<?> updateApprovalSettings(@PathVariable UUID propertyId,
                                                    @Valid @RequestBody ApprovalSettingsRequest request,
                                                    @AuthenticationPrincipal Jwt jwt) {
        var property = properties.findById(propertyId).orElse(null);
        if (property == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Property not found."));
        }
        var actorId = authority.userId(jwt);
        var role = authority.role(jwt);
        if (!authority.hasPropertyAccess(actorId, role, property)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Out of property scope."));
        }
        property.setApprovalMode(request.approvalMode());
        property.setRoutineApprovalCapMinor(request.routineApprovalCapMinor());
        property.setEmergencySpendCapMinor(request.emergencySpendCapMinor());
        var saved = properties.save(property);
        audit.recordChange("PROPERTY_APPROVAL", saved.getId(), "SETTINGS_UPDATED", null, null,
                null, null, actorId, role, saved.getId(), "Approval mode and caps updated.", null);
        return ResponseEntity.ok(toResponse(saved));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PatchMapping("/{propertyId}/code")
    public ResponseEntity<?> updatePropertyCode(@PathVariable UUID propertyId,
                                                @Valid @RequestBody PropertyCodeRequest request,
                                                @AuthenticationPrincipal Jwt jwt) {
        var property = properties.findById(propertyId).orElse(null);
        if (property == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Property not found."));
        }
        if (!authority.hasPropertyAccess(authority.userId(jwt), authority.role(jwt), property)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Out of property scope."));
        }
        var code = request.propertyCode().trim().toUpperCase(Locale.ROOT);
        if (!code.equalsIgnoreCase(property.getPropertyCode()) && properties.existsByPropertyCodeIgnoreCase(code)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Property code is already in use."));
        }
        property.setPropertyCode(code);
        if (property.getCaretaker() != null) {
            property.getCaretaker().setAssignedPropertyCode(code);
            property.getCaretaker().setProperty(property);
            users.save(property.getCaretaker());
        }
        return ResponseEntity.ok(toResponse(properties.save(property)));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PatchMapping("/{propertyId}/staff")
    public ResponseEntity<?> updateStaff(@PathVariable UUID propertyId,
                                         @Valid @RequestBody StaffUpdateRequest request,
                                         @AuthenticationPrincipal Jwt jwt) {
        var property = properties.findById(propertyId).orElse(null);
        if (property == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Property not found."));
        }
        if (!authority.hasPropertyAccess(authority.userId(jwt), authority.role(jwt), property)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Out of property scope."));
        }
        Agent agent = property.getAgent();
        if (request.agentId() != null) {
            var found = users.findById(request.agentId()).orElse(null);
            if (!(found instanceof Agent assignedAgent)) {
                return ResponseEntity.badRequest().body(Map.of("error", "agentId must identify an agent account."));
            }
            if (assignedAgent.getLandlord() != null
                    && !assignedAgent.getLandlord().getId().equals(property.getLandlord().getId())) {
                return ResponseEntity.badRequest().body(Map.of("error", "Assigned agent belongs to a different landlord."));
            }
            agent = assignedAgent;
        } else if (Boolean.TRUE.equals(request.clearAgent())) {
            agent = null;
        }

        Caretaker caretaker = property.getCaretaker();
        if (request.caretakerId() != null) {
            var found = users.findById(request.caretakerId()).orElse(null);
            if (!(found instanceof Caretaker assignedCaretaker)) {
                return ResponseEntity.badRequest().body(Map.of("error", "caretakerId must identify a caretaker account."));
            }
            if (assignedCaretaker.getEmployer() != null
                    && !assignedCaretaker.getEmployer().getId().equals(property.getLandlord().getId())) {
                return ResponseEntity.badRequest().body(Map.of("error", "Assigned caretaker belongs to a different landlord."));
            }
            caretaker = assignedCaretaker;
        } else if (Boolean.TRUE.equals(request.clearCaretaker())) {
            caretaker = null;
        }

        var listed = request.listed() == null ? property.isListed() : request.listed();
        if (listed && (agent == null || caretaker == null)) {
            var fields = new LinkedHashMap<String, String>();
            if (agent == null) fields.put("agentId", "An agent is required before listing a property.");
            if (caretaker == null) fields.put("caretakerId", "A caretaker is required before listing a property.");
            return ResponseEntity.badRequest().body(Map.of("error", "Listed properties require an assigned agent and caretaker.", "fields", fields));
        }
        if (listed && !landlordProfileReady(property.getLandlord())) {
            return ResponseEntity.badRequest().body(Map.of("error", "A landlord tax PIN and payout account are required before listing."));
        }
        if (listed && !agentProfileReady(agent)) {
            return ResponseEntity.badRequest().body(Map.of("error", "The assigned agent profile must include agency, license, and commission details."));
        }
        var previousCaretaker = property.getCaretaker();
        if (previousCaretaker != null && (caretaker == null
                || !previousCaretaker.getId().equals(caretaker.getId()))) {
            previousCaretaker.setProperty(null);
            previousCaretaker.setAssignedPropertyCode(null);
            users.save(previousCaretaker);
        }
        property.setListed(listed);
        property.setAgent(agent);
        property.setCaretaker(caretaker);
        if (agent != null) {
            agent.setLandlord(property.getLandlord());
            users.save(agent);
        }
        if (caretaker != null) linkCaretaker(property, caretaker);
        return ResponseEntity.ok(toResponse(properties.save(property)));
    }

    private void linkCaretaker(Property property, Caretaker caretaker) {
        properties.findAllByCaretakerId(caretaker.getId()).stream()
                .filter(previousProperty -> !previousProperty.getId().equals(property.getId()))
                .forEach(previousProperty -> {
                    previousProperty.setCaretaker(null);
                    previousProperty.setListed(false);
                    properties.save(previousProperty);
                });
        caretaker.setProperty(property);
        caretaker.setAssignedPropertyCode(property.getPropertyCode());
        caretaker.setEmployer(property.getLandlord());
        users.save(caretaker);
    }

    private static boolean landlordProfileReady(Landlord landlord) {
        return landlord != null && landlord.getTaxPin() != null && !landlord.getTaxPin().isBlank()
                && landlord.getPayoutAccount() != null && !landlord.getPayoutAccount().isBlank();
    }

    private static boolean agentProfileReady(Agent agent) {
        return agent != null && agent.getAgencyName() != null && !agent.getAgencyName().isBlank()
                && agent.getLicenseNumber() != null && !agent.getLicenseNumber().isBlank()
                && agent.getCommissionRate() != null
                && agent.getCommissionRate().signum() >= 0
                && agent.getCommissionRate().compareTo(BigDecimal.valueOf(100)) <= 0;
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD', 'AGENT')")
    @Transactional
    @PostMapping("/{propertyId}/units")
    public ResponseEntity<?> createUnit(@PathVariable UUID propertyId, @Valid @RequestBody UnitRequest request, @AuthenticationPrincipal Jwt jwt) {
        var actorId = authority.userId(jwt);
        var actorRole = authority.role(jwt);
        var property = properties.findById(propertyId).orElse(null);
        if (property == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Property not found."));
        }
        if (!authority.hasPropertyAccess(actorId, actorRole, property)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Out of property scope."));
        }

        String normalizedNumber = request.unitNumber().trim().toUpperCase(Locale.ROOT);
        if (units.existsByPropertyIdAndUnitNumberIgnoreCase(propertyId, normalizedNumber)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Unit number is already in use: " + normalizedNumber));
        }

        Unit saved = units.saveAndFlush(toUnit(property, request));
        audit.record("UNIT", saved.getId(), "NEW", "AVAILABLE", actorId, actorRole,
                propertyId, "Created unit", saved.getVersion());
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(saved));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD', 'AGENT', 'CARETAKER')")
    @Transactional(readOnly = true)
    @GetMapping("/{propertyId}/units")
    public ResponseEntity<?> getUnits(@PathVariable UUID propertyId, @AuthenticationPrincipal Jwt jwt) {
        var actorId = authority.userId(jwt);
        var actorRole = authority.role(jwt);
        var property = properties.findById(propertyId).orElse(null);
        if (property == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Property not found."));
        }
        if (!authority.hasPropertyAccess(actorId, actorRole, property)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Out of property scope."));
        }
        return ResponseEntity.ok(units.findAllByPropertyIdOrderByUnitNumberAsc(propertyId)
                .stream().map(this::toResponse).toList());
    }

    private Unit toUnit(Property property, UnitRequest request) {
        return Unit.builder()
                .property(property)
                .unitNumber(request.unitNumber().trim().toUpperCase(Locale.ROOT))
                .unitType(request.unitType())
                .monthlyRent(BigDecimal.valueOf(request.rentMinor(), 2))
                .depositAmount(BigDecimal.valueOf(request.depositMinor(), 2))
                .currency(request.currency() == null ? "KES" : request.currency().toUpperCase(Locale.ROOT))
                .status(UnitStatus.AVAILABLE)
                .readyForListing(Boolean.TRUE.equals(request.readyForListing()))
                .archived(false)
                .build();
    }

    private PropertyResponse toResponse(Property property) {
        List<UnitResponse> unitResponses = property.getUnits() == null
                ? List.of()
                : property.getUnits().stream().map(this::toResponse).toList();
        return new PropertyResponse(
                property.getId(),
                property.getPropertyCode(),
                property.getName(),
                property.getLocation(),
                property.getLandlord().getId(),
                property.getAgent() == null ? null : property.getAgent().getId(),
                property.getCaretaker() == null ? null : property.getCaretaker().getId(),
                property.getApprovalMode(),
                property.getRoutineApprovalCapMinor(),
                property.getEmergencySpendCapMinor(),
                property.getEmergencyPhone(),
                unitResponses);
    }

    private UnitResponse toResponse(Unit unit) {
        return new UnitResponse(
                unit.getId(),
                unit.getProperty().getId(),
                unit.getUnitNumber(),
                unit.getUnitType(),
                unit.getRentMinor(),
                unit.getDepositMinor(),
                unit.getCurrency(),
                unit.getStatus(),
                unit.isReadyForListing(),
                unit.isArchived());
    }

    private String findDuplicateUnitNumber(List<UnitRequest> requests) {
        var seen = new HashSet<String>();
        for (var request : requests) {
            var normalized = request.unitNumber().trim().toUpperCase(Locale.ROOT);
            if (!seen.add(normalized)) {
                return normalized;
            }
        }
        return null;
    }

    public record UnitRequest(
            @NotBlank @Size(max = 40) String unitNumber,
            @NotNull UnitType unitType,
            @Positive @Max(MAX_MINOR_AMOUNT) long rentMinor,
            @PositiveOrZero @Max(MAX_MINOR_AMOUNT) long depositMinor,
            @Pattern(regexp = "^[A-Za-z]{3}$") String currency,
            Boolean readyForListing
    ) {
    }

    public record CreatePropertyRequest(
            @Size(max = 30) String propertyCode,
            @NotBlank @Size(max = 150) String name,
            @NotBlank @Size(max = 200) String location,
            @Size(max = 10000) String description,
            @Pattern(regexp = "^\\+[1-9]\\d{6,14}$") String emergencyPhone,
            UUID landlordId,
            UUID agentId,
            UUID caretakerId,
            Boolean listed,
            @NotEmpty List<@Valid UnitRequest> units,
            ApprovalMode approvalMode,
            @PositiveOrZero @Max(MAX_MINOR_AMOUNT) Long routineApprovalCapMinor,
            @PositiveOrZero @Max(MAX_MINOR_AMOUNT) Long emergencySpendCapMinor
    ) {
        @AssertTrue(message = "routineApprovalCapMinor is required for AGENCY_THRESHOLD")
        public boolean isRoutineApprovalCapValid() {
            return approvalMode != ApprovalMode.AGENCY_THRESHOLD || routineApprovalCapMinor != null;
        }
    }

    public record ListingRequest(@NotNull Boolean listed) {
    }

    public record ApprovalSettingsRequest(
            @NotNull ApprovalMode approvalMode,
            @PositiveOrZero @Max(MAX_MINOR_AMOUNT) Long routineApprovalCapMinor,
            @PositiveOrZero @Max(MAX_MINOR_AMOUNT) Long emergencySpendCapMinor) {
        @AssertTrue(message = "routineApprovalCapMinor is required for AGENCY_THRESHOLD")
        public boolean isRoutineApprovalCapValid() {
            return approvalMode != ApprovalMode.AGENCY_THRESHOLD || routineApprovalCapMinor != null;
        }
    }

    public record PropertyCodeRequest(@NotBlank @Size(max = 30) String propertyCode) {
    }

    public record StaffUpdateRequest(UUID agentId, UUID caretakerId,
                                     Boolean clearAgent, Boolean clearCaretaker,
                                     Boolean listed) {
    }

    public record PropertyResponse(
            UUID id,
            String propertyCode,
            String name,
            String location,
            UUID landlordId,
            UUID agentId,
            UUID caretakerId,
            ApprovalMode approvalMode,
            Long routineApprovalCapMinor,
            Long emergencySpendCapMinor,
            String emergencyPhone,
            List<UnitResponse> units
    ) {
    }

    public record UnitResponse(
            UUID id,
            UUID propertyId,
            String unitNumber,
            UnitType unitType,
            long rentMinor,
            long depositMinor,
            String currency,
            UnitStatus status,
            boolean readyForListing,
            boolean archived
    ) {
    }
}
