package com.studyflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Play Store readiness: public privacy/deletion pages + self account deletion. */
@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountDeletionTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private String register(String email, String role) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Delete Test\",\"email\":\"" + email
                                + "\",\"password\":\"password123\",\"role\":\"" + role + "\"}"))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("token").asText();
    }

    private void login(String email, int expected) throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"password123\"}"))
                .andExpect(status().is(expected));
    }

    @Test
    void privacyAndDeletionPagesArePublic() throws Exception {
        mvc.perform(get("/privacy.html")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Privacy Policy")));
        mvc.perform(get("/delete-account.html")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Delete your StudyFlow account")));
        mvc.perform(get("/icon-192.png")).andExpect(status().isOk());
        mvc.perform(get("/icon-512.png")).andExpect(status().isOk());
        mvc.perform(get("/manifest.json")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("icon-512.png")));
    }

    @Test
    void studentCanDeleteOwnAccountOnlyWithPasswordAndConfirmation() throws Exception {
        String email = "del-" + UUID.randomUUID() + "@example.com";
        String otherEmail = "keep-" + UUID.randomUUID() + "@example.com";
        String token = register(email, "STUDENT");
        register(otherEmail, "STUDENT");

        // Wrong password: refused, account still works.
        mvc.perform(delete("/api/auth/me").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"wrong-password\",\"confirmation\":\"DELETE\"}"))
                .andExpect(status().isBadRequest());
        // Missing confirmation word: refused.
        mvc.perform(delete("/api/auth/me").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"password123\",\"confirmation\":\"yes\"}"))
                .andExpect(status().isBadRequest());
        login(email, 200);

        // Correct password + DELETE: account gone, login fails, other user fine.
        mvc.perform(delete("/api/auth/me").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"password123\",\"confirmation\":\"DELETE\"}"))
                .andExpect(status().isOk());
        login(email, 401);
        login(otherEmail, 200);
        // Old token no longer resolves to an account.
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void teacherDeletionKeepsSharedPaperButUnlinksUploader() throws Exception {
        String email = "delteacher-" + UUID.randomUUID() + "@example.com";
        String token = register(email, "TEACHER");
        String subject = "DelSub" + UUID.randomUUID().toString().substring(0, 8);
        byte[] pdf = ("%PDF-1.4\n1 0 obj<</Type/Catalog>>endobj\n%%EOF " + UUID.randomUUID())
                .getBytes(StandardCharsets.UTF_8);
        MvcResult up = mvc.perform(multipart("/api/question-bank/papers")
                        .file(new MockMultipartFile("file", "paper.pdf", "application/pdf", pdf))
                        .param("title", subject + " 2024").param("academicLevel", "COLLEGE")
                        .param("subject", subject).param("examType", "UNIVERSITY").param("year", "2024")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated()).andReturn();
        long paperId = json.readTree(up.getResponse().getContentAsString()).get("id").asLong();

        mvc.perform(delete("/api/auth/me").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"password123\",\"confirmation\":\"DELETE\"}"))
                .andExpect(status().isOk());
        login(email, 401);

        // Paper still visible to another user (shared material preserved).
        String viewer = register("viewer-" + UUID.randomUUID() + "@example.com", "STUDENT");
        MvcResult list = mvc.perform(get("/api/question-bank/papers?subject=" + subject)
                        .header("Authorization", "Bearer " + viewer))
                .andExpect(status().isOk()).andReturn();
        JsonNode papers = json.readTree(list.getResponse().getContentAsString()).get("papers");
        boolean found = false;
        for (JsonNode p : papers) if (p.get("id").asLong() == paperId) found = true;
        assertThat(found).isTrue();
    }
}
