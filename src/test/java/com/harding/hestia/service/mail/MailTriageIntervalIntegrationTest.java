package com.harding.hestia.service.mail;

import com.harding.hestia.entity.mail.IncomingMail;
import com.harding.hestia.entity.mail.MailTriage;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

/** When the agent runs, with the real triage interval of 15 minutes. */
class MailTriageIntervalIntegrationTest extends MailTriageTestBase {

    @Test
    void newMailWaitsForTheInterval() throws Exception {
        newMail("m1");

        mailTriage.advanceAll();

        verifyNoInteractions(agent);
    }

    @Test
    void mailThatWaitedForTheIntervalTakesTheNewerMailWithItAndTheNextRunWaitsAgain() throws Exception {
        given(agent.sendMessage(any(), any(), any(), any())).willReturn(completed("Nothing to do."));
        waitingSince("m1", Duration.ofMinutes(16));
        waitingSince("m2", Duration.ofMinutes(2));

        mailTriage.advanceAll();
        assertThat(awaitTriage(MailTriage.Status.DONE).getMailCount()).isEqualTo(2);

        waitingSince("m3", Duration.ofMinutes(16));
        mailTriage.advanceAll();
        assertThat(mailTriage.triagesOf(alex)).hasSize(1);
    }

    private void waitingSince(String messageId, Duration ago) {
        incomingMail.save(new IncomingMail(alex, messageId, "DVLA", "Subject", null, Instant.now().minus(ago)));
    }
}
