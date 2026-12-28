package com.studyflow.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.dto.Dtos;
import com.studyflow.exception.ApiExceptions;
import com.studyflow.model.ResultEntry;
import com.studyflow.model.Student;
import com.studyflow.repository.ResultEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Anna University result-sheet CGPA.
 *
 * Flow: student uploads a result sheet photo/PDF, Gemini vision reads the
 * rows (semester, subject code, grade, result), the student checks and
 * corrects every row in an editable table, then saves. Nothing is saved
 * from the AI read directly.
 *
 * Grade points (Anna University 10-point scale): O=10, A+=9, A=8, B+=7,
 * B=6, C=5, U/RA=0. A failed subject (U/RA) counts 0 points but its
 * credits still count in the GPA/CGPA denominator until the student
 * passes it in a re-appear exam and updates the grade here.
 *
 * Credits: the result sheet does not print credits. Known B.E. CSE
 * Regulation 2021 subject codes are prefilled from the curriculum list
 * below, but the value stays editable and the student must confirm it.
 * Other codes get the standard Regulation 2021 pattern credit (elective 3,
 * lab 1.5/2, theory 3, mandatory 0). Every credit stays editable and the
 * student confirms it before saving.
 */
@Service
public class CgpaService {

    static final int MAX_FILE_BYTES = 5 * 1024 * 1024;
    static final int MAX_ROWS = 100;
    static final int MAX_FILES = 8;
    static final int MAX_EXTRACT_PER_DAY = 20;
    private static final Set<String> GRADES = Set.of("O", "A+", "A", "B+", "B", "C", "U", "RA");
    private static final Pattern CODE = Pattern.compile("(?=.*[A-Z])(?=.*\\d)[A-Z0-9]{4,10}");
    private static final Set<String> FILE_TYPES = Set.of(
            "image/png", "image/jpeg", "image/jpg", "image/webp", "application/pdf");

    /**
     * B.E. Computer Science and Engineering, Anna University Regulation 2021
     * curriculum credits (semesters 1-8 core subjects). Prefill only — the
     * student sees and can change every credit before saving. Electives and
     * other departments are intentionally absent: no guessing.
     */
    static final Map<String, Double> KNOWN_CREDITS = buildKnownCredits();

    private static Map<String, Double> buildKnownCredits() {
        Map<String, Double> m = new LinkedHashMap<>();
        // Semester 1
        m.put("HS3151", 3.0); m.put("HS3152", 3.0); m.put("MA3151", 4.0);
        m.put("PH3151", 3.0); m.put("CY3151", 3.0); m.put("GE3151", 3.0);
        m.put("GE3152", 1.0); m.put("GE3171", 2.0); m.put("BS3171", 2.0);
        m.put("GE3172", 1.0);
        // Semester 2
        m.put("GE3272", 2.0); // Communication Laboratory / Foreign Language
        m.put("HS3251", 2.0); m.put("HS3252", 2.0); m.put("MA3251", 4.0);
        m.put("PH3256", 3.0); m.put("BE3251", 3.0); m.put("GE3251", 4.0);
        m.put("CS3251", 3.0); m.put("GE3252", 1.0); m.put("GE3271", 2.0);
        m.put("CS3271", 2.0);
        // Semester 3
        m.put("MA3354", 4.0); m.put("CS3351", 4.0); m.put("CS3352", 3.0);
        m.put("CS3301", 3.0); m.put("CS3391", 3.0); m.put("CS3311", 1.5);
        m.put("CS3381", 1.5); m.put("CS3361", 2.0); m.put("GE3361", 1.0);
        // Semester 4
        m.put("CS3452", 3.0); m.put("CS3491", 4.0); m.put("CS3492", 3.0);
        m.put("CS3401", 4.0); m.put("CS3451", 3.0); m.put("GE3451", 2.0);
        m.put("CS3461", 1.5); m.put("CS3481", 1.5);
        // Semester 5
        m.put("CS3591", 4.0); m.put("CS3501", 4.0); m.put("CB3491", 3.0);
        m.put("CS3551", 3.0);
        // Semester 6
        m.put("CCS356", 4.0); m.put("CS3691", 4.0);
        // Semester 7
        m.put("GE3791", 2.0); m.put("CS3711", 2.0);
        // Semester 8
        m.put("CS3811", 10.0);
        // Non-credit mandatory / induction courses shown on result sheets.
        // They must not change GPA/CGPA, so credit is exactly 0.
        m.put("NMT113", 0.0); m.put("IP3151", 0.0);
        // Common related-branch core subjects (Regulation 2021)
        m.put("AD3491", 3.0); m.put("CB3591", 3.0);
        m.put("IT3501", 3.0); m.put("IT3511", 2.0);
        return Map.copyOf(m);
    }

