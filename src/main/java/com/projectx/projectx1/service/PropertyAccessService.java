package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.repo.PaymentRepository;
import com.projectx.projectx1.dto.repo.PropertyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component("propertyAccess")
@RequiredArgsConstructor
public class PropertyAccessService {

    private final PropertyRepository propertyRepository;
    private final PaymentRepository paymentRepository;

    /**
     * Checks if the authenticated user is ADMIN, or is the Landlord,
     * assigned Agent, or assigned Caretaker of the given property.
     */
    public boolean canAccessProperty(Authentication authentication, UUID propertyId) {
        if (hasRole(authentication)) {
            return true;
        }
        UUID userId = extractUserId(authentication);
        if (userId == null) {
            return false;
        }

        return propertyRepository.findById(propertyId)
                .map(property ->
                        isSameUser(property.getLandlord(), userId) ||
                        isSameUser(property.getAgent().getLandlord(), userId) ||
                        isSameUser(property.getCaretaker().getEmployer(), userId)
                )
                .orElse(false);
    }

    /**
     * Strictly for actions only the property's owner (Landlord) or ADMIN can do
     * (e.g., assigning/removing Agents or Caretakers, deleting the property).
     */
    public boolean isLandlordOfProperty(Authentication authentication, UUID propertyId) {
        if (hasRole(authentication)) {
            return true;
        }
        UUID userId = extractUserId(authentication);
        if (userId == null) {
            return false;
        }

        return propertyRepository.findById(propertyId)
                .map(property -> isSameUser(property.getLandlord(), userId))
                .orElse(false);
    }

    /**
     * Shared visibility rule for Story 4:
     * Only the Tenant who paid, the assigned Agent, the Landlord, or ADMIN can view a payment.
     */
    public boolean canViewPayment(Authentication authentication, UUID paymentId) {
        if (hasRole(authentication)) {
            return true;
        }
        UUID userId = extractUserId(authentication);
        if (userId == null) {
            return false;
        }

        return paymentRepository.findById(paymentId)
                .map(payment -> {
                    var property = payment.getUnit().getProperty();
                    return isSameUser(property.getAgent().getLandlord(), userId) ||
                           isSameUser(property.getLandlord(), userId);
                })
                .orElse(false);
    }

    private UUID extractUserId(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
            return UUID.fromString(jwt.getSubject());
        }
        return null;
    }

    private boolean hasRole(Authentication auth) {
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private boolean isSameUser(Landlord user, UUID userId) {
        return user != null && userId.equals(user.getId());
    }
}