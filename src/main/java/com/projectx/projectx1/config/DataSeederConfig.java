package com.projectx.projectx1.config;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Admin;
import com.projectx.projectx1.dto.entity.Agent;
import com.projectx.projectx1.dto.entity.Caretaker;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.repo.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

@Configuration
public class DataSeederConfig {

    @Bean
    public CommandLineRunner seedDefaultAdmin(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JdbcTemplate jdbcTemplate,
            @Value("${app.seed.admin.email:admin@projectx.test}") String adminEmail,
            @Value("${app.seed.admin.password:Admin@12345}") String adminPassword) {

        return _ -> {
            try {
                List<String> checks = jdbcTemplate.queryForList(
                        "SELECT constraint_name FROM information_schema.table_constraints " +
                                "WHERE table_schema = DATABASE() AND table_name = 'users' AND constraint_type = 'CHECK'",
                        String.class);
                for (String check : checks) {
                    jdbcTemplate.execute("ALTER TABLE users DROP CHECK `" + check.replace("`", "") + "`");
                }
            } catch (Exception ignored) {
                // H2/test databases may not expose MySQL information_schema constraints.
            }
            try {
                jdbcTemplate.execute("ALTER TABLE users MODIFY COLUMN role VARCHAR(20)");
            } catch (Exception ignored) {
                // H2/test databases may use DDL syntax that differs from MySQL.
            }
            if (!userRepository.existsByEmailIgnoreCase(adminEmail)) {
                var admin = Admin.builder()
                        .email(adminEmail)
                        .passwordHash(passwordEncoder.encode(adminPassword))
                        .fullName("System Administrator")
                        .phoneNumber("+254700000000")
                        .role(UserRole.ADMIN)
                        .superAdmin(true)
                        .department("System")
                        .enabled(true)
                        .build();

                userRepository.save(admin);
                System.out.println("Seeded default ADMIN user: " + adminEmail);
            }

            seedStaffUser(userRepository, passwordEncoder,
                    "landlord@projectx.test", "+254700000003", "Landlord User", UserRole.LANDLORD);
            seedStaffUser(userRepository, passwordEncoder,
                    "admin2@projectx.test", "+254700000002", "Second Administrator", UserRole.ADMIN);
            seedStaffUser(userRepository, passwordEncoder,
                    "agent@projectx.test", "+254700000004", "Property Agent", UserRole.AGENT);
            seedStaffUser(userRepository, passwordEncoder,
                    "caretaker@projectx.test", "+254700000005", "Property Caretaker", UserRole.CARETAKER);
        };
    }

    private void seedStaffUser(UserRepository userRepository, PasswordEncoder passwordEncoder,
                               String email, String phone, String fullName, UserRole role) {
        if (userRepository.existsByEmailIgnoreCase(email)) {
            return;
        }
        var passwordHash = passwordEncoder.encode("StrongP@ss1234!");
        var user = switch (role) {
            case LANDLORD -> Landlord.builder()
                    .email(email).passwordHash(passwordHash).fullName(fullName).phoneNumber(phone)
                    .role(UserRole.LANDLORD).enabled(true).build();
            case ADMIN -> Admin.builder()
                    .email(email).passwordHash(passwordHash).fullName(fullName).phoneNumber(phone)
                    .role(UserRole.ADMIN).superAdmin(false).department("Property Operations").enabled(true).build();
            case AGENT -> Agent.builder()
                    .email(email).passwordHash(passwordHash).fullName(fullName).phoneNumber(phone)
                    .role(UserRole.AGENT).enabled(true).build();
            case CARETAKER -> Caretaker.builder()
                    .email(email).passwordHash(passwordHash).fullName(fullName).phoneNumber(phone)
                    .role(UserRole.CARETAKER).enabled(true).build();
            default -> throw new IllegalArgumentException("Unsupported seeded staff role: " + role);
        };
        userRepository.save(user);
    }
}