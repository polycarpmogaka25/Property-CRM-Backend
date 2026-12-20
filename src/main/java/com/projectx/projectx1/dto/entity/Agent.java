package com.projectx.projectx1.dto.entity;

import com.projectx.projectx1.dto.AuthProvider;
import com.projectx.projectx1.dto.UserRole;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;

import static com.projectx.projectx1.dto.AuthProvider.LOCAL;

@Entity
@Table(name = "agents")
@DiscriminatorValue("AGENT")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@SuperBuilder
@ToString(callSuper = true, exclude = "landlord")
public class Agent extends User {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "landlord_id")
    private Landlord landlord;

    @Column(length = 120)
    private String agencyName;

    @Column(length = 60)
    private String licenseNumber;

    @Column(precision = 5, scale = 2)
    private BigDecimal commissionRate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private AuthProvider provider = LOCAL;

    @Override
    protected void onCreate() {
        setRole(UserRole.AGENT);
        super.onCreate();
    }
}