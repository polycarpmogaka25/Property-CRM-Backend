package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.StaffInvitation;

interface StaffInvitationRepository extends JpaRepository<StaffInvitation, UUID> {
    Optional<StaffInvitation> findByTokenHash(String tokenHash);
}