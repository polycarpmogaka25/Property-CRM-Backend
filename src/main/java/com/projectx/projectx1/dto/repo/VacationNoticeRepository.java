package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.VacationNoticeStatus;
import com.projectx.projectx1.dto.entity.VacationNotice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface VacationNoticeRepository extends JpaRepository<VacationNotice, UUID> {

    @Query("""
        SELECT vn FROM VacationNotice vn
        WHERE vn.tenant.id = :userId
           OR vn.unit.property.caretaker.id = :userId
           OR vn.unit.property.agent.id = :userId
           OR vn.unit.property.landlord.id = :userId
        ORDER BY vn.intendedMoveOutDate ASC
    """)
    List<VacationNotice> findAllVisibleToUser(@Param("userId") UUID userId);

    boolean existsByUnitIdAndStatusIn(UUID unitId, List<VacationNoticeStatus> statuses);
}