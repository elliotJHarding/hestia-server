package com.harding.hestia.service.mail;

import com.harding.hestia.base.TestPdfs;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class PdfTextTest {

    @Test
    void givesTheTextOfEachPage() throws IOException {
        assertThat(PdfText.of(TestPdfs.withText("Policy schedule", "Cover ends 8 January 2027")))
                .containsSubsequence("Policy schedule", "Cover ends 8 January 2027");
    }

    @Test
    void stopsAtThePageLimitAndSaysSo() throws IOException {
        String[] pages = IntStream.rangeClosed(1, PdfTextProcess.MAX_PAGES + 1).mapToObj(page -> "Page-" + page + "-end").toArray(String[]::new);

        assertThat(PdfText.of(TestPdfs.withText(pages)))
                .contains("Page-40-end")
                .doesNotContain("Page-41-end")
                .endsWith("[Only the first 40 of 41 pages.]");
    }

    @Test
    void cutsALongTextAndSaysSo() throws IOException {
        assertThat(PdfText.of(TestPdfs.withText("a".repeat(PdfTextProcess.MAX_CHARACTERS + 1))))
                .endsWith("[The rest of the document is cut.]");
    }

    @Test
    void saysWhyAFileGivesNoText() throws IOException {
        byte[] scan = TestPdfs.withText("");
        byte[] locked = TestPdfs.withPassword("1234", "Payslip");
        byte[] notAPdf = "<html>Sign in</html>".getBytes(StandardCharsets.UTF_8);

        assertThatIllegalArgumentException().isThrownBy(() -> PdfText.of(scan)).withMessageContaining("holds no text");
        assertThatIllegalArgumentException().isThrownBy(() -> PdfText.of(locked)).withMessageContaining("has a password");
        assertThatIllegalArgumentException().isThrownBy(() -> PdfText.of(notAPdf)).withMessageContaining("is damaged");
    }

    /** About 1 MB as a file, and 300 MB of text when it is open. Inside the server it would fill the memory. */
    @Test
    void refusesASmallFileThatExpandsUntilTheMemoryIsFull() throws IOException {
        byte[] bomb = TestPdfs.withRepeatedText("a".repeat(1_000), 300_000);

        assertThat(bomb).hasSizeLessThan(HouseholdMailService.MAX_ATTACHMENT_BYTES);
        assertThatIllegalArgumentException().isThrownBy(() -> PdfText.of(bomb)).withMessageContaining("too much memory or time");
    }
}
