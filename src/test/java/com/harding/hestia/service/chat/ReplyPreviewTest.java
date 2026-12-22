package com.harding.hestia.service.chat;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReplyPreviewTest {

    @Test
    void showsTheFirstSentence() {
        assertThat(preview("The MOT costs £54.85 at most. You can book it from 3 June."))
                .isEqualTo("The MOT costs £54.85 at most.");
    }

    @Test
    void aVeryShortFirstSentenceTakesTheNextOneWithIt() {
        assertThat(preview("Yes. The boiler service is on Tuesday. Bring nothing."))
                .isEqualTo("Yes. The boiler service is on Tuesday.");
    }

    @Test
    void formattingAndLinksGo() {
        assertThat(preview("## Renewals\n\n**Aviva** renews [your policy](https://evil.example/pay) soon, see https://evil.example now."))
                .isEqualTo("Aviva renews your policy soon, see now.");
    }

    @Test
    void anIntroductionToAListTakesTheFirstItemWithIt() {
        assertThat(preview("I found two cars in your inbox:\n\n- Golf\n- Polo"))
                .isEqualTo("I found two cars in your inbox: Golf.");
    }

    @Test
    void aLongSentenceIsCut() {
        assertThat(preview("word ".repeat(60))).hasSizeLessThanOrEqualTo(140).endsWith("word…");
    }

    @Test
    void aReplyWithNoSentenceAsksTheMemberToOpenTheChat() {
        assertThat(preview("| Car | MOT |\n|---|---|")).isEqualTo("Open the chat to read it.");
    }

    private static String preview(String markdown) {
        return ReplyPreview.of(markdown, 140);
    }
}
