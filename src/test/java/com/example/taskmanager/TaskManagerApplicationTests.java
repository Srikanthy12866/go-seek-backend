package com.example.taskmanager;

import com.example.taskmanager.client.AuthServiceClient;
import com.example.taskmanager.dto.ProvisionUserRequest;
import com.example.taskmanager.dto.ProvisionUserResponse;
import com.example.taskmanager.dto.UserDto;
import com.example.taskmanager.entity.ChatMessage;
import com.example.taskmanager.repository.ChatMessageRepository;
import com.example.taskmanager.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:testdb;DB_CLOSE_DELAY=-1;MODE=MySQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.kafka.enabled=false",
        "spring.kafka.listener.auto-startup=false",
        "app.health-check.enabled=false",
        "app.services.email-enabled=false"
})
class TaskManagerApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ChatMessageRepository chatMessageRepository;

    @MockBean
    private AuthServiceClient authServiceClient;

    @Test
    void contextLoads() {
    }

    @Test
    void rbacAndTicketIsolationBetweenUsersAndAdmin() throws Exception {
        String aliceToken = jwtService.generateToken("alice@example.com", "USER", "Alice");
        String bobToken = jwtService.generateToken("bob@example.com", "USER", "Bob");
        String adminToken = jwtService.generateToken("srikanthy12866@gmail.com", "ADMIN", "Srikanth Admin");

        // 1. Unauthenticated requests to /my and /admin/all must be rejected with 401 JSON
        mockMvc.perform(get("/api/tickets/my"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
        mockMvc.perform(get("/api/tickets/admin/all"))
                .andExpect(status().isUnauthorized());

        // 2. Internal service key must NOT be accepted as a Bearer token
        mockMvc.perform(get("/api/tickets/admin/all")
                        .header("Authorization", "Bearer gs-internal-secret-token-987654321"))
                .andExpect(status().isUnauthorized());

        // 3. Alice submits a ticket (even if payload tries another email, authenticated email binds it!)
        MvcResult aliceRes = mockMvc.perform(post("/api/tickets")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"appSource":"Go-Seek","title":"Alice CPU Bug","description":"Clock frozen","userEmail":"spoof@example.com","userName":"Alice","priority":"HIGH","systemInfo":"secret-hw-dump"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userEmail").value("alice@example.com"))
                .andReturn();
        JsonNode aliceTicket = objectMapper.readTree(aliceRes.getResponse().getContentAsString());
        Long aliceTicketId = aliceTicket.get("id").asLong();
        String aliceCode = aliceTicket.get("ticketCode").asText();

        // 4. Bob submits a ticket
        mockMvc.perform(post("/api/tickets")
                        .header("Authorization", "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"appSource":"Portfolio","title":"Bob UI Issue","description":"Button misaligned","userEmail":"bob@example.com","userName":"Bob","priority":"LOW"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userEmail").value("bob@example.com"));

        // 5. Alice sees ONLY her own tickets via /api/tickets/my and /api/tickets
        mockMvc.perform(get("/api/tickets/my").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].title").value("Alice CPU Bug"));

        mockMvc.perform(get("/api/tickets").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        // 6. Regular user Alice is forbidden from /admin/all and status updates
        mockMvc.perform(get("/api/tickets/admin/all").header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/tickets/" + aliceTicketId + "/status")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isForbidden());

        // 7. Admin sees ALL users' tickets via /admin/all and /api/tickets, and can update status
        mockMvc.perform(get("/api/tickets/admin/all").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        mockMvc.perform(get("/api/tickets").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        mockMvc.perform(patch("/api/tickets/" + aliceTicketId + "/status")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        // 8. Public tracker masks reporter email and hides systemInfo
        mockMvc.perform(get("/api/tickets/track/" + aliceCode))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userEmail", containsString("***@example.com")))
                .andExpect(jsonPath("$.systemInfo", nullValue()));

        // 9. Health endpoint reports email configuration state
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailConfigured").value(false))
                .andExpect(jsonPath("$.emailProvider").value("none"));

        // 10. Admin notification test endpoint enforces RBAC and returns 502 when unconfigured
        mockMvc.perform(post("/api/admin/notifications/test"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/admin/notifications/test")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/notifications/test")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.provider").value("none"))
                .andExpect(jsonPath("$.delivered").value(false));

        // 11. Admin can highlight a ticket as TOP_ISSUE and all users can view it publicly (masked PII)
        mockMvc.perform(patch("/api/tickets/" + aliceTicketId + "/highlight")
                        .header("Authorization", "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"highlighted\":true,\"highlightLabel\":\"TOP_ISSUE\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/tickets/" + aliceTicketId + "/highlight")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"highlighted\":true,\"highlightLabel\":\"TOP_ISSUE\",\"resolvedVersion\":\"v1.0.2\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.highlighted").value(true))
                .andExpect(jsonPath("$.highlightLabel").value("TOP_ISSUE"))
                .andExpect(jsonPath("$.resolvedVersion").value("v1.0.2"));

        mockMvc.perform(get("/api/tickets/highlighted").param("source", "Go-Seek"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].ticketCode").value(aliceCode))
                .andExpect(jsonPath("$[0].highlighted").value(true))
                .andExpect(jsonPath("$[0].highlightLabel").value("TOP_ISSUE"))
                .andExpect(jsonPath("$[0].resolvedVersion").value("v1.0.2"))
                .andExpect(jsonPath("$[0].userEmail", containsString("***@example.com")))
                .andExpect(jsonPath("$[0].systemInfo", nullValue()));

        mockMvc.perform(get("/api/tickets/highlighted").param("source", "Portfolio"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        // 12. Admin dashboard analytics endpoint enforces RBAC and returns aggregated metrics
        mockMvc.perform(get("/api/admin/dashboard")
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/dashboard")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.totalTickets").value(2))
                .andExpect(jsonPath("$.summary.highlightedTickets").value(1))
                .andExpect(jsonPath("$.highlightedTickets", hasSize(1)))
                .andExpect(jsonPath("$.accessDetails.adminEmail").value("srikanthy12866@gmail.com"))
                .andExpect(jsonPath("$.applications", hasSize(4)));

        // 13. Admin can switch label to TOP_NOTED and later remove highlight
        mockMvc.perform(patch("/api/tickets/" + aliceTicketId + "/highlight")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"highlighted\":true,\"highlightLabel\":\"TOP_NOTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.highlightLabel").value("TOP_NOTED"));

        mockMvc.perform(patch("/api/tickets/" + aliceTicketId + "/highlight")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"highlighted\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.highlighted").value(false));

        mockMvc.perform(get("/api/tickets/highlighted"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void contactAcceptRejectAndEncryptedChatFlow() throws Exception {
        Instant clientCreatedAt = Instant.parse("2026-12-09T09:00:00Z");
        String adminToken = jwtService.generateToken("srikanthy12866@gmail.com", "ADMIN", "Srikanth Admin", 1L, clientCreatedAt);
        String newClientToken = jwtService.generateToken("newclient@example.com", "USER", "New Client", 55L, clientCreatedAt);

        // 1. Submit three contact inquiries publicly
        MvcResult c1 = mockMvc.perform(post("/api/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"New Client","email":"newclient@example.com","subject":"AI Partnership","message":"Let us build together."}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long newClientContactId = objectMapper.readTree(c1.getResponse().getContentAsString()).get("id").asLong();

        MvcResult c2 = mockMvc.perform(post("/api/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Existing User","email":"existing@example.com","subject":"Consulting","message":"Need architecture help."}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long existingContactId = objectMapper.readTree(c2.getResponse().getContentAsString()).get("id").asLong();

        MvcResult c3 = mockMvc.perform(post("/api/contact")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Declined Offer","email":"declined@example.com","subject":"Spam Offer","message":"Generic offer."}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        long rejectedContactId = objectMapper.readTree(c3.getResponse().getContentAsString()).get("id").asLong();

        // 2. Non-admin is forbidden from accepting or rejecting inquiries
        mockMvc.perform(post("/api/contact/" + newClientContactId + "/accept")
                        .header("Authorization", "Bearer " + newClientToken))
                .andExpect(status().isForbidden());

        // 3. Admin accepts inquiry for a user NOT present -> creates account and shares credentials
        when(authServiceClient.provisionUser(any(ProvisionUserRequest.class)))
                .thenReturn(new ProvisionUserResponse(
                        true,
                        "TempSecret#9921",
                        new UserDto(55L, "New Client", "newclient@example.com", "USER", clientCreatedAt)
                ));

        MvcResult acceptNew = mockMvc.perform(post("/api/contact/" + newClientContactId + "/accept")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userCreated").value(true))
                .andExpect(jsonPath("$.credentialsShared").value(true))
                .andExpect(jsonPath("$.contact.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.threadId").isNumber())
                .andReturn();
        long threadId = objectMapper.readTree(acceptNew.getResponse().getContentAsString()).get("threadId").asLong();

        // 4. Admin accepts inquiry for an ALREADY registered user -> does NOT share credentials
        when(authServiceClient.provisionUser(any(ProvisionUserRequest.class)))
                .thenReturn(new ProvisionUserResponse(
                        false,
                        null,
                        new UserDto(77L, "Existing User", "existing@example.com", "USER", clientCreatedAt)
                ));

        mockMvc.perform(post("/api/contact/" + existingContactId + "/accept")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userCreated").value(false))
                .andExpect(jsonPath("$.credentialsShared").value(false))
                .andExpect(jsonPath("$.contact.status").value("ACCEPTED"));

        // 5. Admin removes/rejects inquiry -> politely rejects and deletes record
        mockMvc.perform(post("/api/contact/" + rejectedContactId + "/reject")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.removed").value(true))
                .andExpect(jsonPath("$.action").value("REJECTED"));

        mockMvc.perform(get("/api/contact").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        // 6. Encrypted chat: user sends message -> stored encrypted in DB (no plaintext), decrypted on read
        String userPlaintext = "Hello Srikanth, excited to collaborate on the new system!";
        mockMvc.perform(post("/api/chat/my/messages")
                        .header("Authorization", "Bearer " + newClientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"" + userPlaintext + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message.content").value(userPlaintext))
                .andExpect(jsonPath("$.notifiedParties", hasSize(2)));

        List<ChatMessage> storedRows = chatMessageRepository.findByThreadIdOrderByCreatedAtAsc(threadId);
        assertFalse(storedRows.isEmpty());
        assertFalse(storedRows.get(0).getEncryptedContent().contains("collaborate"));

        // Admin sees unread notification, opens thread (decrypts), and replies
        mockMvc.perform(get("/api/chat/notifications/unread")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        mockMvc.perform(get("/api/chat/admin/threads/" + threadId + "/messages")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages", hasSize(1)))
                .andExpect(jsonPath("$.messages[0].content").value(userPlaintext));

        String adminReply = "Welcome aboard! Let us schedule our kickoff call.";
        mockMvc.perform(post("/api/chat/admin/threads/" + threadId + "/messages")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"" + adminReply + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.message.content").value(adminReply));

        // User sees unread count = 1, then reads decrypted thread (resets unread to 0)
        mockMvc.perform(get("/api/chat/notifications/unread")
                        .header("Authorization", "Bearer " + newClientToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));

        mockMvc.perform(get("/api/chat/my")
                        .header("Authorization", "Bearer " + newClientToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages", hasSize(2)))
                .andExpect(jsonPath("$.messages[1].content").value(adminReply));

        mockMvc.perform(get("/api/chat/admin/threads")
                        .header("Authorization", "Bearer " + newClientToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void perApiAssetAccessPermissionEnforcement() throws Exception {
        Instant now = Instant.now();

        // Admin with ONLY dashboard + admin tickets assets (no client assets, no contacts admin asset)
        String restrictedAdminToken = jwtService.generateToken(
                "srikanthy12866@gmail.com",
                "ADMIN",
                "Restricted Admin",
                1L,
                now,
                List.of("ADMIN"),
                List.of("asset:admin:dashboard", "asset:tickets:admin")
        );

        // Admin with BOTH admin and client asset permissions
        String dualAccessAdminToken = jwtService.generateToken(
                "srikanthy12866@gmail.com",
                "ADMIN",
                "Full Admin Client",
                1L,
                now,
                List.of("ADMIN", "CLIENT"),
                List.of("asset:admin:dashboard", "asset:tickets:admin", "asset:tickets:client", "asset:chat:client")
        );

        // Client with ONLY tickets client asset (no chat client asset)
        String ticketsOnlyClientToken = jwtService.generateToken(
                "clientonly@example.com",
                "CLIENT",
                "Client Only",
                88L,
                now,
                List.of("CLIENT"),
                List.of("asset:tickets:client")
        );

        // Restricted admin: allowed on dashboard & admin tickets, denied on contacts & client APIs
        mockMvc.perform(get("/api/admin/dashboard").header("Authorization", "Bearer " + restrictedAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessDetails.hasAdminAccess").value(true))
                .andExpect(jsonPath("$.accessDetails.hasClientAccess").value(false));

        mockMvc.perform(get("/api/tickets/admin/all").header("Authorization", "Bearer " + restrictedAdminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/contact").header("Authorization", "Bearer " + restrictedAdminToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/tickets/my").header("Authorization", "Bearer " + restrictedAdminToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/chat/my").header("Authorization", "Bearer " + restrictedAdminToken))
                .andExpect(status().isForbidden());

        // Dual-access admin (ADMIN + CLIENT): allowed on BOTH admin and client APIs
        mockMvc.perform(get("/api/admin/dashboard").header("Authorization", "Bearer " + dualAccessAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessDetails.hasAdminAccess").value(true))
                .andExpect(jsonPath("$.accessDetails.hasClientAccess").value(true));

        mockMvc.perform(get("/api/tickets/my").header("Authorization", "Bearer " + dualAccessAdminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/chat/my").header("Authorization", "Bearer " + dualAccessAdminToken))
                .andExpect(status().isOk());

        // Tickets-only client: allowed on /api/tickets/my, denied on /api/chat/my and /api/admin/dashboard
        mockMvc.perform(get("/api/tickets/my").header("Authorization", "Bearer " + ticketsOnlyClientToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/chat/my").header("Authorization", "Bearer " + ticketsOnlyClientToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/dashboard").header("Authorization", "Bearer " + ticketsOnlyClientToken))
                .andExpect(status().isForbidden());
    }
}
