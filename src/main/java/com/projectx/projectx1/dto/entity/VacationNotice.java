package com.projectx.projectx1.dto.entity;

import com.projectx.projectx1.dto.DepositRefundStatus;
import com.projectx.projectx1.dto.VacationNoticeStatus;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "vacation_notices", indexes = {
        @Index(name = "idx_vacation_move_out_date", columnList = "intendedMoveOutDate"),
        @Index(name = "idx_vacation_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@SuperBuilder
@ToString(exclude = {"unit", "tenant"})
public class VacationNotice {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "unit_id", nullable = false)
    private Unit unit;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @Column(nullable = false)
    private LocalDate intendedMoveOutDate;

    @Column(nullable = false)
    @Builder.Default
    private boolean shortNotice = false; // Flagged if less than standard 30-day notice

    @Column(columnDefinition = "TEXT")
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 25)
    @Builder.Default
    private VacationNoticeStatus status = VacationNoticeStatus.SUBMITTED;

    @Column(columnDefinition = "TEXT")
    private String inspectionNotes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private DepositRefundStatus depositRefundStatus = DepositRefundStatus.PENDING;

    @Column(precision = 12, scale = 2)
    private BigDecimal depositRefundAmount;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }
}