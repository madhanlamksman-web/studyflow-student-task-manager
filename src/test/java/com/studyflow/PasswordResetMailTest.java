package com.studyflow;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Password-reset email delivery: Gmail SMTP sender is mocked, so no real
 * email is sent. Proves the reset link is emailed to the account owner,
 * unknown emails get the identical generic response and no email, and the
 * raw token never appears in the API response.
 */
@SpringBootTest(properties = {
        "AI_API_KEY=",
        "spring.mail.username=sender@studyflow.test",
        "spring.mail.password=test-app-password",
        "app.base-url=https://studyflow.example.test"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PasswordResetMailTest {

    @Autowired MockMvc mvc;
    @MockBean JavaMailSender mailSender;

    private String register() throws Exception {
        String email = "resetmail-" + UUID.randomUUID() + "@college.edu";
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Reset Mail\",\"email\":\"%s\",\"password\":\"password123\",\"role\":\"STUDENT\"}"
                                .formatted(email)))
                .andExpect(status().isCreated());
        return email;
    }

    private MvcResult forgot(String email) throws Exception {
        return mvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\"}".formatted(email)))
                .andExpect(status().isOk()).andReturn();
    }

    @Test
    void resetEmailSentToAccountOwnerWithWorkingLink() throws Exception {
        String email = register();
        MvcResult known = forgot(email);

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, times(1)).send(captor.capture());
        SimpleMailMessage sent = captor.getValue();
        assertThat(sent.getTo()).containsExactly(email);
        assertThat(sent.getFrom()).isEqualTo("sender@studyflow.test");
        assertThat(sent.getSubject()).contains("Reset your StudyFlow password");
        assertThat(sent.getText())
                .contains("https://studyflow.example.test/?resetToken=")
                .contains("expires in 1 hour")
                .contains("ignore this email");

        // The emailed token actually resets the password.
        String link = sent.getText().lines()
                .filter(l -> l.contains("?resetToken=")).findFirst().orElseThrow().trim();
        String rawToken = link.substring(link.indexOf("resetToken=") + "resetToken=".length());
        assertThat(rawToken).isNotBlank();
        // Token is in the email only, never in the API response.
        assertThat(known.getResponse().getContentAsString()).doesNotContain(rawToken);
        assertThat(known.getResponse().getContentAsString())
                .contains("check your email inbox and spam folder");
        mvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"%s\",\"newPassword\":\"newpassword456\"}".formatted(rawToken)))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"newpassword456\"}".formatted(email)))
                .andExpect(status().isOk());
    }

    @Test
    void unknownEmailGetsSameGenericResponseAndNoEmail() throws Exception {
        String email = register();
        MvcResult known = forgot(email);
        verify(mailSender, times(1)).send(org.mockito.ArgumentMatchers.any(SimpleMailMessage.class));

        MvcResult unknown = forgot("nobody-" + UUID.randomUUID() + "@college.edu");
        // Identical generic response (anti-enumeration), still only 1 email.
        assertThat(unknown.getResponse().getContentAsString())
                .isEqualTo(known.getResponse().getContentAsString());
        assertThat(unknown.getResponse().getContentAsString()).doesNotContain("resetToken");
        verify(mailSender, times(1)).send(org.mockito.ArgumentMatchers.any(SimpleMailMessage.class));
        verify(mailSender, never()).send(org.mockito.ArgumentMatchers.any(
                org.springframework.mail.javamail.MimeMessagePreparator.class));
    }
}
