package com.studyflow;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import java.util.UUID;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest(properties="AI_API_KEY=") @AutoConfigureMockMvc @ActiveProfiles("test")
class AiReportTest {
 @Autowired MockMvc mvc; @Autowired ObjectMapper json;
 private String register() throws Exception {
  String email="aireport-"+UUID.randomUUID()+"@example.com";
  var r=mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
   .content("{\"name\":\"Report Test\",\"email\":\""+email+"\",\"password\":\"password123\",\"role\":\"STUDENT\"}"))
   .andExpect(status().isCreated()).andReturn();
  return json.readTree(r.getResponse().getContentAsString()).get("token").asText();
 }
 @Test void studentCanReportAiAnswerAndAdminListIsProtected() throws Exception {
  String token=register();
  mvc.perform(post("/api/ai/report").header("Authorization","Bearer "+token)
   .contentType(MediaType.APPLICATION_JSON)
   .content("{\"reason\":\"OFFENSIVE\",\"details\":\"bad answer\",\"question\":\"q\",\"answer\":\"reported answer\"}"))
   .andExpect(status().isOk()).andExpect(jsonPath("$.reason").value("OFFENSIVE"))
   .andExpect(jsonPath("$.status").value("OPEN"));
  mvc.perform(post("/api/ai/report").header("Authorization","Bearer "+token)
   .contentType(MediaType.APPLICATION_JSON)
   .content("{\"reason\":\"BAD\",\"answer\":\"x\"}")).andExpect(status().isBadRequest());
  mvc.perform(get("/api/ai/admin/reports").header("Authorization","Bearer "+token))
   .andExpect(status().isForbidden());
  mvc.perform(post("/api/ai/report").contentType(MediaType.APPLICATION_JSON)
   .content("{\"reason\":\"WRONG\",\"answer\":\"x\"}")).andExpect(status().isUnauthorized());
  mvc.perform(get("/index.html")).andExpect(status().isOk())
   .andExpect(content().string(org.hamcrest.Matchers.containsString("Report AI answer")));
 }
}