    private final ResultEntryRepository entries;
    private final AuthService auth;
    private final AiService ai;
    private final ObjectMapper json;
    private final SlidingWindowRateLimiter limiter;

    public CgpaService(ResultEntryRepository entries, AuthService auth, AiService ai,
                       ObjectMapper json, SlidingWindowRateLimiter limiter) {
        this.entries = entries;
        this.auth = auth;
        this.ai = ai;
        this.json = json;
        this.limiter = limiter;
    }

    /* ---------------- grade math (pure, unit-tested) ---------------- */

    public static int gradePoints(String grade) {
        if (grade == null) return 0;
        return switch (grade.trim().toUpperCase()) {
            case "O" -> 10;
            case "A+" -> 9;
            case "A" -> 8;
            case "B+" -> 7;
            case "B" -> 6;
            case "C" -> 5;
            default -> 0; // U, RA and anything unknown
        };
    }

    public static boolean isPass(String grade) {
        return grade != null && !grade.trim().equalsIgnoreCase("U")
                && !grade.trim().equalsIgnoreCase("RA");
    }

    /** Credit-weighted GPA. Failed rows add credits with 0 points. */
    public static double weightedGpa(List<Dtos.ResultRowDto> rows) {
        double credits = rows.stream().mapToDouble(r -> r.credits() == null ? 0 : r.credits()).sum();
        if (credits <= 0) return 0;
        double points = rows.stream()
                .mapToDouble(r -> gradePoints(r.grade()) * (r.credits() == null ? 0 : r.credits()))
                .sum();
        return round2(points / credits);
    }

    static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    public static Double knownCredit(String subjectCode) {
        if (subjectCode == null) return null;
        return KNOWN_CREDITS.get(subjectCode.trim().toUpperCase());
    }

    /**
     * Best-known Regulation 2021 credit for codes not in the exact list.
     * Professional/open electives carry 3 credits in the curriculum;
     * laboratory codes ending 11/61/81 are usually 1.5 and 71/72 are 2;
     * mandatory/induction courses are non-credit; other theory subjects
     * are usually 3 (mathematics 4). Always shown editable for the
     * student to confirm before saving — never hidden or locked.
     */
    public static Double autoCredit(String subjectCode) {
        if (subjectCode == null) return null;
        String code = subjectCode.trim().toUpperCase().replaceAll("[\\s-]", "");
        Double exact = KNOWN_CREDITS.get(code);
        if (exact != null) return exact;
        if (!CODE.matcher(code).matches()) return null;
        if (code.startsWith("NM") || code.startsWith("MC") || code.startsWith("IP")) return 0.0;
        if (code.matches("CCS3\\d\\d") || code.matches("CCW3\\d\\d")
                || code.matches("O[A-Z]{2}3\\d\\d")) return 3.0; // electives
        if (code.endsWith("11") || code.endsWith("61") || code.endsWith("81")) return 1.5; // labs
        if (code.endsWith("71") || code.endsWith("72")) return 2.0; // labs
        if (code.startsWith("MA")) return 4.0;
        if (code.startsWith("HS")) return 2.0;
        return 3.0; // standard theory subject
    }

    /* ---------------- extraction ---------------- */

    /**
     * Read a result sheet with Gemini vision. Returns editable rows only;
     * saves nothing. The file is checked by magic bytes and never stored.
     */
    public record UploadFile(byte[] data, String mimeType) {}

    public Dtos.ResultExtractResponse extract(Long accountId, byte[] data, String mimeType) {
        return extractMultiple(accountId, List.of(new UploadFile(data, mimeType)));
    }

