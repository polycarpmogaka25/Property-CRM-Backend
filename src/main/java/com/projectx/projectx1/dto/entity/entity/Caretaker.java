package com.projectx.projectx1.dto.entity.entity;

import module java.base;
import com.projectx.projectx1.dto.AuthProvider;
import com.projectx.projectx1.dto.UserRole;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import static com.projectx.projectx1.dto.AuthProvider.LOCAL;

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

    @Column(length = 150)
    private String assignedPropertyCode;

    private LocalDate hireDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private AuthProvider provider = LOCAL;

    @Override
    protected void onCreate() {
        setRole(UserRole.CARETAKER);
        super.onCreate();
    }
}