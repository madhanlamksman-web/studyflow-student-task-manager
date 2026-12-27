package com.studyflow.service;

import com.studyflow.dto.Dtos;
import com.studyflow.model.QuestionPaper;
import com.studyflow.repository.QuestionPaperRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * AI Question Paper Finder: when a student/teacher asks the AI Assistant
 * for a question paper ("I want CS3451 question paper", "Class 12 Tamil
 * question paper venum"), search the real Question Bank (metadata only,
 * never PDF bytes) and return paper cards for the chat UI. This is a pure
 * database search, so it does not consume the daily AI question quota.
 * Normal doubts are not intercepted and go to the AI as before.
 */
@Service
public class PaperFinderService {

    private static final Pattern CODE = Pattern.compile("\\b([A-Za-z]{2,4})\\s?(\\d{3,4})([A-Za-z]?)\\b");
    private static final Pattern CLASS_LEVEL = Pattern.compile(
            "\\b(?:class|std|standard)\\s*(10|11|12)\\b|\\b(10|11|12)(?:st|nd|rd|th)\\b");
    private static final Pattern YEAR = Pattern.compile("\\b(20\\d{2})\\b");
    private static final Pattern SEMESTER = Pattern.compile("\\bsem(?:ester)?\\s*([1-8])\\b");

    private static final Set<String> STOP = Set.of(
            "i", "want", "need", "give", "find", "search", "show", "get", "send", "me", "please",
            "question", "questions", "paper", "papers", "previous", "year", "years", "class",
            "anna", "university", "department", "semester", "sem", "venum", "kudu", "kudunga",
            "sollu", "sollunga", "the", "a", "an", "for", "of", "in", "is", "are", "there",
            "any", "with", "correct", "code", "subject", "download", "open", "view", "pdf",
            "board", "state", "tamilnadu", "exam", "exams", "model", "annual", "midterm",
            "term", "internal", "regulation", "cse", "ece", "eee", "it", "mech", "civil",
            "cbse", "icse", "isc", "tn", "10", "11", "12", "10th", "11th", "12th");

    private static final List<String> KNOWN_SUBJECTS = List.of(
            "computer science", "social science", "data structures", "operating systems",
            "computer networks", "database management", "business studies", "accountancy",
            "mathematics", "maths", "physics", "chemistry", "biology", "botany", "zoology",
            "english", "history", "geography", "economics", "commerce", "tamil", "hindi",
            "java", "python", "dbms", "compiler", "algorithms", "machine learning");

    private final QuestionPaperRepository papers;

    public PaperFinderService(QuestionPaperRepository papers) {
        this.papers = papers;
    }

    public record Parsed(String code, String subject, Integer classLevel, String board,
                         String department, Integer semester, Integer year) {
    }

    /** True only for a clear "give me this paper" request, not a normal doubt. */
    public static boolean isPaperRequest(String question) {
        if (question == null || question.isBlank()) return false;
        String q = question.toLowerCase(Locale.ROOT);
        boolean mentionsPaper = q.contains("paper");
        if (!mentionsPaper) return false;
        boolean explainOnly = (q.contains("explain") || q.contains("what is")
                || q.contains("how to") || q.contains("pattern") || q.contains("syllabus"))
                && !containsAny(q, "want", "need", "give", "find", "search", "venum", "kudu");
        if (explainOnly) return false;
        boolean wants = containsAny(q, "want", "need", "give", "find", "search", "show",
                "get", "send", "venum", "kudu", "kudunga", "download", "open");
        boolean hasCode = extractCode(question) != null;
        boolean hasClass = CLASS_LEVEL.matcher(q).find();
        boolean hasSubject = KNOWN_SUBJECTS.stream().anyMatch(q::contains);
        return wants || hasCode || hasClass || hasSubject;
    }

    private static boolean containsAny(String q, String... words) {
        for (String w : words) {
            if (Pattern.compile("\\b" + Pattern.quote(w) + "\\b").matcher(q).find()) return true;
        }
        return false;
    }

    public static String extractCode(String question) {
        if (question == null) return null;
        Matcher m = CODE.matcher(question);
        while (m.find()) {
            String candidate = (m.group(1) + m.group(2) + m.group(3)).toUpperCase(Locale.ROOT);
            // Skip words that are really a year/board fragment, e.g. "in2025".
            if (candidate.length() >= 5) return candidate;
        }
        return null;
    }