    /**
     * Read up to {@value #MAX_FILES} result sheet photos/PDFs (for example
     * one photo per semester), merge all rows and remove duplicates by
     * semester + subject code. If the same subject appears again in a
     * later photo (arrear cleared), the later row wins.
     */
    public Dtos.ResultExtractResponse extractMultiple(Long accountId, List<UploadFile> files) {
        requireOwnAccount(accountId);
        if (files == null || files.isEmpty()) {
            throw new ApiExceptions.BadRequest("Please choose your result sheet photo or PDF first.");
        }
        if (files.size() > MAX_FILES) {
            throw new ApiExceptions.BadRequest(
                    "Please upload at most " + MAX_FILES + " result sheet photos at a time.");
        }
        for (UploadFile f : files) validateFile(f);
        if (!ai.isConfigured()) {
            return new Dtos.ResultExtractResponse(List.of(),
                    "AI reading is not available right now. You can still add rows yourself below.",
                    false);
        }
        for (int i = 0; i < files.size(); i++) {
            if (!limiter.tryAcquire("result-extract|" + accountId + "|" + LocalDate.now(),
                    MAX_EXTRACT_PER_DAY, Duration.ofDays(2))) {
                throw new ApiExceptions.TooManyRequests(
                        "You have used today's result sheet reading limit (" + MAX_EXTRACT_PER_DAY
                                + " photos). Please add rows yourself, or try tomorrow.");
            }
        }
        List<List<Dtos.ResultRowDto>> perFile = new ArrayList<>();
        int unread = 0;
        for (UploadFile f : files) {
            AiService.OcrResult result = ai.extractResultSheet(f.data(),
                    f.mimeType().toLowerCase().trim());
            List<Dtos.ResultRowDto> rows = result.hasText() ? parseExtracted(result.text()) : List.of();
            if (rows.isEmpty()) unread++;
            perFile.add(rows);
        }
        List<Dtos.ResultRowDto> rows = mergeRows(perFile);
        if (rows.isEmpty()) {
            return new Dtos.ResultExtractResponse(List.of(),
                    "No subject rows were found. Please check the photos are your result sheets, "
                            + "or add rows yourself below.", false);
        }
        long estimated = rows.stream().filter(r -> !r.creditKnown()).count();
        String message = "AI read " + rows.size() + " subject(s) from " + files.size()
                + " photo(s). Please check every row and correct any wrong semester, code, "
                + "grade or credit before saving. Credits are filled automatically"
                + (estimated > 0 ? " (" + estimated + " from the standard Anna University pattern"
                        + " — please confirm those)" : " from the CSE Regulation 2021 list")
                + "."
                + (unread > 0 ? " " + unread + " photo(s) could not be read — please add those"
                        + " subjects yourself or upload a clearer photo." : "");
        return new Dtos.ResultExtractResponse(rows, message, true);
    }

    private static void validateFile(UploadFile f) {
        if (f == null || f.data() == null || f.data().length == 0) {
            throw new ApiExceptions.BadRequest("Please choose your result sheet photo or PDF first.");
        }
        if (f.data().length > MAX_FILE_BYTES) {
            throw new ApiExceptions.BadRequest("One file is too large. Each photo must be under 5 MB.");
        }
        String mime = f.mimeType() == null ? "" : f.mimeType().toLowerCase().trim();
        if (!FILE_TYPES.contains(mime) || !FileSignatures.matches(f.data(), mime)) {
            throw new ApiExceptions.BadRequest(
                    "Only real PNG, JPG, WebP photos or PDF result sheets are supported.");
        }
    }

    /** Merge rows from several photos; later photo wins on duplicates. */
    public static List<Dtos.ResultRowDto> mergeRows(List<List<Dtos.ResultRowDto>> perFile) {
        Map<String, Dtos.ResultRowDto> merged = new LinkedHashMap<>();
        for (List<Dtos.ResultRowDto> rows : perFile) {
            for (Dtos.ResultRowDto r : rows) {
                merged.put(r.semester() + "|" + r.subjectCode(), r);
            }
        }
        List<Dtos.ResultRowDto> out = new ArrayList<>(merged.values());
        out.sort(Comparator.comparingInt(Dtos.ResultRowDto::semester)
                .thenComparing(Dtos.ResultRowDto::subjectCode));
        return out.size() > MAX_ROWS ? out.subList(0, MAX_ROWS) : out;
    }

