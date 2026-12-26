package com.projectx.projectx1.dto.entity;

import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.UnitType;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Represents a rentable unit belonging to a property, tracking rent, deposit, listing readiness, and reservation status.
 */
@Entity
@Table(name = "units", uniqueConstraints = {
        @UniqueConstraint(name = "uk_property_unit_number", columnNames = {"property_id", "unitNumber"})
}, indexes = {
        @Index(name = "idx_unit_type_status", columnList = "unitType, status")
})
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@SuperBuilder
@ToString(exclude = {"property", "reservedByTenant"})
public class Unit {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "property_id", nullable = false)
    private Property property;

    @Column(nullable = false, length = 40)
    private String unitNumber; // e.g., B-12, C3

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UnitType unitType;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal monthlyRent;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal depositAmount;

    @Column(nullable = false, length = 3)
    @Builder.Default
    private String currency = "KES";

    @Column(nullable = false)
    @Builder.Default
    private boolean readyForListing = true;

    @Column(nullable = false)
    @Builder.Default
    private boolean archived = false;

    @Column(nullable = false)
    @Builder.Default
    private boolean moveInChargesCleared = false;

    private String activeLeaseRef;
    private Instant lastAvailabilityCheckAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private UnitStatus status = UnitStatus.AVAILABLE;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reserved_by_tenant_id")
    private Tenant reservedByTenant;

    private Instant reservedUntil;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    @Transient
    public long getRentMinor() {
        return monthlyRent.movePointRight(2).longValueExact();
    }

    public void setRentMinor(long rentMinor) {
        this.monthlyRent = BigDecimal.valueOf(rentMinor, 2);
    }

    @Transient
    public long getDepositMinor() {
        return depositAmount.movePointRight(2).longValueExact();
    }

    public void setDepositMinor(long depositMinor) {
        this.depositAmount = BigDecimal.valueOf(depositMinor, 2);
    }

    @Transient
    public UUID getReservedByTenantId() {
        return reservedByTenant == null ? null : reservedByTenant.getId();
    }

    public void setReservedByTenantId(UUID tenantId) {
        this.reservedByTenant = tenantId == null ? null : Tenant.builder().id(tenantId).build();
    }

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