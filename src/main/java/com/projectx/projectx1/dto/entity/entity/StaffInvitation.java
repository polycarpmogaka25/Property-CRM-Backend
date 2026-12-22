package com.projectx.projectx1.dto.entity.entity;

import com.projectx.projectx1.dto.UserRole;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "staff_invitations")
@Getter
@Setter
@Builder @NoArgsConstructor
@AllArgsConstructor
public class StaffInvitation {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(nullable = false) private String email;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private UserRole role;
    @Column(nullable = false) private UUID propertyId;
    @Column(nullable = false) private long approvalLimitMinor;
    @Column(nullable = false) private boolean financialAuthority;
    @Column(nullable = false) private boolean canCompleteDeparture;
    @Column(nullable = false, unique = true, length = 64) private String tokenHash;
    @Column(nullable = false) private Instant expiresAt;
    @Column(nullable = false) private UUID invitedBy;
    @Column(nullable = false, length = 20) private String status; // PENDING, GRANTED, REVOKED, EXPIRED
}