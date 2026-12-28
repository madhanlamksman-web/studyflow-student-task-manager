package com.studyflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.dto.Dtos;
import com.studyflow.service.CgpaService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "AI_API_KEY=")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CgpaResultSheetTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired CgpaService cgpa;

    private static Dtos.ResultRowDto row(int sem, String code, String grade, double credits) {
        return new Dtos.ResultRowDto(null, sem, code, null, grade,
                CgpaService.isPass(grade) ? "PASS" : "FAIL", credits, true,
                CgpaService.gradePoints(grade));
    }

    @Test
    void gradePointsFollowAnnaUniversityScale() {
        assertThat(CgpaService.gradePoints("O")).isEqualTo(10);
        assertThat(CgpaService.gradePoints("A+")).isEqualTo(9);
        assertThat(CgpaService.gradePoints("A")).isEqualTo(8);
        assertThat(CgpaService.gradePoints("B+")).isEqualTo(7);
        assertThat(CgpaService.gradePoints("B")).isEqualTo(6);
        assertThat(CgpaService.gradePoints("C")).isEqualTo(5);
        assertThat(CgpaService.gradePoints("U")).isZero();
        assertThat(CgpaService.gradePoints("RA")).isZero();
    }

    @Test
    void semesterGpaMathKnownExample() {
        // CSE semester 4 shape: 22 credits, 175.5 grade points -> 7.98
        List<Dtos.ResultRowDto> rows = List.of(
                row(4, "CS3452", "B+", 3), row(4, "CS3491", "A", 4),
                row(4, "CS3492", "A+", 3), row(4, "CS3401", "B", 4),
                row(4, "CS3451", "O", 3), row(4, "GE3451", "A", 2),
                row(4, "CS3461", "A+", 1.5), row(4, "CS3481", "A", 1.5));
        assertThat(CgpaService.weightedGpa(rows)).isEqualTo(7.98);
    }

    @Test
    void failedSubjectCountsZeroPointsButCreditsCount() {
        List<Dtos.ResultRowDto> rows = List.of(
                row(3, "CS3301", "O", 3), row(3, "CS3391", "U", 3));
        assertThat(CgpaService.weightedGpa(rows)).isEqualTo(5.0);
    }

    @Test
    void extractionParsingCleansRowsAndPrefillsKnownCreditsOnly() {
        String aiText = """
                Here are the rows:
                ```json
                [
                  {"semester":2,"subjectCode":"cs3251","subjectName":"Programming in C","grade":"A+","result":"PASS"},
                  {"semester":2,"subjectCode":"XX9999","subjectName":"Unknown Elective","grade":"B","result":"PASS"},
                  {"semester":2,"subjectCode":"CS3251","subjectName":"Duplicate","grade":"O","result":"PASS"},
                  {"semester":99,"subjectCode":"CS3271","subjectName":"Bad sem","grade":"A","result":"PASS"},
                  {"semester":2,"subjectCode":"CS3271","subjectName":"Bad grade","grade":"Z","result":"PASS"},
                  {"semester":"3","subjectCode":"CS3301","subjectName":"Data Structures","grade":"U","result":"FAIL"}
                ]
                ```
                """;
        List<Dtos.ResultRowDto> rows = cgpa.parseExtracted(aiText);
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).subjectCode()).isEqualTo("CS3251");
        assertThat(rows.get(0).credits()).isEqualTo(3.0);
        assertThat(rows.get(0).creditKnown()).isTrue();
        assertThat(rows.get(1).subjectCode()).isEqualTo("XX9999");
        assertThat(rows.get(1).credits()).isNull(); // never guessed
        assertThat(rows.get(1).creditKnown()).isFalse();
        assertThat(rows.get(2).result()).isEqualTo("FAIL");
        assertThat(cgpa.parseExtracted("no json here")).isEmpty();
        assertThat(cgpa.parseExtracted(null)).isEmpty();
    }

    @Test
    void saveValidationRejectsBadRows() {
        assertThatThrownBy(() -> CgpaService.validateInput(
                new Dtos.ResultRowInput(2, "CS3251", null, "A", null)))
                .hasMessageContaining("type the credit");
        assertThatThrownBy(() -> CgpaService.validateInput(
                new Dtos.ResultRowInput(0, "CS3251", null, "A", 3.0)))
                .hasMessageContaining("Semester");
        assertThatThrownBy(() -> CgpaService.validateInput(
                new Dtos.ResultRowInput(2, "bad code!", null, "A", 3.0)))
                .hasMessageContaining("subject code");
        assertThatThrownBy(() -> CgpaService.validateInput(
                new Dtos.ResultRowInput(2, "CS3251", null, "Z", 3.0)))
                .hasMessageContaining("Grade must be");
        assertThatThrownBy(() -> CgpaService.validateInput(
                new Dtos.ResultRowInput(2, "CS3251", null, "A", 3.3)))
                .hasMessageContaining("Credit");
        CgpaService.validateInput(new Dtos.ResultRowInput(2, "CS3251", "C", "A+", 3.0));
    }

    private String registerToken(String roleJson) throws Exception {
        String email = "cgpa-" + UUID.randomUUID() + "@college.edu";
        MvcResult result = mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Test Student\",\"email\":\"%s\",\"password\":\"password123\"%s}"
                                .formatted(email, roleJson)))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    @Test
    void saveListUpdateDeleteAndOwnership() throws Exception {
        String token = registerToken("");
        String auth = "Bearer " + token;
        String body = """
                {"rows":[
                  {"semester":2,"subjectCode":"CS3251","subjectName":"Programming in C","grade":"A+","credits":3},
                  {"semester":2,"subjectCode":"MA3251","subjectName":"Statistics","grade":"B","credits":4},
                  {"semester":3,"subjectCode":"CS3301","subjectName":"Data Structures","grade":"O","credits":3}
                ]}""";
        // Sem2 GPA = (27+24)/7 = 7.29, CGPA = (51+30)/10 = 8.10
        MvcResult saved = mvc.perform(post("/api/student/result-sheet/save")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(3))
                .andExpect(jsonPath("$.cgpa").value(8.1))
                .andExpect(jsonPath("$.totalCredits").value(10.0))
                .andReturn();
        JsonNode summary = json.readTree(saved.getResponse().getContentAsString());
        assertThat(summary.get("semesterGpas").get(0).get("gpa").asDouble()).isEqualTo(7.29);

        // Re-saving the same semester+code updates instead of duplicating.
        mvc.perform(post("/api/student/result-sheet/save")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rows\":[{\"semester\":3,\"subjectCode\":\"CS3301\","
                                + "\"subjectName\":\"Data Structures\",\"grade\":\"A\",\"credits\":3}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(3))
                .andExpect(jsonPath("$.cgpa").value(7.5));

        // Another student sees none of these rows and cannot delete them.
        String other = "Bearer " + registerToken("");
        mvc.perform(get("/api/student/result-sheet").header("Authorization", other))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(0));
        long id = summary.get("entries").get(0).get("id").asLong();
        mvc.perform(delete("/api/student/result-sheet/" + id).header("Authorization", other))
                .andExpect(status().isNotFound());

        // Owner can delete.
        mvc.perform(delete("/api/student/result-sheet/" + id).header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(2));

        // Anonymous is blocked, missing credit is rejected.
        mvc.perform(get("/api/student/result-sheet")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/student/result-sheet/save")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rows\":[{\"semester\":2,\"subjectCode\":\"XX9999\",\"grade\":\"A\"}]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void teacherCannotUseResultSheetAndFakeFileRejected() throws Exception {
        String teacher = "Bearer " + registerToken(",\"role\":\"TEACHER\"");
        mvc.perform(get("/api/student/result-sheet").header("Authorization", teacher))
                .andExpect(status().isForbidden());

        String student = "Bearer " + registerToken("");
        MockMultipartFile fake = new MockMultipartFile(
                "file", "result.pdf", "application/pdf", "not a real pdf".getBytes());
        mvc.perform(multipart("/api/student/result-sheet/extract").file(fake)
                        .header("Authorization", student))
                .andExpect(status().isBadRequest());

        // Real PDF magic bytes pass the file check; with no AI key in tests
        // the response honestly says AI reading is unavailable.
        MockMultipartFile real = new MockMultipartFile(
                "file", "result.pdf", "application/pdf", "%PDF-1.7 fake body".getBytes());
        mvc.perform(multipart("/api/student/result-sheet/extract").file(real)
                        .header("Authorization", student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiPowered").value(false))
                .andExpect(jsonPath("$.rows.length()").value(0));
    }
}
