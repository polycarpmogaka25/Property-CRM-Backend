package com.projectx.projectx1;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import com.projectx.projectx1.config.JwtService;
import com.projectx.projectx1.dto.AuthProvider;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Tenant;
import com.projectx.projectx1.dto.repo.UserRepository;

import java.util.UUID;
import java.util.stream.Stream;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ProjectX1ApplicationTests {

    @Autowired MockMvc mvc;
    @Autowired JwtService jwtService;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwordEncoder;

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
                .andExpect(status().isOk());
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
    }

    @Test
    void publicUnitBrowseAndMpesCallbackEndpointsRespond() throws Exception {
        mvc.perform(get("/api/units/available")).andExpect(status().isOk());
        mvc.perform(post("/mpesa/callback")
                        .contentType("application/json")
                        .content("{\"Body\":{\"stkCallback\":{\"CheckoutRequestID\":\"unknown\",\"ResultCode\":1,\"ResultDesc\":\"Cancelled\"}}}"))
                .andExpect(status().isOk());
    }

    @Test
    void everyProtectedControllerRequiresAuthentication() throws Exception {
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
