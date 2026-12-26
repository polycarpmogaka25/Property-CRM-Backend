package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.ViewingStatus;
import com.projectx.projectx1.dto.entity.ViewingAppointment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for querying and persisting ViewingAppointment entities.
 */
@Repository
public interface ViewingAppointmentRepository extends JpaRepository<ViewingAppointment, UUID> {

    List<ViewingAppointment> findByStatusAndConfirmationDeadlineBefore(
            ViewingStatus status, Instant confirmationDeadline);

    @Query("""
                SELECT v FROM ViewingAppointment v
                WHERE v.tenant.id = :userId
                   OR v.host.id = :userId
                   OR v.property.landlord.id = :userId
                   OR v.property.agent.id = :userId
                   OR v.property.caretaker.id = :userId
                ORDER BY v.scheduledAt DESC
            """)
    List<ViewingAppointment> findAllVisibleToUser(@Param("userId") UUID userId);


    boolean existsByHostIdAndStatusInAndScheduledAtBetween(
            UUID hostId, Collection<ViewingStatus> statuses, Instant start, Instant end);

    boolean existsByPropertyIdAndStatusIn(UUID propertyId, Collection<ViewingStatus> statuses);

    boolean existsByHostIdAndStatusIn(UUID hostId, Collection<ViewingStatus> statuses);

    boolean existsByPropertyAgentIdAndStatusIn(UUID agentId, Collection<ViewingStatus> statuses);

    boolean existsByPropertyCaretakerIdAndStatusIn(UUID caretakerId, Collection<ViewingStatus> statuses);
}