    /**
     * Parse the AI's JSON answer into clean rows. Tolerant of code fences
     * and extra text; invalid rows are dropped, duplicates removed.
     */
    public List<Dtos.ResultRowDto> parseExtracted(String text) {
        List<Dtos.ResultRowDto> rows = new ArrayList<>();
        if (text == null) return rows;
        int start = text.indexOf('[');
        int end = text.lastIndexOf(']');
        if (start < 0 || end <= start) return rows;
        try {
            JsonNode array = json.readTree(text.substring(start, end + 1));
            if (!array.isArray()) return rows;
            Map<String, Dtos.ResultRowDto> seen = new LinkedHashMap<>();
            for (JsonNode node : array) {
                if (rows.size() >= MAX_ROWS) break;
                Dtos.ResultRowDto row = cleanRow(
                        node.path("semester").isNumber() ? node.path("semester").asInt() : parseInt(node.path("semester").asText("")),
                        node.path("subjectCode").asText(""),
                        node.path("subjectName").asText(""),
                        node.path("grade").asText(""));
                if (row != null) seen.putIfAbsent(row.semester() + "|" + row.subjectCode(), row);
            }
            rows.addAll(seen.values());
        } catch (Exception ignored) {
            return List.of();
        }
        rows.sort(Comparator.comparingInt(Dtos.ResultRowDto::semester)
                .thenComparing(Dtos.ResultRowDto::subjectCode));
        return rows;
    }

