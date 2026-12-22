package com.projectx.projectx1;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import com.projectx.projectx1.config.JwtService;
import com.projectx.projectx1.dto.AuthProvider;
import com.projectx.projectx1.dto.UnitType;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Admin;
import com.projectx.projectx1.dto.entity.Agent;
import com.projectx.projectx1.dto.entity.Caretaker;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Tenant;
import com.projectx.projectx1.dto.repo.AuditEventRepository;
import com.projectx.projectx1.dto.repo.PropertyRepository;
import com.projectx.projectx1.dto.repo.StaffAssignmentRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;

import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ProjectX1ApplicationTests {

    @Autowired MockMvc mvc;
    @Autowired JwtService jwtService;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired PropertyRepository properties;
    @Autowired StaffAssignmentRepository assignments;
    @Autowired UnitRepository units;
    @Autowired AuditEventRepository auditEvents;
    @Value("${app.seed.admin.email:admin@projectx.test}") String adminEmail;
    @Value("${app.seed.admin.password}") String adminPassword;

    @Test
    void contextLoads() {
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
        String email = "phase1-" + UUID.randomUUID() + "@projectx.test";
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
                .provider(AuthProvider.LOCAL)
                .enabled(true)
                .build());
        String code = "PH-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String propertyBody = """
                {
                  "propertyCode":"%s",
                  "name":"Kilimani Heights",
                  "location":"Nairobi",
                  "landlordId":"%s",
                  "units":[
                    {"unitNumber":"KH-A102","unitType":"ONE_BEDROOM","rentMinor":3000000,"depositMinor":3000000,"currency":"KES"},
                    {"unitNumber":"KH-A103","unitType":"ONE_BEDROOM","rentMinor":2500000,"depositMinor":2500000,"currency":"KES","readyForListing":true}
                  ]
                }
                """.formatted(code, landlord.getId());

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
        assertTrue(units.findAllByPropertyIdOrderByUnitNumberAsc(propertyId).size() == 2);
        assertTrue(units.findById(firstUnitId).orElseThrow().getUnitType() == UnitType.ONE_BEDROOM);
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

        String duplicatePropertyCode = "DUP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        mvc.perform(post("/api/properties")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType("application/json")
                        .content(propertyBody.replace(code, duplicatePropertyCode)
                                .replace("KH-A103", "KH-A102")))
                .andExpect(status().isConflict());
        assertTrue(properties.findByPropertyCodeIgnoreCase(code).isPresent());
        assertTrue(properties.findByPropertyCodeIgnoreCase(duplicatePropertyCode).isEmpty());

        String landlordLogin = mvc.perform(post("/api/users/login")
                        .contentType("application/json")
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(ownerEmail, ownerPassword)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String landlordToken = objectMapper.readTree(landlordLogin).get("token").asText();
        String landlordPropertyCode = "OWN-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String landlordPropertyBody = propertyBody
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

        Landlord otherLandlord = users.save(Landlord.builder()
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

        String tenantEmail = "property-access-" + UUID.randomUUID() + "@projectx.test";
        mvc.perform(post("/api/users/register")
                        .contentType("application/json")
                        .content("""
                                {"email":"%s","password":"StrongP@ss1234!","fullName":"Property Access Tenant","phoneNumber":"+254700000031","role":"TENANT","unitNumber":"TEST-UNIT"}
                                """.formatted(tenantEmail)))
                .andExpect(status().isCreated());
        String tenantLogin = mvc.perform(post("/api/users/login")
                        .contentType("application/json")
                        .content("""
                                {"email":"%s","password":"StrongP@ss1234!"}
                                """.formatted(tenantEmail)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String tenantToken = objectMapper.readTree(tenantLogin).get("token").asText();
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
            String inviteBody = """
                    {
                      "email":"%s",
                      "role":"%s",
                      "propertyId":"%s",
                      "approvalLimitMinor":5000000,
                      "financialAuthority":true,
                      "canCompleteDeparture":true,
                      "expiresAt":"%s"
                    }
                    """.formatted(email, role, property.getId(), Instant.now().plusSeconds(86400).toString());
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
}
