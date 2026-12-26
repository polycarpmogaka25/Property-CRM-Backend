package com.projectx.projectx1.dto.entity;

import module java.base;
import com.projectx.projectx1.dto.AuthProvider;
import com.projectx.projectx1.dto.UserRole;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.ZoneId;

import static com.projectx.projectx1.dto.AuthProvider.LOCAL;

/**
 * Represents a caretaker user assigned to oversee a single property under an employing landlord.
 */
@Entity
@Table(name = "caretakers")
@DiscriminatorValue("CARETAKER")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@SuperBuilder
@ToString(callSuper = true, exclude = "employer")
public class Caretaker extends User {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "landlord_id")
    private Landlord employer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "property_id", unique = true)
    private Property property;

    @Column(length = 150)
    private String assignedPropertyCode;

    @Column(name = "hire_date")
    private LocalDate hireDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private AuthProvider provider = LOCAL;

    @Override
    protected void onCreate() {
        setRole(UserRole.CARETAKER);
        if (hireDate == null) {
            hireDate = LocalDate.now(ZoneId.of("Africa/Nairobi"));
        }
        super.onCreate();
    }
}