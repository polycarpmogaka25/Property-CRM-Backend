package com.projectx.projectx1.dto.entity;

import com.projectx.projectx1.dto.ApprovalMode;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Represents a managed property with its landlord, assigned staff, approval policies, and units.
 */
@Entity
@Table(name = "properties", indexes = {
        @Index(name = "idx_property_code", columnList = "propertyCode", unique = true),
        @Index(name = "idx_property_location", columnList = "location")
})
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@SuperBuilder
@ToString(exclude = {"landlord", "agent", "caretaker", "units"})
public class Property {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 30)
    private String propertyCode;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 200)
    private String location;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(length = 20)
    private String emergencyPhone;

    @ElementCollection
    @CollectionTable(name = "property_amenities", joinColumns = @JoinColumn(name = "property_id"))
    @Column(name = "amenity", length = 80)
    @Builder.Default
    private List<String> amenities = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "property_photos", joinColumns = @JoinColumn(name = "property_id"))
    @Column(name = "photo_url", length = 500)
    @Builder.Default
    private List<String> photoUrls = new ArrayList<>();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "landlord_id", nullable = false)
    private Landlord landlord;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "agent_id")
    private Agent agent;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "caretaker_id")
    private Caretaker caretaker;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    @Builder.Default
    private ApprovalMode approvalMode = ApprovalMode.OWNER_DIRECT;

    private Long routineApprovalCapMinor;

    private Long emergencySpendCapMinor;

    @OneToMany(mappedBy = "property", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<Unit> units = new ArrayList<>();

    @Column(nullable = false)
    @Builder.Default
    private boolean listed = false;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (approvalMode == null) {
            approvalMode = ApprovalMode.OWNER_DIRECT;
        }
        this.createdAt = now;
        this.updatedAt = now;
    }

    public ApprovalMode getApprovalMode() {
        return approvalMode == null ? ApprovalMode.OWNER_DIRECT : approvalMode;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }
}