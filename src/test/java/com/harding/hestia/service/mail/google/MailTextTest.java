package com.harding.hestia.service.mail.google;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MailTextTest {

    @Test
    void htmlBecomesTextWithOneLinePerBlock() {
        String html = """
                <html><head><style>p { color: red; }</style></head><body>
                <p>Order&nbsp;TK-1042</p><div>Bread &amp; milk: &pound;3.40</div>
                <table><tr><td>Total</td><td>&lt;£12&gt;</td></tr></table><script>track()</script>
                </body></html>""";

        assertThat(MailText.fromHtml(html)).isEqualTo("Order TK-1042\nBread & milk: £3.40\nTotal<£12>");
    }

    @Test
    void aLongBodyIsCutAndSaysSo() {
        String body = "x".repeat(MailText.MAX_CHARACTERS + 10);

        assertThat(MailText.of(body))
                .startsWith("x".repeat(MailText.MAX_CHARACTERS))
                .endsWith("\n[The rest of the message is cut.]")
                .hasSize(MailText.MAX_CHARACTERS + "\n[The rest of the message is cut.]".length());
    }
}
