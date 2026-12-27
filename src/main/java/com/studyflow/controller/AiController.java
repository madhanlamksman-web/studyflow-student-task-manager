package com.studyflow.controller;

import com.studyflow.dto.Dtos;
import com.studyflow.security.JwtAuthFilter;
import com.studyflow.model.AiContentReport;
import com.studyflow.model.Student;
import com.studyflow.repository.AiContentReportRepository;
import com.studyflow.repository.StudentRepository;
import com.studyflow.service.AiService;
import com.studyflow.service.PaperFinderService;
import com.studyflow.exception.ApiExceptions;
import java.util.List;
import java.util.Set;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * AI features. Like every /api/** endpoint except login/register, these
 * need a valid JWT (enforced in SecurityConfig), and every answer is
 * based only on the logged-in student's own data.
 */
@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final AiService ai;
    private final PaperFinderService paperFinder;
    private final AiContentReportRepository reports;
    private final StudentRepository students;
    private static final Set<String> REPORT_REASONS = Set.of(
            "OFFENSIVE", "WRONG", "UNSAFE", "PRIVATE", "OTHER");

    public AiController(AiService ai, AiContentReportRepository reports,
                        StudentRepository students, PaperFinderService paperFinder) {
        this.ai = ai;
        this.paperFinder = paperFinder;
        this.reports = reports;
        this.students = students;
    }

    /** Report an AI answer without leaving the app (Play AI-content policy). */
    @PostMapping("/report")
    public Dtos.AiReportDto report(@Valid @RequestBody Dtos.AiReportRequest request) {
        if (!REPORT_REASONS.contains(request.reason())) {
            throw new ApiExceptions.BadRequest("Please choose a valid reason");
        }
        Student reporter = students.findById(JwtAuthFilter.currentStudentId())
                .orElseThrow(() -> new ApiExceptions.Unauthorized("Please log in again"));
        AiContentReport report = new AiContentReport();
        report.setReportedBy(reporter);
        report.setReason(request.reason());
        report.setDetails(blankToNull(request.details()));
        report.setQuestion(blankToNull(request.question()));
        report.setAnswer(request.answer().trim());
        return toDto(reports.save(report));
    }

    /** Admin-only list so reports can be reviewed and used to improve safety. */
    @GetMapping("/admin/reports")
    public List<Dtos.AiReportDto> adminReports() {
        Student current = students.findById(JwtAuthFilter.currentStudentId())
                .orElseThrow(() -> new ApiExceptions.Unauthorized("Please log in again"));
        if (current.getRole() != Student.Role.ADMIN) {
            throw new ApiExceptions.Forbidden("Admin only");
        }
        return reports.findAllByOrderByCreatedAtDesc().stream().map(AiController::toDto).toList();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static Dtos.AiReportDto toDto(AiContentReport r) {
        return new Dtos.AiReportDto(r.getId(), r.getReportedBy().getName(), r.getReason(),
                r.getDetails(), r.getQuestion(), r.getAnswer(), r.getStatus().name(), r.getCreatedAt());
    }

    /** AI Study Assistant — ask a doubt, get an answer in simple English.
     *  A clear question-paper request ("I want CS3451 question paper") is
     *  answered from the real Question Bank with paper cards and does not
     *  consume the daily AI question quota. */
    @PostMapping("/ask")
    public Dtos.AiAskResponse ask(@Valid @RequestBody Dtos.AiAskRequest request) {
        Dtos.AiAskResponse paper = paperFinder.find(request.question());
        if (paper != null) return paper;
        return ai.ask(JwtAuthFilter.currentStudentId(), request.question(),
                request.previousQuestion(), request.previousAnswer());
    }

    /**
     * Explain an uploaded photo (PNG/JPG/WebP, max 5 MB) with Gemini
     * vision. Question is optional; language/length/diagram wishes in the
     * question text are followed. Photo is not stored.
     */
    @PostMapping(value = "/explain-image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Dtos.AiAskResponse explainImage(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "question", required = false) String question)
            throws IOException {
        return ai.explainImage(JwtAuthFilter.currentStudentId(),
                file == null ? null : file.getBytes(),
                file == null ? null : file.getContentType(), question);
    }

    /** AI study-plan maker. Body is optional: {examDate, hoursPerDay}. */
    @PostMapping("/study-plan")
    public Dtos.AiStudyPlanResponse studyPlan(
            @Valid @RequestBody(required = false) Dtos.AiStudyPlanRequest request) {
        Dtos.AiStudyPlanRequest req = request == null
                ? new Dtos.AiStudyPlanRequest(null, null) : request;
        return ai.studyPlan(JwtAuthFilter.currentStudentId(), req.examDate(), req.hoursPerDay());
    }

    /** Smart suggestions based on the student's real tasks. */
    @GetMapping("/suggestions")
    public Dtos.AiSuggestionsResponse suggestions() {
        return ai.suggestions(JwtAuthFilter.currentStudentId());
    }
}
