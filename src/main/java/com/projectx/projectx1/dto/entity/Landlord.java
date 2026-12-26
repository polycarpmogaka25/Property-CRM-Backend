package com.projectx.projectx1.dto.entity;

import com.projectx.projectx1.dto.AuthProvider;
import com.projectx.projectx1.dto.UserRole;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import static com.projectx.projectx1.dto.AuthProvider.LOCAL;

/**
 * Represents a landlord user who owns properties and holds company, tax PIN, and payout account details.
 */
@Entity
@Table(name = "landlords")
@DiscriminatorValue("LANDLORD")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@SuperBuilder
@ToString(callSuper = true, exclude = {"taxPin", "payoutAccount"})
public class Landlord extends User {

    @Column(length = 120)
    private String companyName;

    @Column(length = 60)
    private String taxPin;

    @Column(length = 100)
    private String payoutAccount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private AuthProvider provider = LOCAL;

    @Override
    protected void onCreate() {
        setRole(UserRole.LANDLORD);
        normalizeProfile();
        super.onCreate();
    }

    @PreUpdate
    protected void normalizeProfile() {
        taxPin = taxPin == null || taxPin.isBlank() ? null : taxPin.trim().toUpperCase(java.util.Locale.ROOT);
        payoutAccount = payoutAccount == null || payoutAccount.isBlank() ? null : payoutAccount.trim();
        companyName = companyName == null || companyName.isBlank() ? null : companyName.trim();
    }

    @Transient
    public String getDisplayName() {
        return companyName == null || companyName.isBlank() ? getFullName() : companyName;
    }
}