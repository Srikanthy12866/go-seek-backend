package com.example.taskmanager.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class EmailServiceTest {

    @Test
    void resendIsSelectedInAutoModeWhenResendKeyIsSet() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        EmailService service = new EmailService(
                null,
                "srikanthy12866@gmail.com",
                "srikanthy12866@gmail.com",
                "",
                "auto",
                "",
                "Go-Seek Notifications",
                "test-key",
                "onboarding@resend.dev",
                "",
                restClient
        );

        assertTrue(service.isEmailConfigured());
        assertEquals("resend", service.getProvider());

        server.expect(requestTo("https://api.resend.com/emails"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(jsonPath("$.to[0]").value("srikanthy12866@gmail.com"))
                .andExpect(jsonPath("$.from").value("Go-Seek Notifications <onboarding@resend.dev>"))
                .andExpect(jsonPath("$.reply_to").value("admin@x"))
                .andRespond(withSuccess("{\"id\":\"x\"}", MediaType.APPLICATION_JSON));

        EmailService.DeliveryResult result = service.sendTestNotification("admin@x");

        assertTrue(result.delivered());
        assertEquals("resend", result.provider());
        server.verify();
    }

    @Test
    void brevoIsSelectedInAutoModeWhenOnlyBrevoKeyIsSet() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        EmailService service = new EmailService(
                null,
                "srikanthy12866@gmail.com",
                "srikanthy12866@gmail.com",
                "",
                "auto",
                "srikanthy12866@gmail.com",
                "Go-Seek Notifications",
                "",
                "onboarding@resend.dev",
                "brevo-secret",
                restClient
        );

        assertTrue(service.isEmailConfigured());
        assertEquals("brevo", service.getProvider());

        server.expect(requestTo("https://api.brevo.com/v3/smtp/email"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", "brevo-secret"))
                .andExpect(jsonPath("$.sender.email").value("srikanthy12866@gmail.com"))
                .andExpect(jsonPath("$.to[0].email").value("srikanthy12866@gmail.com"))
                .andRespond(withStatus(HttpStatus.CREATED));

        EmailService.DeliveryResult result = service.sendTestNotification("admin@x");

        assertTrue(result.delivered());
        assertEquals("brevo", result.provider());
        server.verify();
    }

    @Test
    void providerErrorReturnsFalseWithoutThrowing() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        EmailService service = new EmailService(
                null,
                "srikanthy12866@gmail.com",
                "srikanthy12866@gmail.com",
                "",
                "resend",
                "",
                "Go-Seek Notifications",
                "bad-key",
                "onboarding@resend.dev",
                "",
                restClient
        );

        server.expect(requestTo("https://api.resend.com/emails"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        EmailService.DeliveryResult result = service.sendTestNotification("admin@x");

        assertFalse(result.delivered());
        assertEquals("resend", result.provider());
        server.verify();
    }

    @Test
    void noCredentialsDisablesEmailDelivery() {
        EmailService service = new EmailService(
                null,
                "srikanthy12866@gmail.com",
                "srikanthy12866@gmail.com",
                "",
                "auto",
                "",
                "Go-Seek Notifications",
                "",
                "onboarding@resend.dev",
                "",
                RestClient.builder().build()
        );

        assertFalse(service.isEmailConfigured());
        assertEquals("none", service.getProvider());

        EmailService.DeliveryResult result = service.sendTestNotification("admin@x");

        assertFalse(result.delivered());
        assertEquals("none", result.provider());
    }
}
