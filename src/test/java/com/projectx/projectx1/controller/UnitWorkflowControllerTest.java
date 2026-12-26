package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.repo.ListingVersionRepository;
import com.projectx.projectx1.dto.repo.UnitHoldRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

/**
 * Unit tests for available-unit filtering in {@link UnitWorkflowController}.
 */
class UnitWorkflowControllerTest {

    @Test
    void availableSearchFiltersArchivedAndUnavailableUnits() {
        UnitRepository units = mock(UnitRepository.class);
        UnitWorkflowController controller = new UnitWorkflowController(
                units, mock(UnitHoldRepository.class), mock(ListingVersionRepository.class),
                mock(AuthorityService.class), mock(AuditService.class));

        Property property = Property.builder().id(UUID.randomUUID()).name("Westlands").build();
        Unit available = Unit.builder()
                .id(UUID.randomUUID())
                .property(property)
                .unitNumber("A-101")
                .status(UnitStatus.AVAILABLE)
                .readyForListing(true)
                .archived(false)
                .monthlyRent(BigDecimal.valueOf(250.00))
                .depositAmount(BigDecimal.valueOf(250.00))
                .build();
        Unit occupied = Unit.builder()
                .id(UUID.randomUUID())
                .property(property)
                .unitNumber("A-102")
                .status(UnitStatus.OCCUPIED)
                .readyForListing(true)
                .archived(false)
                .monthlyRent(BigDecimal.valueOf(250.00))
                .depositAmount(BigDecimal.valueOf(250.00))
                .build();
        when(units.findAll()).thenReturn(List.of(available, occupied));

        var response = controller.searchAvailable("West", 30_000L);

        assertEquals(200, response.getStatusCode().value());
        var body = (List<?>) response.getBody();
        assertEquals(1, body.size());
    }

    @Test
    void maxRentFilterExcludesExpensiveUnits() {
        UnitRepository units = mock(UnitRepository.class);
        UnitWorkflowController controller = new UnitWorkflowController(
                units, mock(UnitHoldRepository.class), mock(ListingVersionRepository.class),
                mock(AuthorityService.class), mock(AuditService.class));
        Property property = Property.builder().id(UUID.randomUUID()).name("Westlands").build();
        Unit expensive = Unit.builder()
                .id(UUID.randomUUID())
                .property(property)
                .unitNumber("A-201")
                .status(UnitStatus.AVAILABLE)
                .readyForListing(true)
                .archived(false)
                .monthlyRent(BigDecimal.valueOf(500.00))
                .depositAmount(BigDecimal.valueOf(500.00))
                .build();
        when(units.findAll()).thenReturn(List.of(expensive));

        var response = controller.searchAvailable(null, 30_000L);

        assertEquals(0, ((List<?>) response.getBody()).size());
    }
}
