package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.StaffInvitation;

import com.projectx.projectx1.dto.entity.entity.StaffInvitation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface StaffInvitationRepository extends JpaRepository<StaffInvitation, UUID> {
    Optional<StaffInvitation> findByTokenHash(String tokenHash);
}