package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.ApprovalMode;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.entity.StaffAssignment;
import com.projectx.projectx1.dto.repo.StaffAssignmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Centralizes JWT claim extraction, property-scoped access checks, and segregation-of-duties approval rules.
 */
@Service("authorityService")
@RequiredArgsConstructor
public class AuthorityService {

    private final StaffAssignmentRepository assignments;

    public UUID userId(Jwt jwt) {
        return UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
    }

    public UserRole role(Jwt jwt) {
        return UserRole.valueOf(jwt.getClaimAsStringList("roles").getFirst());
    }

    public boolean isAdmin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    public boolean hasPropertyAccess(UUID actorId, UserRole role, Property property) {
        if (role == UserRole.ADMIN) return true;
        if (property.getLandlord() != null && property.getLandlord().getId().equals(actorId)) return true;
        if (property.getAgent() != null && property.getAgent().getId().equals(actorId)) return true;
        if (property.getCaretaker() != null && property.getCaretaker().getId().equals(actorId)) return true;
        return hasActiveAssignment(actorId, property.getId());
    }

    public boolean canApproveViewing(UUID actorId, UserRole role, Property property) {
        return switch (role) {
            case ADMIN -> true;
            case LANDLORD -> property.getLandlord() != null
                    && property.getLandlord().getId().equals(actorId);
            case AGENT -> property.getAgent() != null
                    && property.getAgent().getId().equals(actorId);
            case CARETAKER -> property.getCaretaker() != null
                    && property.getCaretaker().getId().equals(actorId);
            case TENANT -> false;
        };
    }

    public boolean hasActiveAssignment(UUID actorId, UUID propertyId) {
        return assignments.findFirstByUserIdAndPropertyIdAndActiveTrue(actorId, propertyId)
                .filter(a -> a.getExpiresAt().isAfter(Instant.now()))
                .isPresent();
    }

    /**
     * Requires scope + financial authority + amount ceiling + actor != initiator (no self-approval).
     */
    public boolean canApproveAmount(UUID actorId, UserRole role, Property property,
                                    long amountMinor, UUID initiatorId) {
        if (actorId.equals(initiatorId)) return false; // Segregation of duties
        boolean owner = property.getLandlord() != null && property.getLandlord().getId().equals(actorId);
        var mode = property.getApprovalMode();
        var cap = property.getRoutineApprovalCapMinor();
        if (owner) return true;
        if (mode == ApprovalMode.AGENCY_THRESHOLD && cap != null && amountMinor <= cap) {
            if (role == UserRole.ADMIN) return true;
            if (role == UserRole.AGENT && property.getAgent() != null
                    && property.getAgent().getId().equals(actorId)) return true;
        }
        if (role == UserRole.ADMIN && mode == ApprovalMode.OWNER_DIRECT) return true;
        return assignments.findFirstByUserIdAndPropertyIdAndActiveTrue(actorId, property.getId())
                .filter(a -> a.getExpiresAt().isAfter(Instant.now()))
                .filter(StaffAssignment::isFinancialAuthority)
                .filter(a -> a.getApprovalLimitMinor() >= amountMinor)
                .isPresent();
    }

    public boolean canCompleteDeparture(UUID actorId, UserRole role, Property property) {
        if (role == UserRole.ADMIN) return true;
        if (property.getLandlord() != null && property.getLandlord().getId().equals(actorId)) return true;
        return assignments.findFirstByUserIdAndPropertyIdAndActiveTrue(actorId, property.getId())
                .filter(a -> a.getExpiresAt().isAfter(Instant.now()))
                .filter(StaffAssignment::isCanCompleteDeparture)
                .isPresent()
                || (role == UserRole.ADMIN && hasActiveAssignment(actorId, property.getId()));
    }

    public boolean canActIndependently(UUID actorId, UUID originalActorId, Property property) {
        return canActIndependently(actorId, null, originalActorId, property);
    }

    public boolean canActIndependently(UUID actorId, UserRole role, UUID originalActorId, Property property) {
        if (actorId.equals(originalActorId))
            return false;
        if (role == UserRole.ADMIN) return true;
        if (property.getLandlord() != null && property.getLandlord().getId().equals(actorId)) return true;
        return hasActiveAssignment(actorId, property.getId());
    }
}