package com.projectx.projectx1.dto.entity.entity;

import com.projectx.projectx1.dto.AuthProvider;
import com.projectx.projectx1.dto.UserRole;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import static com.projectx.projectx1.dto.AuthProvider.LOCAL;

@Entity
@Table(name = "landlords")
@DiscriminatorValue("LANDLORD")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@SuperBuilder
@ToString(callSuper = true)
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
    @PrePersist
    protected void onCreate() {
        setRole(UserRole.LANDLORD);
        super.onCreate();
    }
}