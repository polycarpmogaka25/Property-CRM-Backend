package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.UnitType;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.repo.PropertyRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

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

    public record UnitRequest(
            @NotBlank @Size(max = 40) String unitNumber,
            @NotNull UnitType unitType,
            @Positive @Max(MAX_MINOR_AMOUNT) long rentMinor,
            @PositiveOrZero @Max(MAX_MINOR_AMOUNT) long depositMinor,
            @Pattern(regexp = "^[A-Za-z]{3}$") String currency,
            Boolean readyForListing
    ) {}

    public record CreatePropertyRequest(
            @Size(max = 30) String propertyCode,
            @NotBlank @Size(max = 150) String name,
            @NotBlank @Size(max = 200) String location,
            @Size(max = 10000) String description,
            @Pattern(regexp = "^\\+[1-9]\\d{6,14}$") String emergencyPhone,
            UUID landlordId,
            @NotEmpty List<@Valid UnitRequest> units
    ) {}

    public record PropertyResponse(
            UUID id,
            String propertyCode,
            String name,
            String location,
            UUID landlordId,
            UUID agentId,
            UUID caretakerId,
            String emergencyPhone,
            List<UnitResponse> units
    ) {}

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
    ) {}

    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PostMapping
    public ResponseEntity<?> createProperty(
            @Valid @RequestBody CreatePropertyRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        UUID actorId = authority.userId(jwt);
        UserRole actorRole = authority.role(jwt);

        UUID landlordId = actorRole == UserRole.LANDLORD ? actorId : request.landlordId();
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

        Property property = Property.builder()
                .propertyCode(propertyCode)
                .name(request.name().trim())
                .location(request.location().trim())
                .description(request.description())
                .emergencyPhone(request.emergencyPhone())
                .landlord(landlord)
                .units(new ArrayList<>())
                .build();
        for (UnitRequest unitRequest : request.units()) {
            property.getUnits().add(toUnit(property, unitRequest));
        }

        Property saved = properties.saveAndFlush(property);
        audit.record("PROPERTY", saved.getId(), "NEW", "CREATED", actorId, actorRole,
                saved.getId(), "Created property with " + saved.getUnits().size() + " units", 0L);
        for (Unit unit : saved.getUnits()) {
            audit.record("UNIT", unit.getId(), "NEW", "AVAILABLE", actorId, actorRole,
                    saved.getId(), "Created with property", unit.getVersion());
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(saved));
    }

    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD', 'AGENT')")
    @Transactional
    @PostMapping("/{propertyId}/units")
    public ResponseEntity<?> createUnit(
            @PathVariable UUID propertyId,
            @Valid @RequestBody UnitRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        UUID actorId = authority.userId(jwt);
        UserRole actorRole = authority.role(jwt);
        Property property = properties.findById(propertyId).orElse(null);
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
    public ResponseEntity<?> getUnits(
            @PathVariable UUID propertyId,
            @AuthenticationPrincipal Jwt jwt) {
        UUID actorId = authority.userId(jwt);
        UserRole actorRole = authority.role(jwt);
        Property property = properties.findById(propertyId).orElse(null);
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
        Unit unit = Unit.builder()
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
        return unit;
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
        Set<String> seen = new HashSet<>();
        for (UnitRequest request : requests) {
            String normalized = request.unitNumber().trim().toUpperCase(Locale.ROOT);
            if (!seen.add(normalized)) {
                return normalized;
            }
        }
        return null;
    }
}
