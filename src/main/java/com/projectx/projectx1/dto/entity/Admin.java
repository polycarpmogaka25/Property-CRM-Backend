package com.projectx.projectx1.dto.entity;

import com.projectx.projectx1.dto.UserRole;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.*;
import lombok.experimental.SuperBuilder;

/**
 * Represents a system administrator user with optional super-admin privileges and department metadata.
 */
@Entity
@Table(name = "admins")
@DiscriminatorValue("ADMIN")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@SuperBuilder
@ToString(callSuper = true)
public class Admin extends User {

    @Builder.Default
    @Column(nullable = false)
    private boolean superAdmin = false;

    @Column(length = 80)
    private String department;

    @Override
    protected void onCreate() {
        setRole(UserRole.ADMIN);
        super.onCreate();
    }
}