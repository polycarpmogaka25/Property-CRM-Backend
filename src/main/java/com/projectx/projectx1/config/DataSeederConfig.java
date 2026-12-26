package com.projectx.projectx1.config;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Admin;
import com.projectx.projectx1.dto.entity.Agent;
import com.projectx.projectx1.dto.entity.Caretaker;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Tenant;
import com.projectx.projectx1.dto.repo.PropertyRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.HashSet;

@Configuration
public class DataSeederConfig {

    private static final Logger LOG = LoggerFactory.getLogger(DataSeederConfig.class);

    @Bean
    public CommandLineRunner seedDefaultAdmin(
            UserRepository userRepository,
            PropertyRepository propertyRepository,
            PasswordEncoder passwordEncoder,
            JdbcTemplate jdbcTemplate,
            TransactionTemplate transactionTemplate,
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
            backfillLegacyPropertyStaff(transactionTemplate, userRepository, propertyRepository);
            backfillLegacyTenantIds(jdbcTemplate);
            normalizeAndIndexAgentLicenses(jdbcTemplate);
            backfillV2WorkflowColumns(jdbcTemplate);
            warnAboutLegacyLandlordProfiles(jdbcTemplate);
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
                    "company-landlord@projectx.test", "+254700000006", "Company Landlord", UserRole.LANDLORD);
            seedStaffUser(userRepository, passwordEncoder,
                    "admin2@projectx.test", "+254700000002", "Second Administrator", UserRole.ADMIN);
            seedStaffUser(userRepository, passwordEncoder,
                    "agent@projectx.test", "+254700000004", "Property Agent", UserRole.AGENT);
            seedStaffUser(userRepository, passwordEncoder,
                    "caretaker@projectx.test", "+254700000005", "Property Caretaker", UserRole.CARETAKER);
            seedSampleProperty(userRepository, propertyRepository);
            seedSampleTenant(userRepository, passwordEncoder);
        };
    }

    private void seedStaffUser(UserRepository userRepository, PasswordEncoder passwordEncoder,
                               String email, String phone, String fullName, UserRole role) {
        var existing = userRepository.findByEmailIgnoreCase(email);
        if (existing.isPresent()) {
            if (existing.get() instanceof Landlord landlord) {
                landlord.setTaxPin("A000000001A");
                landlord.setPayoutAccount("SEED-LANDLORD-" + landlord.getId());
                if (email.startsWith("company-")) landlord.setCompanyName("Project X Estates");
                userRepository.save(landlord);
            }
            if (existing.get() instanceof Agent agent) {
                agent.setAgencyName("Project X Property Agency");
                agent.setCommissionRate(java.math.BigDecimal.valueOf(5));
                if (agent.getLicenseNumber() == null || agent.getLicenseNumber().isBlank()) {
                    agent.setLicenseNumber(seedLicense(email));
                }
                userRepository.save(agent);
            }
            return;
        }
        var passwordHash = passwordEncoder.encode("StrongP@ss1234!");
        var user = switch (role) {
            case LANDLORD -> Landlord.builder()
                    .email(email).passwordHash(passwordHash).fullName(fullName).phoneNumber(phone)
                    .role(UserRole.LANDLORD)
                    .taxPin("A000000001A")
                    .payoutAccount("SEED-LANDLORD-" + email)
                    .companyName(email.startsWith("company-") ? "Project X Estates" : null)
                    .enabled(true).build();
            case ADMIN -> Admin.builder()
                    .email(email).passwordHash(passwordHash).fullName(fullName).phoneNumber(phone)
                    .role(UserRole.ADMIN).superAdmin(false).department("Property Operations").enabled(true).build();
            case AGENT -> Agent.builder()
                    .email(email).passwordHash(passwordHash).fullName(fullName).phoneNumber(phone)
                    .agencyName("Project X Property Agency")
                    .licenseNumber(seedLicense(email))
                    .commissionRate(java.math.BigDecimal.valueOf(5))
                    .role(UserRole.AGENT).enabled(true).build();
            case CARETAKER -> Caretaker.builder()
                    .email(email).passwordHash(passwordHash).fullName(fullName).phoneNumber(phone)
                    .role(UserRole.CARETAKER).enabled(true).build();
            default -> throw new IllegalArgumentException("Unsupported seeded staff role: " + role);
        };
        userRepository.save(user);
    }

    private void backfillLegacyPropertyStaff(TransactionTemplate transactionTemplate,
                                             UserRepository userRepository,
                                             PropertyRepository propertyRepository) {
        transactionTemplate.executeWithoutResult(_ -> {
            userRepository.findAll().stream()
                .filter(Agent.class::isInstance)
                .map(Agent.class::cast)
                .filter(agent -> agent.getAgencyName() == null || agent.getAgencyName().isBlank()
                        || agent.getLicenseNumber() == null || agent.getLicenseNumber().isBlank()
                        || agent.getCommissionRate() == null)
                .forEach(agent -> {
                    if (agent.getAgencyName() == null || agent.getAgencyName().isBlank()) {
                        agent.setAgencyName("Independent Agency");
                    }
                    if (agent.getLicenseNumber() == null || agent.getLicenseNumber().isBlank()) {
                        agent.setLicenseNumber(seedLicense(agent.getEmail()));
                    }
                    if (agent.getCommissionRate() == null) {
                        agent.setCommissionRate(java.math.BigDecimal.ZERO);
                    }
                    userRepository.save(agent);
                });
            var assignedCaretakers = new HashSet<java.util.UUID>();
            for (var property : propertyRepository.findAll().stream()
                    .sorted(java.util.Comparator.comparing(Property::getId)).toList()) {
                if (property.isListed() && (property.getAgent() == null || property.getCaretaker() == null)) {
                    property.setListed(false);
                }
                var caretaker = property.getCaretaker();
                if (caretaker != null) {
                    if (assignedCaretakers.add(caretaker.getId())) {
                        caretaker.setProperty(property);
                        caretaker.setAssignedPropertyCode(property.getPropertyCode());
                        userRepository.save(caretaker);
                    } else {
                        property.setCaretaker(null);
                        property.setListed(false);
                    }
                }

                propertyRepository.save(property);
            }
        });
    }

    private String seedLicense(String email) {
        var license = "LEGACY-" + email.replaceAll("[^A-Za-z0-9]", "-").toUpperCase(java.util.Locale.ROOT);
        return license.length() <= 60 ? license : license.substring(0, 60);
    }

    private void backfillLegacyTenantIds(JdbcTemplate jdbcTemplate) {
        var dataSource = jdbcTemplate.getDataSource();
        if (dataSource == null) return;
        try (var connection = dataSource.getConnection()) {
            var metadata = connection.getMetaData();
            var catalog = connection.getCatalog();
            var columns = metadata.getColumns(catalog, null, "tenants", "national_id_number");
            var legacyColumnExists = columns.next();
            columns.close();
            if (!legacyColumnExists) {
                columns = metadata.getColumns(catalog, null, "TENANTS", "NATIONAL_ID_NUMBER");
                legacyColumnExists = columns.next();
                columns.close();
            }
            if (!legacyColumnExists) return;

            var legacyRows = jdbcTemplate.query(
                    "SELECT id, national_id_number FROM tenants WHERE national_id_number IS NOT NULL AND TRIM(national_id_number) <> ''",
                    (result, _) -> Map.entry(result.getObject("id"), normalizeId(result.getString("national_id_number"))));
            var rows = legacyRows.stream().filter(row -> !row.getValue().isBlank()).toList();
            var occurrences = new LinkedHashMap<String, List<Object>>();
            for (var row : rows) occurrences.computeIfAbsent(row.getValue(), _ -> new ArrayList<>()).add(row.getKey());
            var skippedDuplicates = 0;
            for (var entry : occurrences.entrySet()) {
                if (entry.getValue().size() != 1) {
                    skippedDuplicates += entry.getValue().size();
                    continue;
                }
                var id = entry.getValue().getFirst();
                var exists = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM tenants WHERE id_number = ? AND id <> ?",
                        Integer.class, entry.getKey(), id);
                if (exists == null || exists == 0) {
                    jdbcTemplate.update("UPDATE tenants SET id_number = ? WHERE id = ? AND id_number IS NULL",
                            entry.getKey(), id);
                }
            }
            if (skippedDuplicates > 0) {
                LOG.warn("Skipped {} legacy tenant ID values that normalize to duplicates; those profiles need manual review.",
                        skippedDuplicates);
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Unable to inspect legacy tenant ID columns.", ex);
        }
    }

    private String normalizeId(String value) {
        return value.trim().replaceAll("\\s+", "").toUpperCase(java.util.Locale.ROOT);
    }

    private void normalizeAndIndexAgentLicenses(JdbcTemplate jdbcTemplate) {
        try {
            jdbcTemplate.update(
                    "UPDATE agents SET license_number = NULL WHERE license_number IS NOT NULL AND TRIM(license_number) = ''");
            var licenses = jdbcTemplate.query(
                    "SELECT id, license_number FROM agents WHERE license_number IS NOT NULL AND TRIM(license_number) <> ''",
                    (result, _) -> Map.entry(result.getObject("id"),
                            result.getString("license_number").trim().toUpperCase(java.util.Locale.ROOT)));
            var grouped = new LinkedHashMap<String, List<Object>>();
            for (var license : licenses) grouped.computeIfAbsent(license.getValue(), _ -> new ArrayList<>()).add(license.getKey());
            var duplicateCount = 0;
            for (var entry : grouped.entrySet()) {
                var ids = entry.getValue().stream().sorted(java.util.Comparator.comparing(Object::toString)).toList();
                if (ids.size() > 1) {
                    duplicateCount += ids.size();
                    continue;
                }
                jdbcTemplate.update("UPDATE agents SET license_number = ? WHERE id = ?", entry.getKey(), ids.getFirst());
            }
            if (duplicateCount > 0) {
                LOG.warn("Found {} legacy agent license values with normalized duplicates; preserved them and deferred the unique index.",
                        duplicateCount);
                return;
            }

            var dataSource = jdbcTemplate.getDataSource();
            if (dataSource == null) return;
            var connection = dataSource.getConnection();
            try (connection) {
                var indexes = connection.getMetaData().getIndexInfo(
                        connection.getCatalog(), null, "agents", true, false);
                var uniqueIndexExists = false;
                while (indexes.next()) {
                    if ("idx_agent_license_unique".equalsIgnoreCase(indexes.getString("INDEX_NAME"))) {
                        uniqueIndexExists = true;
                        break;
                    }
                }
                indexes.close();
                if (!uniqueIndexExists) {
                    jdbcTemplate.execute("CREATE UNIQUE INDEX idx_agent_license_unique ON agents (license_number)");
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Unable to migrate agent license uniqueness.", ex);
        }
    }

    private void warnAboutLegacyLandlordProfiles(JdbcTemplate jdbcTemplate) {
        var missing = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM landlords WHERE tax_pin IS NULL OR TRIM(tax_pin) = '' " +
                        "OR payout_account IS NULL OR TRIM(payout_account) = ''",
                Integer.class);
        if (missing != null && missing > 0) {
            LOG.warn("{} existing landlord profiles lack tax or payout details; updates will require valid values.",
                    missing);
        }
    }

    private void backfillV2WorkflowColumns(JdbcTemplate jdbcTemplate) {
        jdbcTemplate.update("UPDATE properties SET approval_mode = 'OWNER_DIRECT' WHERE approval_mode IS NULL");
        jdbcTemplate.update("""
                UPDATE caretakers
                SET hire_date = (SELECT CAST(users.created_at AS DATE) FROM users WHERE users.id = caretakers.id)
                WHERE hire_date IS NULL
                """);
        jdbcTemplate.update("UPDATE maintenance_tickets SET cost_bearer = 'LANDLORD' WHERE cost_bearer IS NULL");
        jdbcTemplate.update("""
                UPDATE maintenance_tickets
                SET urgency = CASE WHEN priority = 'EMERGENCY' THEN 'EMERGENCY' ELSE 'STANDARD' END
                WHERE urgency IS NULL
                """);
    }

    private void seedSampleProperty(UserRepository users, PropertyRepository properties) {
        if (properties.existsByPropertyCodeIgnoreCase("PROP-SEED-001")) return;
        var landlord = (Landlord) users.findByEmailIgnoreCase("landlord@projectx.test").orElseThrow();
        var agent = (Agent) users.findByEmailIgnoreCase("agent@projectx.test").orElseThrow();
        var caretaker = (Caretaker) users.findByEmailIgnoreCase("caretaker@projectx.test").orElseThrow();
        var property = properties.saveAndFlush(Property.builder()
                .propertyCode("PROP-SEED-001")
                .name("Seed Property")
                .location("Nairobi")
                .landlord(landlord)
                .agent(agent)
                .caretaker(caretaker)
                .listed(true)
                .build());
        caretaker.setProperty(property);
        caretaker.setAssignedPropertyCode(property.getPropertyCode());
        caretaker.setEmployer(landlord);
        agent.setLandlord(landlord);
        users.save(caretaker);
        users.save(agent);
    }

    private void seedSampleTenant(UserRepository users, PasswordEncoder passwordEncoder) {
        if (users.existsByEmailIgnoreCase("tenant@projectx.test")) return;
        var landlord = users.findByEmailIgnoreCase("landlord@projectx.test").orElseThrow();
        users.save(Tenant.builder()
                .email("tenant@projectx.test")
                .passwordHash(passwordEncoder.encode("StrongP@ss1234!"))
                .fullName("Sample Tenant")
                .phoneNumber("+254700000007")
                .idNumber("SEED-TENANT-001")
                .invitedBy(landlord)
                .invitedById(landlord.getId())
                .enabled(true)
                .build());
    }
}