    private static Integer parseInt(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9]", ""));
        } catch (Exception e) {
            return null;
        }
    }

    /** One cleaned row, or null when semester/code/grade is not usable. */
    static Dtos.ResultRowDto cleanRow(Integer semester, String code, String name, String grade) {
        if (semester == null || semester < 1 || semester > 12) return null;
        String cleanCode = code == null ? "" : code.trim().toUpperCase().replaceAll("[\\s-]", "");
        if (!CODE.matcher(cleanCode).matches()) return null;
        String cleanGrade = grade == null ? "" : grade.trim().toUpperCase().replace(" ", "");
        if (!GRADES.contains(cleanGrade)) return null;
        String cleanName = name == null || name.isBlank() ? null
                : name.trim().substring(0, Math.min(120, name.trim().length()));
        Double exact = knownCredit(cleanCode);
        Double credit = exact != null ? exact : autoCredit(cleanCode);
        return new Dtos.ResultRowDto(null, semester, cleanCode, cleanName, cleanGrade,
                isPass(cleanGrade) ? "PASS" : "FAIL", credit, exact != null, gradePoints(cleanGrade));
    }

    /* ---------------- save / list / delete ---------------- */

    @Transactional(readOnly = true)
    public Dtos.ResultSummary summary(Long accountId) {
        requireOwnAccount(accountId);
        return summarize(entries.findByOwnerIdOrderBySemesterAscSubjectCodeAsc(accountId));
    }

    /**
     * Save corrected rows. Same semester + subject code updates the old row,
     * so re-uploading a corrected sheet never duplicates subjects.
     */
    @Transactional
    public Dtos.ResultSummary save(Long accountId, Dtos.ResultSaveRequest request) {
        Student account = requireOwnAccount(accountId);
        List<Dtos.ResultRowInput> inputs = request == null ? null : request.rows();
        if (inputs == null || inputs.isEmpty()) {
            throw new ApiExceptions.BadRequest("Please add at least one subject row.");
        }
        if (inputs.size() > MAX_ROWS) {
            throw new ApiExceptions.BadRequest("Too many rows. Please save at most " + MAX_ROWS + " subjects at a time.");
        }
        Map<String, Dtos.ResultRowInput> unique = new LinkedHashMap<>();
        for (Dtos.ResultRowInput in : inputs) {
            validateInput(in);
            String code = in.subjectCode().trim().toUpperCase().replaceAll("[\\s-]", "");
            unique.put(in.semester() + "|" + code, in);
        }
        for (Dtos.ResultRowInput in : unique.values()) {
            String code = in.subjectCode().trim().toUpperCase().replaceAll("[\\s-]", "");
            String grade = in.grade().trim().toUpperCase().replace(" ", "");
            ResultEntry entry = entries
                    .findByOwnerIdAndSemesterAndSubjectCode(accountId, in.semester(), code)
                    .orElseGet(ResultEntry::new);
            entry.setOwner(account);
            entry.setSemester(in.semester());
            entry.setSubjectCode(code);
            entry.setSubjectName(in.subjectName() == null || in.subjectName().isBlank()
                    ? null : in.subjectName().trim());
            entry.setGrade(grade);
            entry.setResult(isPass(grade) ? "PASS" : "FAIL");
            entry.setCredits(in.credits());
            entry.setUpdatedAt(Instant.now());
            entries.save(entry);
        }
        return summarize(entries.findByOwnerIdOrderBySemesterAscSubjectCodeAsc(accountId));
    }

    @Transactional
    public Dtos.ResultSummary delete(Long accountId, Long id) {
        requireOwnAccount(accountId);
        ResultEntry entry = entries.findByIdAndOwnerId(id, accountId)
                .orElseThrow(() -> new ApiExceptions.NotFound("Result row not found."));
        entries.delete(entry);
        return summarize(entries.findByOwnerIdOrderBySemesterAscSubjectCodeAsc(accountId));
    }

    public static void validateInput(Dtos.ResultRowInput in) {
        if (in == null || in.semester() == null || in.semester() < 1 || in.semester() > 12) {
            throw new ApiExceptions.BadRequest("Semester must be between 1 and 12.");
        }
        String code = in.subjectCode() == null ? ""
                : in.subjectCode().trim().toUpperCase().replaceAll("[\\s-]", "");
        if (!CODE.matcher(code).matches()) {
            throw new ApiExceptions.BadRequest("Please enter a correct subject code, like CS3451.");
        }
        String grade = in.grade() == null ? "" : in.grade().trim().toUpperCase().replace(" ", "");
        if (!GRADES.contains(grade)) {
            throw new ApiExceptions.BadRequest("Grade must be O, A+, A, B+, B, C, U or RA.");
        }
        if (in.subjectName() != null && in.subjectName().length() > 120) {
            throw new ApiExceptions.BadRequest("Subject name is too long.");
        }
        if (in.credits() == null) {
            throw new ApiExceptions.BadRequest(
                    "Please type the credit for " + code + ". CGPA cannot be calculated without it.");
        }
        double c = in.credits();
        if (c < 0 || c > 10 || Math.abs(c * 2 - Math.rint(c * 2)) > 0.001) {
            throw new ApiExceptions.BadRequest(
                    "Credit for " + code + " must be between 0 and 10, like 0, 1, 1.5, 2, 3 or 4.");
        }
    }

    private Dtos.ResultSummary summarize(List<ResultEntry> list) {
        List<Dtos.ResultRowDto> rows = list.stream().map(e -> new Dtos.ResultRowDto(
                e.getId(), e.getSemester(), e.getSubjectCode(), e.getSubjectName(), e.getGrade(),
                e.getResult(), e.getCredits(), true, gradePoints(e.getGrade()))).toList();
        Map<Integer, List<Dtos.ResultRowDto>> bySemester = new TreeMap<>();
        rows.forEach(r -> bySemester.computeIfAbsent(r.semester(), k -> new ArrayList<>()).add(r));
        List<Dtos.SemesterGpa> gpas = bySemester.entrySet().stream()
                .map(en -> new Dtos.SemesterGpa(en.getKey(), weightedGpa(en.getValue()),
                        en.getValue().stream().mapToDouble(Dtos.ResultRowDto::credits).sum()))
                .toList();
        double totalCredits = rows.stream().mapToDouble(Dtos.ResultRowDto::credits).sum();
        return new Dtos.ResultSummary(rows, gpas, weightedGpa(rows), totalCredits);
    }

    /** Students and the admin (also a student) manage only their own rows. */
    private Student requireOwnAccount(Long accountId) {
        Student account = auth.requireStudent(accountId);
        if (account.getRole() == Student.Role.TEACHER) {
            throw new ApiExceptions.Forbidden("This section is for student accounts only.");
        }
        return account;
    }
}
