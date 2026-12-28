package com.studyflow;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** UI terminology polish: blank boxes, skeleton loading, modal focus. */
class UiPolishTest {

    @Test
    void blankBoxesSkeletonAndModalBehaviour() throws Exception {
        Path dir = Path.of("src/main/resources/static");
        String html = Files.readString(dir.resolve("index.html"));
        String js = Files.readString(dir.resolve("app.js"));
        String css = Files.readString(dir.resolve("styles.css"));

        // Madhan rule: form boxes blank with labels only, no example
        // placeholder text anywhere in the page or JS templates.
        assertThat(Pattern.compile("placeholder=\"[^\"]+\"").matcher(html).find())
                .as("non-empty placeholder in index.html").isFalse();
        assertThat(Pattern.compile("placeholder=\"[^\"]+\"").matcher(js).find())
                .as("non-empty placeholder in app.js").isFalse();

        // Skeleton screen while question papers load.
        assertThat(html).contains("id=\"qbPapers\"").contains("aria-busy");
        assertThat(js).contains("qbSkeletonCards").contains("skeleton-card")
                .contains("Loading question papers");
        assertThat(css).contains(".skeleton-line")
                .contains("prefers-reduced-motion");

        // Modal/overlay: Escape closes top dialog, focus returns.
        assertThat(js).contains("closeTopDialog").contains("openDialog")
                .contains("dialogOpeners");
        // Destructive dialogs do not close on backdrop click.
        assertThat(js).doesNotContain(
                "['modalBackdrop', 'confirmBackdrop'");

        // Login failure must stay visible: finally must not call
        // setAuthMode (it clears authError), and a stale token must
        // not turn a login 401 into a silent session-expired loop.
        // AI paper finder buttons must have visible text in dark mode:
        // explicit background + colour, not inherited white-on-white.
        assertThat(css).contains(".ai-paper-card .qb-actions button")
                .contains("background: var(--primary); color: #fff");
        // Subject is typable with suggestions, not a fixed dropdown.
        assertThat(html).contains("id=\"taskSubject\" type=\"text\"")
                .contains("list=\"subjectSuggestions\"")
                .doesNotContain("<select id=\"taskSubject\"");
        assertThat(js).contains("commonSubjects").contains("'French'")
                .contains("api('/api/subjects'");
        assertThat(js).contains("publicAuth")
                .doesNotContain("setBusy($('authSubmit'), false); setAuthMode");
    }
}