    public static Parsed parse(String question) {
        String q = question == null ? "" : question.toLowerCase(Locale.ROOT);
        String code = extractCode(question);
        Integer classLevel = null;
        Matcher cm = CLASS_LEVEL.matcher(q);
        if (cm.find()) {
            classLevel = Integer.parseInt(cm.group(1) != null ? cm.group(1) : cm.group(2));
        }
        String board = null;
        if (q.contains("cbse")) board = "CBSE";
        else if (q.contains("icse")) board = "ICSE";
        else if (q.contains("isc")) board = "ISC";
        else if (q.contains("state board") || q.contains("tamil nadu") || q.contains("tn board")) {
            board = "Tamil Nadu State Board";
        }
        String department = null;
        for (String dept : List.of("cse", "ece", "eee", "mech", "civil", "biomed", "it")) {
            if (Pattern.compile("\\b" + dept + "\\b").matcher(q).find()) {
                department = dept.toUpperCase(Locale.ROOT);
                break;
            }
        }
        Integer semester = null;
        Matcher sm = SEMESTER.matcher(q);
        if (sm.find()) semester = Integer.parseInt(sm.group(1));
        Integer year = null;
        Matcher ym = YEAR.matcher(q);
        if (ym.find()) year = Integer.parseInt(ym.group(1));

        String subject = null;
        for (String known : KNOWN_SUBJECTS) {
            if (q.contains(known)) { subject = known; break; }
        }
        if (subject == null) {
            List<String> words = new ArrayList<>();
            for (String w : q.replaceAll("[^a-z0-9 ]", " ").split("\\s+")) {
                if (!w.isBlank() && !STOP.contains(w)
                        && (code == null || !w.equalsIgnoreCase(code))) {
                    words.add(w);
                }
            }
            if (!words.isEmpty()) subject = String.join(" ", words);
        }
        if ("maths".equals(subject)) subject = "mathematics";
        return new Parsed(code, subject, classLevel, board, department, semester, year);
    }

    /**
     * Search the Question Bank for the request. Returns null when the
     * question is not a paper request (caller then uses the normal AI).
     */
    @Transactional(readOnly = true)
    public Dtos.AiAskResponse find(String question) {
        if (!isPaperRequest(question)) return null;
        Parsed p = parse(question);
        boolean tanglish = containsAny(question.toLowerCase(Locale.ROOT),
                "venum", "kudu", "kudunga", "sollu", "sollunga", "enakku");

        List<QuestionPaperRepository.PaperSummary> found = search(p);
        boolean similar = false;
        if (found.isEmpty()) {
            found = searchSimilar(p);
            similar = !found.isEmpty();
        }
        List<Dtos.AiPaperCard> cards = found.stream().limit(6).map(PaperFinderService::toCard).toList();

        String label = p.code() != null ? p.code()
                : p.subject() != null ? titleCase(p.subject())
                : p.classLevel() != null ? "Class " + p.classLevel() : "this";
        String answer;
        if (!cards.isEmpty() && !similar) {
            answer = tanglish
                    ? "Ungalukku " + label + " question paper kedachiduchu. Keela irukura card-la "
                      + "\"Open Paper\" click panna paper open aagum."
                    : "I found " + cards.size() + " question paper(s) for " + label
                      + " in the StudyFlow Question Bank. Tap \"Open Paper\" on a card below to open it.";
        } else if (!cards.isEmpty()) {
            answer = tanglish
                    ? "Sorry, " + label + " paper StudyFlow Question Bank-la illa. "
                      + "Adhukku similar papers keela kaatirukken."
                    : "Sorry, the " + label + " paper is not available in the StudyFlow "
                      + "Question Bank yet. Here are similar papers you can try:";
        } else {
            answer = tanglish
                    ? "Sorry, " + label + " paper StudyFlow Question Bank-la illa. "
                      + "Subject code illa subject name correct-a solli again try pannunga."
                    : "Sorry, the " + label + " paper is not available in the StudyFlow "
                      + "Question Bank yet. Please check the subject code or subject name and try again, "
                      + "or search in the Papers tab.";
        }
        return new Dtos.AiAskResponse(answer, false, cards, true);
    }

    private List<QuestionPaperRepository.PaperSummary> search(Parsed p) {
        List<QuestionPaperRepository.PaperSummary> result;
        if (p.code() != null) {
            result = new ArrayList<>(papers.search(QuestionPaper.Status.APPROVED,
                    null, null, null, null, null, null, p.year(), null, null,
                    p.code(), null, null, null));
            result.sort(Comparator
                    .comparingInt((QuestionPaperRepository.PaperSummary s) ->
                            p.code().equalsIgnoreCase(nullSafe(s.getSubjectCode())) ? 0 : 1)
                    .thenComparing(Comparator.comparingInt(
                            QuestionPaperRepository.PaperSummary::getYear).reversed()));
            return filterBoard(result, p.board());
        }
        if (p.subject() == null && p.classLevel() == null) return List.of();
        result = querySubject(p, p.subject());
        if (result.isEmpty() && p.subject() != null && p.subject().contains(" ")) {
            // Try each significant word so one extra word cannot hide the paper.
            Set<Long> seen = new LinkedHashSet<>();
            List<QuestionPaperRepository.PaperSummary> merged = new ArrayList<>();
            for (String word : p.subject().split(" ")) {
                if (word.length() < 3) continue;
                for (var s : querySubject(p, word)) {
                    if (seen.add(s.getId())) merged.add(s);
                }
            }
            result = merged;
        }
        String needle = p.subject() == null ? "" : p.subject().toLowerCase(Locale.ROOT);
        result.sort(Comparator
                .comparingInt((QuestionPaperRepository.PaperSummary s) -> relevance(s, needle))
                .thenComparing(Comparator.comparingInt(
                        QuestionPaperRepository.PaperSummary::getYear).reversed()));
        return result;
    }

