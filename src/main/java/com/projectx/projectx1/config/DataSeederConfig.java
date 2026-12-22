package com.projectx.projectx1.config;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Admin;
import com.projectx.projectx1.dto.repo.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class DataSeederConfig {

    @Bean
    public CommandLineRunner seedDefaultAdmin(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${app.seed.admin.email:admin@projectx.test}") String adminEmail,
            @Value("${app.seed.admin.password:Admin@12345}") String adminPassword) {

        return _ -> {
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
        };
    }
}