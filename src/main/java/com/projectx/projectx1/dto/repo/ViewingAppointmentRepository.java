package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.ViewingStatus;
import com.projectx.projectx1.dto.entity.ViewingAppointment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Collection;
import java.util.UUID;
import java.time.Instant;

@Repository
public interface ViewingAppointmentRepository extends JpaRepository<ViewingAppointment, UUID> {

    @Query("""
        SELECT v FROM ViewingAppointment v
        WHERE v.tenant.id = :userId
           OR v.host.id = :userId
           OR v.property.landlord.id = :userId
        ORDER BY v.scheduledAt DESC
    """)
    List<ViewingAppointment> findAllVisibleToUser(@Param("userId") UUID userId);

    List<ViewingAppointment> findAllByPropertyIdAndStatus(UUID propertyId, ViewingStatus status);

    boolean existsByHostIdAndStatusInAndScheduledAtBetween(
            UUID hostId, Collection<ViewingStatus> statuses, Instant start, Instant end);
}