    private List<QuestionPaperRepository.PaperSummary> querySubject(Parsed p, String subject) {
        List<QuestionPaperRepository.PaperSummary> result = new ArrayList<>(papers.search(
                QuestionPaper.Status.APPROVED, subject, null, p.classLevel(),
                p.department(), p.semester(), null, p.year(), null, null, null, null, null, null));
        return filterBoard(result, p.board());
    }

    private List<QuestionPaperRepository.PaperSummary> searchSimilar(Parsed p) {
        List<QuestionPaperRepository.PaperSummary> result = new ArrayList<>();
        if (p.code() != null) {
            String prefix = p.code().replaceAll("[0-9].*$", "");
            if (prefix.length() >= 2) {
                // subjectCode search also matches titles, so keep only papers
                // whose real subject code starts with the same letters
                // (otherwise "CS" would match "Physics").
                result = new ArrayList<>(papers.search(QuestionPaper.Status.APPROVED,
                        null, null, null, null, null, null, null, null, null,
                        prefix, null, null, null).stream()
                        .filter(s -> s.getSubjectCode() != null
                                && s.getSubjectCode().toUpperCase(Locale.ROOT).startsWith(prefix))
                        .toList());
            }
        } else if (p.classLevel() != null) {
            result = new ArrayList<>(papers.search(QuestionPaper.Status.APPROVED,
                    null, "SCHOOL", p.classLevel(), null, null, null, null, null, null,
                    null, null, null, null));
            result = filterBoard(result, p.board());
        } else if (p.subject() != null) {
            String first = p.subject().split(" ")[0];
            if (first.length() >= 3) result = querySubject(
                    new Parsed(null, first, null, p.board(), null, null, null), first);
        }
        result.sort(Comparator.comparingInt(
                QuestionPaperRepository.PaperSummary::getYear).reversed());
        return result;
    }

    private static List<QuestionPaperRepository.PaperSummary> filterBoard(
            List<QuestionPaperRepository.PaperSummary> in, String board) {
        if (board == null) return in;
        List<QuestionPaperRepository.PaperSummary> filtered = in.stream()
                .filter(s -> s.getBoard() != null
                        && (s.getBoard().equalsIgnoreCase(board)
                            || (board.contains("State Board")
                                && s.getBoard().toLowerCase(Locale.ROOT).contains("state board"))))
                .toList();
        // Board metadata is not present on every genuine paper; do not hide
        // an exact subject/class match only because board was not recorded.
        return filtered.isEmpty() ? in : filtered;
    }

    private static int relevance(QuestionPaperRepository.PaperSummary s, String needle) {
        if (needle.isBlank()) return 4;
        String subject = nullSafe(s.getSubject()).toLowerCase(Locale.ROOT);
        if (subject.equals(needle)) return 0;
        if (subject.startsWith(needle)) return 1;
        if (subject.contains(needle)) return 2;
        if (nullSafe(s.getTitle()).toLowerCase(Locale.ROOT).contains(needle)) return 3;
        return 4;
    }

    private static String nullSafe(String v) { return v == null ? "" : v; }

    private static String titleCase(String s) {
        StringBuilder out = new StringBuilder();
        for (String w : s.split(" ")) {
            if (!out.isEmpty()) out.append(' ');
            out.append(w.isEmpty() ? w
                    : Character.toUpperCase(w.charAt(0)) + w.substring(1));
        }
        return out.toString();
    }

    private static Dtos.AiPaperCard toCard(QuestionPaperRepository.PaperSummary s) {
        return new Dtos.AiPaperCard(s.getId(), s.getTitle(), s.getSubject(), s.getSubjectCode(),
                s.getAcademicLevel(), s.getClassLevel(), s.getBoard(), s.getDepartment(),
                s.getSemester(), s.getYear(), s.getExamType(), s.getInstitution(),
                s.getRegulation());
    }
}
