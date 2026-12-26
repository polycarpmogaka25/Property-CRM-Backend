package com.projectx.projectx1;

import com.projectx.projectx1.config.JwtService;
import com.projectx.projectx1.dto.AuthProvider;
import com.projectx.projectx1.dto.UnitType;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.ViewingStatus;
import com.projectx.projectx1.dto.entity.*;
import com.projectx.projectx1.dto.entity.entity.Lease;
import com.projectx.projectx1.dto.entity.entity.PaymentAttempt;
import com.projectx.projectx1.dto.entity.entity.UnitHold;
import com.projectx.projectx1.dto.repo.*;
import com.projectx.projectx1.dto.repo.LeaseRepository;
import com.projectx.projectx1.dto.repo.PaymentAttemptRepository;
import com.projectx.projectx1.dto.repo.UnitHoldRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration tests covering application context startup and core API workflows.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ProjectX1ApplicationTests {

    @Autowired
    MockMvc mvc;
    @Autowired
    JwtService jwtService;
    @Autowired
    UserRepository users;
    @Autowired
    PasswordEncoder passwordEncoder;
    @Autowired
    PropertyRepository properties;
    @Autowired
    StaffAssignmentRepository assignments;
    @Autowired
    UnitRepository units;
    @Autowired
    TenantRepository tenants;
    @Autowired
    ViewingAppointmentRepository viewingRepository;
    @Autowired
    LeaseRepository leases;
    @Autowired
    UnitHoldRepository holds;
    @Autowired
    PaymentAttemptRepository paymentAttempts;
    @Autowired
    jakarta.validation.Validator validator;
    @Autowired
    AuditEventRepository auditEvents;
    @Value("${app.seed.admin.email:admin@projectx.test}")
    String adminEmail;
    @Value("${app.seed.admin.password}")
    String adminPassword;

    @Test
    void contextLoads() {
    }

    @Test
    void swaggerUiAndOpenApiEndpointsAreAvailable() throws Exception {
        mvc.perform(get("/swagger-ui.html"))
                .andExpect(status().is3xxRedirection());

        mvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk());

        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk());
    }

    @Test
    void tenantRegistrationLoginAndProfileFlow() throws Exception {
        String email = "integration-" + UUID.randomUUID() + "@example.com";
        mvc.perform(post("/api/users/register")
                        .contentType("application/json")
                        .content("""
                                {
                                  "email":"%s",
                                  "password":"StrongP@ss123",
                                  "fullName":"Integration Tenant",
                                  "phoneNumber":"+254700000000",
                                  "role":"TENANT",
                                  "unitNumber":"TEST-1"
                                }
                                """.formatted(email)))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/users/login")
                        .contentType("application/json")
                        .content("""
                                {"email":"%s","password":"StrongP@ss123"}
                                """.formatted(email)))
                .andExpect(status().isOk());

        Tenant tenant = users.findByEmailIgnoreCase(email)
                .map(u -> (Tenant) u)
                .orElseThrow();
        String token = jwtService.generateToken(tenant.getId(), tenant.getEmail(), UserRole.TENANT).token();

        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("TENANT"))
                .andExpect(jsonPath("$.reservation").doesNotExist())
                .andExpect(jsonPath("$.residence").doesNotExist());
        mvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("WWW-Authenticate"));
        mvc.perform(get("/api/users/me").header("Authorization", "Bearer invalid.token.here"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("WWW-Authenticate"));
    }

    @Test
    void publicRegistrationRejectsStaffPrivilegeClaimsAndAdmin() throws Exception {
        for (String role : new String[]{"ADMIN", "AGENT", "CARETAKER", "LANDLORD"}) {
            String email = role.toLowerCase() + "-" + UUID.randomUUID() + "@example.com";
            mvc.perform(post("/api/users/register")
                            .contentType("application/json")
                            .content("""
                                    {
                                      "email":"%s",
                                      "password":"StrongP@ss123",
                                      "fullName":"Forbidden %s",
                                      "phoneNumber":"+254700000001",
                                      "role":"%s",
                                      "unitNumber":"%s",
                                      "assignedPropertyCode":"TEST"
                                    }
                                    """.formatted(email, role, role, role.equals("TENANT") ? "TEST-1" : "")))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void loginRejectsUnknownAndWrongPasswordAccounts() throws Exception {
        mvc.perform(post("/api/users/login")
                        .contentType("application/json")
                        .content("""
                                {"email":"missing@example.com","password":"StrongP@ss123"}
                                """))
                .andExpect(status().isUnauthorized());

        String email = "wrong-password-" + UUID.randomUUID() + "@example.com";
        Tenant tenant = Tenant.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode("StrongP@ss123"))
                .fullName("Wrong Password Test")
                .phoneNumber("+254700000002")
                .provider(AuthProvider.LOCAL)
                .enabled(true)
                .build();
        users.save(tenant);

        mvc.perform(post("/api/users/login")
                        .contentType("application/json")
                        .content("""
                                {"email":"%s","password":"WrongP@ss123"}
                                """.formatted(email)))
                .andExpect(status().isUnauthorized());

        String googleEmail = "google-only-" + UUID.randomUUID() + "@example.com";
        users.save(Tenant.builder()
                .email(googleEmail)
                .fullName("Google Only")
                .provider(AuthProvider.GOOGLE)
                .enabled(true)
                .build());
        mvc.perform(post("/api/users/login")
                        .contentType("application/json")
                        .content("""
                                {"email":"%s","password":"StrongP@ss123"}
                                """.formatted(googleEmail)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("This account uses Google Sign-In. Please log in with Google."));
    }

    @Test
    void publicUnitBrowseAndMpesCallbackEndpointsRespond() throws Exception {
        mvc.perform(get("/api/units/available")).andExpect(status().isOk());
        mvc.perform(post("/mpesa/callback")
                        .header("Authorization", "Bearer invalid.token.here")
                        .contentType("application/json")
                        .content("{\"Body\":{\"stkCallback\":{\"CheckoutRequestID\":\"unknown\",\"ResultCode\":1,\"ResultDesc\":\"Cancelled\"}}}"))
                .andExpect(status().isOk());
    }

    @Test
    void publicTenantRegistrationValidatesRolesDuplicatesAndStaleBearer() throws Exception {
        String email = "polycarpmogaka16@gmail.com";
        String registration = """
                {
                  "email":"%s",
                  "password":"StrongP@ss1234!",
                  "fullName":"Phase One Tenant",
                  "phoneNumber":"+254700000011",
                  "role":"TENANT",
                  "unitNumber":"KH-A102",
                  "assignedPropertyCode":"TEST"
                }
                """.formatted(email);

        mvc.perform(post("/api/users/register")
                        .header("Authorization", "Bearer invalid.token.here")
                        .contentType("application/json")
                        .content(registration))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("TENANT"));
        Tenant created = (Tenant) users.findByEmailIgnoreCase(email).orElseThrow();
        assertTrue(created.getUnitNumber().equals("KH-A102"));
        assertTrue(auditEvents.findByRecordTypeAndRecordIdOrderByOccurredAtUtcDesc(
                        "USER_REGISTRATION", created.getId()).stream()
                .anyMatch(event -> event.getNewState().equals("REGISTERED")
                        && event.getActorId().equals(created.getId())
                        && event.getActorRole() == UserRole.TENANT
                        && event.getReason().equals("Public tenant registration")));

        mvc.perform(post("/api/users/register")
                        .contentType("application/json")
                        .content(registration.replace("+254700000011", "254700000011")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.phoneNumber").exists());

        for (String role : new String[]{"ADMIN", "AGENT", "CARETAKER", "LANDLORD"}) {
            mvc.perform(post("/api/users/register")
                            .contentType("application/json")
                            .content(registration.replace(email, role.toLowerCase() + "-" + UUID.randomUUID() + "@projectx.test")
                                    .replace("\"TENANT\"", "\"" + role + "\"")))
                    .andExpect(status().isForbidden());
        }

        mvc.perform(post("/api/users/register")
                        .contentType("application/json")
                        .content(registration))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Email is already registered."));
        assertTrue(users.findAll().stream().filter(user -> user.getEmail().equalsIgnoreCase(email)).count() == 1);
    }

    @Test
    void propertyCreationPersistsLandlordAndInitialUnitsTogether() throws Exception {
        String adminLogin = mvc.perform(post("/api/users/login")
                        .contentType("application/json")
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(adminEmail, adminPassword)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String adminToken = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(adminLogin).get("token").asText();

        String ownerPassword = "LandlordP@ss123!";
        String ownerEmail = "property-owner-" + UUID.randomUUID() + "@projectx.test";
        Landlord landlord = users.save(Landlord.builder()
                .email(ownerEmail)
                .passwordHash(passwordEncoder.encode(ownerPassword))
                .fullName("Property Owner")
                .phoneNumber("+254700000030")
                .taxPin("kra-owner-123")
                .payoutAccount("OWNER-ACCOUNT-123")
                .provider(AuthProvider.LOCAL)
                .enabled(true)
                .build());
        String code = "PH-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        var agent = users.save(Agent.builder()
                .email("agent-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Property Agent")
                .agencyName("Test Agency")
                .licenseNumber("TEST-LIC-" + UUID.randomUUID().toString().substring(0, 8))
                .commissionRate(new java.math.BigDecimal("5.00"))
                .enabled(true)
                .build());
        var caretaker = users.save(Caretaker.builder()
                .email("caretaker-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Property Caretaker")
                .enabled(true)
                .build());
        String propertyBody = """
                {
                  "propertyCode":"%s",
                  "name":"Kilimani Heights",
                  "location":"Nairobi",
                  "landlordId":"%s",
                  "agentId":"%s",
                  "caretakerId":"%s",
                  "units":[
                    {"unitNumber":"KH-A102","unitType":"ONE_BEDROOM","rentMinor":3000000,"depositMinor":3000000,"currency":"KES"},
                    {"unitNumber":"KH-A103","unitType":"ONE_BEDROOM","rentMinor":2500000,"depositMinor":2500000,"currency":"KES","readyForListing":true}
                  ]
                }
                """.formatted(code, landlord.getId(), agent.getId(), caretaker.getId());

        var unstaffed = propertyBody
                .replace("\"agentId\":\"" + agent.getId() + "\"", "\"agentId\":null")
                .replace("\"caretakerId\":\"" + caretaker.getId() + "\"", "\"caretakerId\":null");
        mvc.perform(post("/api/properties")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(unstaffed))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.agentId").exists())
                .andExpect(jsonPath("$.fields.caretakerId").exists());

        var creation = mvc.perform(post("/api/properties")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(propertyBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.landlordId").value(landlord.getId().toString()))
                .andExpect(jsonPath("$.units.length()").value(2))
                .andExpect(jsonPath("$.units[0].unitNumber").value("KH-A102"))
                .andExpect(jsonPath("$.units[0].rentMinor").value(3000000))
                .andExpect(jsonPath("$.units[0].readyForListing").value(false))
                .andReturn();

        var objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var createdJson = objectMapper.readTree(creation.getResponse().getContentAsString());
        UUID propertyId = UUID.fromString(createdJson.get("id").asText());
        UUID firstUnitId = UUID.fromString(createdJson.get("units").get(0).get("id").asText());
        Property property = properties.findById(propertyId).orElseThrow();
        assertTrue(property.getLandlord().getId().equals(landlord.getId()));
        assertTrue(property.getAgent().getId().equals(agent.getId()));
        assertTrue(property.getCaretaker().getId().equals(caretaker.getId()));
        assertTrue(((Caretaker) users.findById(caretaker.getId()).orElseThrow()).getProperty().getId().equals(propertyId));
        assertTrue(units.findAllByPropertyIdOrderByUnitNumberAsc(propertyId).size() == 2);
        assertTrue(units.findById(firstUnitId).orElseThrow().getUnitType() == UnitType.ONE_BEDROOM);

        var updatedCode = "PHX-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        mvc.perform(patch("/api/properties/{id}/code", propertyId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content("""
                                {"propertyCode":"%s"}
                                """.formatted(updatedCode)))
                .andExpect(status().isOk());
        assertTrue(properties.findById(propertyId).orElseThrow().getPropertyCode().equals(updatedCode));
        assertTrue(((Caretaker) users.findById(caretaker.getId()).orElseThrow())
                .getAssignedPropertyCode().equals(updatedCode));

        var replacementCaretaker = users.save(Caretaker.builder()
                .email("replacement-caretaker-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Replacement Caretaker")
                .enabled(true)
                .build());
        mvc.perform(patch("/api/properties/{id}/staff", propertyId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content("""
                                {"caretakerId":"%s","listed":true}
                                """.formatted(replacementCaretaker.getId())))
                .andExpect(status().isOk());
        var movedCaretaker = (Caretaker) users.findById(replacementCaretaker.getId()).orElseThrow();
        var oldCaretaker = (Caretaker) users.findById(caretaker.getId()).orElseThrow();
        assertTrue(movedCaretaker.getProperty().getId().equals(propertyId));
        assertTrue(movedCaretaker.getAssignedPropertyCode().equals(updatedCode));
        assertTrue(oldCaretaker.getProperty() == null);
        assertTrue(oldCaretaker.getAssignedPropertyCode() == null);
        assertTrue(properties.findById(propertyId).orElseThrow().isListed());

        assertTrue(auditEvents.findByRecordTypeAndRecordIdOrderByOccurredAtUtcDesc("PROPERTY", propertyId)
                .stream().anyMatch(event -> event.getPriorState().equals("NEW")
                        && event.getNewState().equals("CREATED")
                        && event.getActorRole() == UserRole.ADMIN
                        && event.getPropertyId().equals(propertyId)));
        mvc.perform(get("/api/properties/" + propertyId + "/units")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(post("/api/properties/" + propertyId + "/units")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content("""
                                {"unitNumber":"KH-A102","unitType":"ONE_BEDROOM","rentMinor":3000000,"depositMinor":3000000}
                                """))
                .andExpect(status().isConflict());
        assertTrue(units.findAllByPropertyIdOrderByUnitNumberAsc(propertyId).size() == 2);

        var duplicatePropertyCode = "DUP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        mvc.perform(post("/api/properties")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(propertyBody.replace(code, duplicatePropertyCode)
                                .replace("KH-A103", "KH-A102")))
                .andExpect(status().isConflict());
        assertTrue(properties.findByPropertyCodeIgnoreCase(updatedCode).isPresent());
        assertTrue(properties.findByPropertyCodeIgnoreCase(duplicatePropertyCode).isEmpty());

        var landlordLogin = mvc.perform(post("/api/users/login")
                        .contentType("application/json")
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(ownerEmail, ownerPassword)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        var landlordToken = objectMapper.readTree(landlordLogin).get("token").asText();
        var landlordPropertyCode = "OWN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        var landlordPropertyBody = propertyBody
                .replace("\"landlordId\":\"" + landlord.getId() + "\",\n", "")
                .replace(code, landlordPropertyCode)
                .replace("KH-A102", "OWN-001")
                .replace("KH-A103", "OWN-002");
        mvc.perform(post("/api/properties")
                        .header("Authorization", "Bearer " + landlordToken)
                        .contentType("application/json")
                        .content(landlordPropertyBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.landlordId").value(landlord.getId().toString()));

        var otherLandlord = users.save(Landlord.builder()
                .email("other-owner-" + UUID.randomUUID() + "@projectx.test")
                .passwordHash(passwordEncoder.encode(ownerPassword))
                .fullName("Other Owner")
                .phoneNumber("+254700000032")
                .provider(AuthProvider.LOCAL)
                .enabled(true)
                .build());
        mvc.perform(post("/api/properties")
                        .header("Authorization", "Bearer " + landlordToken)
                        .contentType("application/json")
                        .content(propertyBody.replace("\"landlordId\":\"" + landlord.getId() + "\"",
                                "\"landlordId\":\"" + otherLandlord.getId() + "\"")))
                .andExpect(status().isForbidden());

        var tenantEmail = "property-access-" + UUID.randomUUID() + "@projectx.test";
        mvc.perform(post("/api/users/register")
                        .contentType("application/json")
                        .content("""
                                {"email":"%s","password":"StrongP@ss1234!","fullName":"Property Access Tenant","phoneNumber":"+254700000031","role":"TENANT","unitNumber":"TEST-UNIT"}
                                """.formatted(tenantEmail)))
                .andExpect(status().isCreated());
        var tenantLogin = mvc.perform(post("/api/users/login")
                        .contentType("application/json")
                        .content("""
                                {"email":"%s","password":"StrongP@ss1234!"}
                                """.formatted(tenantEmail)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        var tenantToken = objectMapper.readTree(tenantLogin).get("token").asText();
        mvc.perform(get("/api/properties/" + propertyId + "/units")
                        .header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/properties")
                        .header("Authorization", "Bearer " + tenantToken)
                        .contentType("application/json")
                        .content(propertyBody))
                .andExpect(status().isForbidden());
    }

    @Test
    void caretakerHireDateAndLandlordProfileFieldsAreNormalizedAndPersisted() {
        var today = LocalDate.now();
        var defaultDateCaretaker = users.save(Caretaker.builder()
                .email("hire-default-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Hire Date Default")
                .build());
        assertTrue(((Caretaker) users.findById(defaultDateCaretaker.getId()).orElseThrow())
                .getHireDate().equals(today));
        var explicitDate = LocalDate.of(2020, 4, 3);
        var explicitDateCaretaker = users.save(Caretaker.builder()
                .email("hire-explicit-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Hire Date Explicit")
                .hireDate(explicitDate)
                .build());
        assertTrue(((Caretaker) users.findById(explicitDateCaretaker.getId()).orElseThrow())
                .getHireDate().equals(explicitDate));

        var landlord = users.save(Landlord.builder()
                .email("landlord-profile-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Full Landlord Name")
                .companyName("  ")
                .taxPin(" kra123 ")
                .payoutAccount("  account-123  ")
                .build());
        var stored = (Landlord) users.findById(landlord.getId()).orElseThrow();
        assertTrue(stored.getTaxPin().equals("KRA123"));
        assertTrue(stored.getPayoutAccount().equals("account-123"));
        assertTrue(stored.getDisplayName().equals("Full Landlord Name"));
        stored.setCompanyName("  Estate Company  ");
        users.save(stored);
        assertTrue(((Landlord) users.findById(landlord.getId()).orElseThrow())
                .getDisplayName().equals("Estate Company"));
    }

    @Test
    void leaseActivationRequiresSignaturePaymentsAndHandoverAndRenewalPreservesHistory() throws Exception {
        var admin = users.findByEmailIgnoreCase(adminEmail).orElseThrow();
        var owner = (Landlord) users.findByEmailIgnoreCase("landlord@projectx.test").orElseThrow();
        var tenant = users.save(Tenant.builder()
                .email("lease-tenant-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Lease Tenant")
                .build());
        var agent = users.save(Agent.builder()
                .email("lease-agent-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Lease Agent")
                .agencyName("Lease Agency")
                .licenseNumber("LEASE-" + UUID.randomUUID().toString().substring(0, 8))
                .commissionRate(new java.math.BigDecimal("5.00"))
                .landlord(owner)
                .build());
        var property = properties.saveAndFlush(Property.builder()
                .propertyCode("LEASE-" + UUID.randomUUID().toString().substring(0, 8))
                .name("Lease Property")
                .location("Nairobi")
                .landlord(owner)
                .agent(agent)
                .build());
        var unit = units.saveAndFlush(Unit.builder()
                .property(property)
                .unitNumber("A-1")
                .unitType(UnitType.ONE_BEDROOM)
                .monthlyRent(new java.math.BigDecimal("500.00"))
                .depositAmount(new java.math.BigDecimal("500.00"))
                .currency("KES")
                .status(UnitStatus.RESERVED)
                .reservedByTenant(tenant)
                .reservedUntil(Instant.now().plusSeconds(86_400))
                .build());
        holds.saveAndFlush(UnitHold.builder()
                .unitId(unit.getId())
                .propertyId(property.getId())
                .tenantId(tenant.getId())
                .approvedBy(admin.getId())
                .status("ACTIVE")
                .expiresAt(Instant.now().plusSeconds(86_400))
                .createdAt(Instant.now())
                .build());

        var adminToken = jwtService.generateToken(admin.getId(), admin.getEmail(), UserRole.ADMIN).token();
        var tenantToken = jwtService.generateToken(tenant.getId(), tenant.getEmail(), UserRole.TENANT).token();
        var agentToken = jwtService.generateToken(agent.getId(), agent.getEmail(), UserRole.AGENT).token();
        var created = mvc.perform(post("/api/leases/offers")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content("""
                                {"unitId":"%s","tenantId":"%s","startDate":"2027-01-01",
                                 "endDate":"2027-12-31","offerExpiresAt":"%s"}
                                """.formatted(unit.getId(), tenant.getId(), Instant.now().plusSeconds(3600))))
                .andExpect(status().isCreated())
                .andReturn();
        var leaseId = UUID.fromString(new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(created.getResponse().getContentAsString()).get("id").asText());

        mvc.perform(post("/api/leases/{leaseId}/activate", leaseId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/leases/{leaseId}/commission-claims", leaseId)
                        .header("Authorization", "Bearer " + agentToken))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/leases/{leaseId}/sign", leaseId)
                        .header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isOk());
        mvc.perform(post("/api/leases/{leaseId}/handover", leaseId)
                        .header("Authorization", "Bearer " + tenantToken)
                        .contentType("application/json")
                        .content("{\"status\":\"ACCEPTED\"}"))
                .andExpect(status().isOk());

        saveClearedMoveInPayment(tenant.getId(), unit.getId(), property.getId(), "MOVE_IN_DEPOSIT", 50_000);
        saveClearedMoveInPayment(tenant.getId(), unit.getId(), property.getId(), "MOVE_IN_RENT", 50_000);
        mvc.perform(post("/api/leases/{leaseId}/activate", leaseId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        assertTrue(units.findById(unit.getId()).orElseThrow().getStatus() == UnitStatus.OCCUPIED);

        mvc.perform(post("/api/leases/{leaseId}/commission-claims", leaseId)
                        .header("Authorization", "Bearer " + agentToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amountMinor").value(2500));
        var original = leases.findById(leaseId).orElseThrow();
        mvc.perform(post("/api/leases/{leaseId}/renewals", leaseId)
                        .header("Authorization", "Bearer " + tenantToken)
                        .contentType("application/json")
                        .content("""
                                {"startDate":"2028-01-01","endDate":"2028-12-31","offerExpiresAt":"%s"}
                                """.formatted(Instant.now().plusSeconds(3600))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.previousLeaseId").value(leaseId.toString()));
        assertTrue(leases.findById(leaseId).orElseThrow().getStartDate().equals(original.getStartDate()));

        mvc.perform(post("/api/leases/{leaseId}/notice", leaseId)
                        .header("Authorization", "Bearer " + tenantToken))
                .andExpect(status().isOk());
        holds.saveAndFlush(UnitHold.builder()
                .unitId(unit.getId())
                .propertyId(property.getId())
                .tenantId(UUID.randomUUID())
                .approvedBy(admin.getId())
                .status("ACTIVE")
                .expiresAt(Instant.now().plusSeconds(86_400))
                .createdAt(Instant.now())
                .build());
        mvc.perform(post("/api/leases/{leaseId}/notice/withdraw", leaseId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());
    }

    private void saveClearedMoveInPayment(UUID tenantId, UUID unitId, UUID propertyId,
                                          String purpose, long amountMinor) {
        paymentAttempts.saveAndFlush(PaymentAttempt.builder()
                .idempotencyKey(UUID.randomUUID().toString())
                .requestHash("a".repeat(64))
                .tenantId(tenantId)
                .unitId(unitId)
                .propertyId(propertyId)
                .invoiceId(UUID.randomUUID())
                .purpose(purpose)
                .method("BANK_TRANSFER")
                .amountMinor(amountMinor)
                .currency("KES")
                .status("COMPLETED")
                .createdAt(Instant.now())
                .paidAt(Instant.now())
                .build());
    }

    @Test
    void agentProfileValidationRejectsBlankAndOutOfRangeValues() throws Exception {
        var invalidAgent = Agent.builder()
                .agencyName(" ")
                .commissionRate(new java.math.BigDecimal("100.01"))
                .build();
        var violations = validator.validate(invalidAgent).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .toList();
        assertTrue(violations.contains("agencyName"));
        assertTrue(violations.contains("commissionRate"));
        var invalidRequest = new com.projectx.projectx1.dto.AssignStaffRequest(
                "agent@example.com", "Agent Name", "+254700000001", UserRole.AGENT,
                " ", " ", new java.math.BigDecimal("101.00"));
        var requestViolations = validator.validate(invalidRequest).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .toList();
        assertTrue(requestViolations.contains("agencyNameValidForRole"));
        assertTrue(requestViolations.contains("licenseNumberValid"));
        assertTrue(requestViolations.contains("commissionRate"));

        var first = users.save(Agent.builder()
                .email("license-first-" + UUID.randomUUID() + "@projectx.test")
                .fullName("First Agent")
                .agencyName("Agency One")
                .licenseNumber("EARB-UNIQUE-1")
                .commissionRate(new java.math.BigDecimal("5.00"))
                .build());
        var second = users.save(Agent.builder()
                .email("license-second-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Second Agent")
                .agencyName("Agency Two")
                .licenseNumber("EARB-UNIQUE-2")
                .commissionRate(new java.math.BigDecimal("5.00"))
                .build());
        var token = jwtService.generateToken(second.getId(), second.getEmail(), UserRole.AGENT).token();
        mvc.perform(patch("/api/users/me/role-profile")
                        .header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content("""
                                {"licenseNumber":"EARB-UNIQUE-1"}
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void tenantIdNumberIsUniquePrivateAndTracksInviter() throws Exception {
        var admin = users.findByEmailIgnoreCase(adminEmail).orElseThrow();
        var adminToken = jwtService.generateToken(admin.getId(), admin.getEmail(), UserRole.ADMIN).token();
        var idNumber = "ID-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        var body = """
                {"email":"tenant-%s@projectx.test","fullName":"Onboarded Tenant",
                 "phoneNumber":"+254700000099","idNumber":"%s"}
                """;
        var emailId = UUID.randomUUID();
        var request = body.formatted(emailId, idNumber);
        var created = mvc.perform(post("/api/tenants")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tenant.idNumber").value(org.hamcrest.Matchers.not(idNumber)))
                .andExpect(jsonPath("$.tenant.invitedBy").value(admin.getId().toString()))
                .andReturn();
        var createdJson = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(created.getResponse().getContentAsString());
        var createdId = UUID.fromString(createdJson.get("tenant").get("id").asText());
        var tenant = (Tenant) users.findById(createdId).orElseThrow();
        assertTrue(tenant.getInvitedBy().getId().equals(admin.getId()));
        assertTrue(tenants.findByIdNumberIgnoreCase(idNumber).isPresent());
        var claimToken = createdJson.get("claimToken").asText();
        mvc.perform(post("/api/users/claim-tenant")
                        .contentType("application/json")
                        .content("""
                                {"email":"tenant-%s@projectx.test","claimToken":"%s",
                                 "password":"StrongP@ss1234!","consentVersion":"v2"}
                                """.formatted(emailId, claimToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(createdId.toString()));
        assertTrue(tenant.getConsentAcceptedAt() == null);
        var claimedTenant = (Tenant) users.findById(createdId).orElseThrow();
        assertTrue(claimedTenant.getConsentAcceptedAt() != null);
        assertTrue(claimedTenant.getConsentVersion().equals("v2"));
        mvc.perform(post("/api/users/claim-tenant")
                        .contentType("application/json")
                        .content("""
                                {"email":"tenant-%s@projectx.test","claimToken":"%s",
                                 "password":"StrongP@ss1234!","consentVersion":"v2"}
                                """.formatted(emailId, claimToken)))
                .andExpect(status().isConflict());

        mvc.perform(post("/api/tenants")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(body.formatted(UUID.randomUUID(), idNumber)))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/tenants").param("idNumber", idNumber)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(createdId.toString()));

        var unrelatedLandlord = users.save(Landlord.builder()
                .email("unrelated-landlord-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Unrelated Landlord")
                .taxPin("KRA98765")
                .payoutAccount("UNRELATED")
                .build());
        var unrelatedToken = jwtService.generateToken(unrelatedLandlord.getId(),
                unrelatedLandlord.getEmail(), UserRole.LANDLORD).token();
        mvc.perform(get("/api/tenants").param("idNumber", idNumber)
                        .header("Authorization", "Bearer " + unrelatedToken))
                .andExpect(status().isForbidden());

        var landlord = users.findByEmailIgnoreCase("landlord@projectx.test").orElseThrow();
        var agent = users.save(Agent.builder()
                .email("tenant-scope-agent-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Tenant Scope Agent")
                .agencyName("Scope Agency")
                .licenseNumber("SCOPE-LIC-" + UUID.randomUUID().toString().substring(0, 8))
                .commissionRate(new java.math.BigDecimal("5.00"))
                .landlord((Landlord) landlord)
                .build());
        var caretaker = users.save(Caretaker.builder()
                .email("tenant-scope-caretaker-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Tenant Scope Caretaker")
                .employer((Landlord) landlord)
                .build());
        var property = properties.saveAndFlush(Property.builder()
                .propertyCode("SCOPE-" + UUID.randomUUID().toString().substring(0, 8))
                .name("Tenant Scope Property")
                .location("Nairobi")
                .landlord((Landlord) landlord)
                .agent(agent)
                .caretaker(caretaker)
                .listed(true)
                .build());
        caretaker.setProperty(property);
        caretaker.setAssignedPropertyCode(property.getPropertyCode());
        users.save(caretaker);
        units.save(Unit.builder()
                .property(property)
                .unitNumber("A-1")
                .unitType(UnitType.ONE_BEDROOM)
                .monthlyRent(new java.math.BigDecimal("1000.00"))
                .depositAmount(new java.math.BigDecimal("1000.00"))
                .status(UnitStatus.RESERVED)
                .reservedByTenant(tenant)
                .build());
        var landlordToken = jwtService.generateToken(landlord.getId(), landlord.getEmail(), UserRole.LANDLORD).token();
        mvc.perform(get("/api/tenants").param("idNumber", idNumber)
                        .header("Authorization", "Bearer " + landlordToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(createdId.toString()));
    }

    @Test
    void viewingApprovalIsScopedToAdminPropertyOwnerAndAssignedStaff() throws Exception {
        for (var role : List.of(UserRole.ADMIN, UserRole.LANDLORD, UserRole.AGENT, UserRole.CARETAKER)) {
            var setup = appointmentSetup();
            var approver = switch (role) {
                case ADMIN -> users.findByEmailIgnoreCase(adminEmail).orElseThrow();
                case LANDLORD -> setup.landlord();
                case AGENT -> setup.agent();
                case CARETAKER -> setup.caretaker();
                default -> throw new IllegalStateException();
            };
            var token = jwtService.generateToken(approver.getId(), approver.getEmail(), role).token();
            mvc.perform(patch("/api/viewings/{id}/status", setup.appointment().getId())
                            .header("Authorization", "Bearer " + token)
                            .contentType("application/json")
                            .content("""
                                    {"status":"CONFIRMED"}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.approvedBy").value(approver.getId().toString()))
                    .andExpect(jsonPath("$.approvedAt").isNotEmpty());
            var saved = viewingRepository.findById(setup.appointment().getId()).orElseThrow();
            assertTrue(saved.getApprovedBy().getId().equals(approver.getId()));
            assertTrue(saved.getApprovedAt() != null);
        }

        var unauthorizedSetup = appointmentSetup();
        var unassignedAgent = users.save(Agent.builder()
                .email("unassigned-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Unassigned Agent")
                .agencyName("Independent Agency")
                .licenseNumber("UNASSIGNED-" + UUID.randomUUID().toString().substring(0, 8))
                .commissionRate(new java.math.BigDecimal("5.00"))
                .build());
        var unassignedToken = jwtService.generateToken(
                unassignedAgent.getId(), unassignedAgent.getEmail(), UserRole.AGENT).token();
        mvc.perform(patch("/api/viewings/{id}/status", unauthorizedSetup.appointment().getId())
                        .header("Authorization", "Bearer " + unassignedToken)
                        .contentType("application/json")
                        .content("""
                                {"status":"CONFIRMED"}
                                """))
                .andExpect(status().isForbidden());

        var tenantToken = jwtService.generateToken(unauthorizedSetup.tenant().getId(),
                unauthorizedSetup.tenant().getEmail(), UserRole.TENANT).token();
        mvc.perform(patch("/api/viewings/{id}/status", unauthorizedSetup.appointment().getId())
                        .header("Authorization", "Bearer " + tenantToken)
                        .contentType("application/json")
                        .content("""
                                {"status":"CONFIRMED"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void seededAdminInvitesAndAcceptsAllStaffRoles() throws Exception {
        mvc.perform(post("/api/users/login")
                        .contentType("application/json")
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(adminEmail, adminPassword)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
        Admin admin = (Admin) users.findByEmailIgnoreCase(adminEmail).orElseThrow();
        String adminToken = mvc.perform(post("/api/users/login")
                        .contentType("application/json")
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(adminEmail, adminPassword)))
                .andReturn().getResponse().getContentAsString();
        String jwt = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(adminToken).get("token").asText();

        Landlord landlord = users.save(Landlord.builder()
                .email("property-owner-" + UUID.randomUUID() + "@projectx.test")
                .passwordHash(passwordEncoder.encode("StrongP@ss1234!"))
                .fullName("Property Owner")
                .phoneNumber("+254700000010")
                .enabled(true)
                .build());
        Property property = properties.save(Property.builder()
                .propertyCode("P-" + UUID.randomUUID().toString().substring(0, 8))
                .name("Integration Property")
                .location("Nairobi")
                .landlord(landlord)
                .build());

        for (String role : new String[]{"ADMIN", "LANDLORD", "AGENT", "CARETAKER"}) {
            String email = role.toLowerCase() + "-" + UUID.randomUUID() + "@projectx.test";
            var profileFields = switch (role) {
                case "AGENT" -> """
                        ,"agencyName":"Test Agency","licenseNumber":"TEST-%s","commissionRate":5.00
                        """.formatted(UUID.randomUUID());
                case "LANDLORD" -> """
                        ,"taxPin":"A000000001A","payoutAccount":"TEST-%s"
                        """.formatted(UUID.randomUUID());
                case "CARETAKER" -> """
                        ,"hireDate":"2020-04-03"
                        """;
                default -> "";
            };
            String inviteBody = """
                    {
                      "email":"%s",
                      "role":"%s",
                      "propertyId":"%s",
                      "approvalLimitMinor":5000000,
                      "financialAuthority":true,
                      "canCompleteDeparture":true,
                      "expiresAt":"%s"%s
                    }
                    """.formatted(email, role, property.getId(), Instant.now().plusSeconds(86400).toString(),
                    profileFields);
            var invitationResponse = mvc.perform(post("/api/invitations")
                            .header("Authorization", "Bearer " + jwt)
                            .contentType("application/json")
                            .content(inviteBody))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.token").isNotEmpty())
                    .andReturn();
            String token = new com.fasterxml.jackson.databind.ObjectMapper()
                    .readTree(invitationResponse.getResponse().getContentAsString()).get("token").asText();

            var accepted = mvc.perform(post("/api/invitations/accept")
                            .header("Authorization", "Bearer invalid.token.here")
                            .contentType("application/json")
                            .content("""
                                    {"token":"%s","fullName":"Invited %s","phoneNumber":"+254700000020","password":"StrongP@ss1234!"}
                                    """.formatted(token, role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.role").value(role))
                    .andExpect(jsonPath("$.status").value("GRANTED"))
                    .andReturn();
            UUID userId = UUID.fromString(new com.fasterxml.jackson.databind.ObjectMapper()
                    .readTree(accepted.getResponse().getContentAsString()).get("userId").asText());
            var user = users.findById(userId).orElseThrow();
            assertTrue(user.getRole().name().equals(role));
            assertTrue(assignments.findFirstByUserIdAndPropertyIdAndActiveTrue(userId, property.getId()).isPresent());
            Property assignedProperty = properties.findById(property.getId()).orElseThrow();
            if (user instanceof Agent agent) {
                assertTrue(assignedProperty.getAgent().getId().equals(userId));
                assertTrue(agent.getLandlord().getId().equals(landlord.getId()));
            } else if (user instanceof Caretaker caretaker) {
                assertTrue(assignedProperty.getCaretaker().getId().equals(userId));
                assertTrue(caretaker.getEmployer().getId().equals(landlord.getId()));
                assertTrue(caretaker.getHireDate().equals(LocalDate.of(2020, 4, 3)));
            }

            mvc.perform(post("/api/users/login")
                            .contentType("application/json")
                            .content("""
                                    {"email":"%s","password":"StrongP@ss1234!"}
                                    """.formatted(email)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.role").value(role));

            var inviteAudit = auditEvents.findByRecordTypeAndRecordIdOrderByOccurredAtUtcDesc(
                    "STAFF_INVITE", UUID.fromString(new com.fasterxml.jackson.databind.ObjectMapper()
                            .readTree(invitationResponse.getResponse().getContentAsString()).get("id").asText()));
            assertTrue(inviteAudit.stream().anyMatch(event -> event.getPriorState().equals("NEW")
                    && event.getNewState().equals("PENDING")
                    && event.getActorId().equals(admin.getId())
                    && event.getActorRole() == UserRole.ADMIN
                    && event.getPropertyId().equals(property.getId())
                    && event.getReason().equals("Invited " + role)));
            assertTrue(inviteAudit.stream().anyMatch(event -> event.getPriorState().equals("PENDING")
                    && event.getNewState().equals("GRANTED")
                    && event.getActorId().equals(userId)
                    && event.getActorRole() == UserRole.valueOf(role)
                    && event.getPropertyId().equals(property.getId())
                    && event.getReason().equals("Accepted invite")));

            mvc.perform(post("/api/invitations/accept")
                            .contentType("application/json")
                            .content("""
                                    {"token":"%s","fullName":"Replay","phoneNumber":"+254700000021","password":"StrongP@ss1234!"}
                                    """.formatted(token)))
                    .andExpect(status().isNotFound());
        }

        mvc.perform(get("/api/users/me")).andExpect(status().isUnauthorized()).andExpect(header().exists("WWW-Authenticate"));
        mvc.perform(get("/api/users/me").header("Authorization", "Bearer invalid.token.here"))
                .andExpect(status().isUnauthorized()).andExpect(header().exists("WWW-Authenticate"));
        mvc.perform(post("/api/invitations")
                        .header("Authorization", "Bearer " + jwt)
                        .contentType("application/json")
                        .content("""
                                {"email":"tenant-invite@projectx.test","role":"TENANT","propertyId":"%s","approvalLimitMinor":0,"financialAuthority":false,"canCompleteDeparture":false,"expiresAt":"%s"}
                                """.formatted(property.getId(), Instant.now().plusSeconds(86400))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void everyProtectedControllerRequiresAuthentication() {
        Stream<String[]> calls = Stream.of(
                new String[]{"GET", "/api/users"},
                new String[]{"GET", "/api/viewings"},
                new String[]{"GET", "/api/payments"},
                new String[]{"GET", "/api/maintenance"},
                new String[]{"GET", "/api/maintenance-requests"},
                new String[]{"GET", "/api/vacation-notices"},
                new String[]{"POST", "/api/invitations"},
                new String[]{"POST", "/api/units/00000000-0000-0000-0000-000000000000/reserve"},
                new String[]{"GET", "/api/reconciliation"},
                new String[]{"GET", "/api/admin/audit/overview"},
                new String[]{"GET", "/api/settlements"},
                new String[]{"POST", "/api/maintenance/00000000-0000-0000-0000-000000000000/triage"},
                new String[]{"POST", "/api/payments/00000000-0000-0000-0000-000000000000/verify-direct"},
                new String[]{"POST", "/api/vacation-notices/00000000-0000-0000-0000-000000000000"}
        );

        calls.forEach(call -> {
            try {
                if ("POST".equals(call[0])) {
                    mvc.perform(post(call[1]).contentType("application/json").content("{}"))
                            .andExpect(status().isUnauthorized());
                } else {
                    mvc.perform(get(call[1])).andExpect(status().isUnauthorized());
                }
            } catch (Exception e) {
                throw new AssertionError("Protected route failed: " + call[1], e);
            }
        });
    }

    private AppointmentSetup appointmentSetup() {
        var landlord = users.save(Landlord.builder()
                .email("view-landlord-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Viewing Landlord")
                .taxPin("KRA123456")
                .payoutAccount("PAYOUT-123")
                .build());
        var agent = users.save(Agent.builder()
                .email("view-agent-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Viewing Agent")
                .agencyName("Viewing Agency")
                .licenseNumber("VIEW-LIC-" + UUID.randomUUID().toString().substring(0, 8))
                .commissionRate(new java.math.BigDecimal("5.00"))
                .build());
        var caretaker = users.save(Caretaker.builder()
                .email("view-caretaker-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Viewing Caretaker")
                .build());
        var tenant = users.save(Tenant.builder()
                .email("view-tenant-" + UUID.randomUUID() + "@projectx.test")
                .fullName("Viewing Tenant")
                .build());
        var property = properties.saveAndFlush(Property.builder()
                .propertyCode("VIEW-" + UUID.randomUUID().toString().substring(0, 8))
                .name("Viewing Property")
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
        var appointment = viewingRepository.saveAndFlush(ViewingAppointment.builder()
                .property(property)
                .tenant(tenant)
                .host(agent)
                .scheduledAt(Instant.now().plusSeconds(86_400))
                .status(ViewingStatus.PENDING)
                .build());
        return new AppointmentSetup(landlord, agent, caretaker, tenant, property, appointment);
    }

    private record AppointmentSetup(Landlord landlord, Agent agent, Caretaker caretaker,
                                    Tenant tenant, Property property, ViewingAppointment appointment) {
    }
}
