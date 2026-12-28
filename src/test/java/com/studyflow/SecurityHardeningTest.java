package com.studyflow;

import com.studyflow.service.FileSignatures;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SecurityHardeningTest {

    @Autowired MockMvc mvc;

    @Test
    void securityHeadersPresent() throws Exception {
        mvc.perform(get("/").secure(true))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy",
                        org.hamcrest.Matchers.containsString("default-src 'self'")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().exists("Strict-Transport-Security"))
                .andExpect(header().exists("Permissions-Policy"))
                .andExpect(header().string("Referrer-Policy", "same-origin"));
    }

    @Test
    void invalidInputsRejected() throws Exception {
        String[][] bad = {
            {"{\"name\":\"\",\"email\":\"a@b.edu\",\"password\":\"password123\"}", "empty name"},
            {"{\"name\":\"12345\",\"email\":\"a@b.edu\",\"password\":\"password123\"}", "numbers-only name"},
            {"{\"name\":\"Madhan\",\"email\":\"not-an-email\",\"password\":\"password123\"}", "bad email"},
            {"{\"name\":\"Madhan\",\"email\":\"a@b.edu\",\"password\":\"short\"}", "short password"},
            {"{\"name\":\"Madhan\",\"email\":\"\",\"password\":\"password123\"}", "empty email"},
        };
        for (String[] c : bad) {
            mvc.perform(post("/api/auth/register")
                            .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(c[0]))
                    .andExpect(status().isBadRequest());
        }
        // Duplicate email -> 409
        String email = "dup-" + java.util.UUID.randomUUID() + "@college.edu";
        String body = "{\"name\":\"Madhan\",\"email\":\"%s\",\"password\":\"password123\"}".formatted(email);
        mvc.perform(post("/api/auth/register")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/auth/register")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict());
        // Empty login fields -> 400
        mvc.perform(post("/api/auth/login")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void fileSignaturesRejectFakeFiles() {
        assertThat(FileSignatures.matches("%PDF-1.4 hello world".getBytes(), "application/pdf")).isTrue();
        assertThat(FileSignatures.matches("<html>evil script</html>".getBytes(), "application/pdf")).isFalse();
        assertThat(FileSignatures.matches("MZ executable bytes here".getBytes(), "image/png")).isFalse();
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 0};
        assertThat(FileSignatures.matches(png, "image/png")).isTrue();
        assertThat(FileSignatures.matches(png, "application/pdf")).isFalse();
    }
}
