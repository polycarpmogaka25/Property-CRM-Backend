package com.projectx.projectx1.dto.entity.entity;

import module java.base;
import com.projectx.projectx1.dto.UserRole;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.*;
import lombok.experimental.SuperBuilder;

@Entity
@Table(name = "tenants")
@DiscriminatorValue("TENANT")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@SuperBuilder
@ToString(callSuper = true)
public class Tenant extends User {

    @Column(length = 40)
    private String unitNumber;

    @Column(length = 50)
    private String nationalIdNumber;

    @Column(length = 120)
    private String emergencyContact;

    private LocalDate leaseStartDate;
    private LocalDate leaseEndDate;

    @Override
    protected void onCreate() {
        setRole(UserRole.TENANT);
        super.onCreate();
    }
}