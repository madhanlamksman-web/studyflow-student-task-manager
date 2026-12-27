package com.studyflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.service.PaperFinderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * AI Question Paper Finder: asking the AI Assistant for a paper searches
 * the real Question Bank and returns cards. Normal doubts still go to the
 * AI path, students can search but still cannot upload. H2 only, no AI key.
 */
@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AiPaperFinderTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private String register(String role) throws Exception {
        String email = "finder-" + UUID.randomUUID() + "@college.edu";
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Finder User\",\"email\":\"%s\",\"password\":\"password123\",\"role\":\"%s\"}"
                                .formatted(email, role)))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("token").asText();
    }

    private long upload(String token, String title, String level, String subject,
                        String code, Integer classLevel, String board, int year) throws Exception {
        byte[] pdf = ("%PDF-1.4 finder " + UUID.randomUUID()).getBytes();
        MockMultipartFile file = new MockMultipartFile("file", "paper.pdf", "application/pdf", pdf);
        var req = multipart("/api/question-bank/papers").file(file)
                .param("title", title).param("academicLevel", level)
                .param("subject", subject).param("examType", "UNIVERSITY")
                .param("year", String.valueOf(year))
                .header("Authorization", "Bearer " + token);
        if (code != null) req.param("subjectCode", code);
        if (classLevel != null) req.param("classLevel", String.valueOf(classLevel));
        if (board != null) req.param("board", board);
        MvcResult r = mvc.perform(req).andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).get("id").asLong();
    }

    private JsonNode ask(String token, String question) throws Exception {
        MvcResult r = mvc.perform(post("/api/ai/ask").contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", "Bearer " + token)
                        .content(json.writeValueAsString(
                                java.util.Map.of("question", question))))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(r.getResponse().getContentAsString());
    }

    @Test
    void intentAndCodeExtraction() {
        assertThat(PaperFinderService.isPaperRequest("I want CS3451 question paper")).isTrue();
        assertThat(PaperFinderService.isPaperRequest("Class 12 Tamil question paper venum")).isTrue();
        assertThat(PaperFinderService.isPaperRequest("Anna University Data Structures paper")).isTrue();
        assertThat(PaperFinderService.isPaperRequest("Explain data structures")).isFalse();
        assertThat(PaperFinderService.isPaperRequest("What is a question paper pattern?")).isFalse();
        assertThat(PaperFinderService.extractCode("i want cs 3451 paper")).isEqualTo("CS3451");
        var parsed = PaperFinderService.parse("Class 12 Tamil question paper");
        assertThat(parsed.classLevel()).isEqualTo(12);
        assertThat(parsed.subject()).isEqualTo("tamil");
    }

    @Test
    void studentFindsPaperByCodeExactFirstAndByClassSubject() throws Exception {
        String teacher = register("TEACHER");
        // Similar code uploaded first; exact CS3451 must still rank first.
        upload(teacher, "CS3451 Related Notes Paper 2025", "COLLEGE", "Other Subject",
                "CS3401", null, null, 2025);
        long exact = upload(teacher, "CS3451 Data Structures 2024", "COLLEGE",
                "Data Structures", "CS3451", null, null, 2024);
        long tamil12 = upload(teacher, "Class 12 Tamil 2025", "SCHOOL", "Tamil",
                null, 12, "Tamil Nadu State Board", 2025);
        upload(teacher, "Class 12 English 2025", "SCHOOL", "English",
                null, 12, "Tamil Nadu State Board", 2025);

        String student = register("STUDENT");
        JsonNode byCode = ask(student, "I want CS3451 question paper");
        assertThat(byCode.get("paperSearch").asBoolean()).isTrue();
        assertThat(byCode.get("papers").size()).isGreaterThan(0);
        assertThat(byCode.get("papers").get(0).get("id").asLong()).isEqualTo(exact);
        assertThat(byCode.get("papers").get(0).get("subjectCode").asText()).isEqualTo("CS3451");

        JsonNode byClass = ask(student, "Class 12 Tamil question paper venum");
        assertThat(byClass.get("paperSearch").asBoolean()).isTrue();
        assertThat(byClass.get("papers").get(0).get("id").asLong()).isEqualTo(tamil12);
        assertThat(byClass.get("papers").get(0).get("classLevel").asInt()).isEqualTo(12);

        JsonNode bySubject = ask(student, "Anna University Data Structures paper");
        assertThat(bySubject.get("papers").get(0).get("id").asLong()).isEqualTo(exact);
    }

    @Test
    void noMatchSaysNotAvailableAndNormalQuestionUnaffected() throws Exception {
        String student = register("STUDENT");
        JsonNode none = ask(student, "I want ZZ9999 question paper");
        assertThat(none.get("paperSearch").asBoolean()).isTrue();
        assertThat(none.get("answer").asText()).contains("not available");
        // Similar papers for an unknown code must share the code prefix,
        // never random papers whose title merely contains those letters.
        none.get("papers").forEach(p -> assertThat(
                p.get("subjectCode").isNull() ? "" : p.get("subjectCode").asText())
                .startsWith("ZZ"));

        JsonNode normal = ask(student, "Explain what a Java class is");
        assertThat(normal.get("paperSearch").asBoolean()).isFalse();
        assertThat(normal.get("papers").size()).isEqualTo(0);
        assertThat(normal.get("answer").asText()).isNotBlank();
    }

    @Test
    void authRequiredAndStudentStillCannotUpload() throws Exception {
        mvc.perform(post("/api/ai/ask").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"I want CS3451 question paper\"}"))
                .andExpect(status().isUnauthorized());

        String student = register("STUDENT");
        MockMultipartFile file = new MockMultipartFile("file", "paper.pdf",
                "application/pdf", "%PDF-1.4 student".getBytes());
        mvc.perform(multipart("/api/question-bank/papers").file(file)
                        .param("title", "Student paper").param("academicLevel", "COLLEGE")
                        .param("subject", "Tamil").param("examType", "UNIVERSITY")
                        .param("year", "2025")
                        .header("Authorization", "Bearer " + student))
                .andExpect(status().isForbidden());
    }
}
