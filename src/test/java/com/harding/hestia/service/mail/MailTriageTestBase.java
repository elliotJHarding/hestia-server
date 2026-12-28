package com.harding.hestia.service.mail;

import com.harding.hestia.util.TestAgents;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.mail.MailConnection;
import com.harding.hestia.entity.mail.MailProviderKind;
import com.harding.hestia.entity.mail.MailTriage;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.IncomingMailRepository;
import com.harding.hestia.repository.MailConnectionRepository;
import com.harding.hestia.repository.MailTriageRepository;
import com.harding.hestia.repository.PushDeviceRepository;
import com.harding.hestia.entity.push.PushDevice;
import com.harding.hestia.service.agent.A2aClient;
import com.harding.hestia.service.agent.A2aTask;
import com.harding.hestia.service.mail.MailProvider.Header;
import com.harding.hestia.service.mail.MailProvider.NewMail;
import com.harding.hestia.service.push.PushSender;
import com.harding.hestia.service.push.QuietHours;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

/**
 * Alex lets Hestia watch their inbox. Gmail, the agent and the push service are mocks. Not transactional: the
 * triage runs on another thread.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
abstract class MailTriageTestBase extends BaseControllerTest {

    protected static final String PHONE = "alex-phone";

    @MockitoBean
    protected MailProvider mailProvider;
    @MockitoBean
    protected A2aClient agent;
    @MockitoBean
    protected PushSender pushSender;
    @MockitoBean
    protected QuietHours quietHours;

    @Autowired
    protected MailWatchService mailWatch;
    @Autowired
    protected MailTriageService mailTriage;
    @Autowired
    protected MailTriageRepository triages;
    @Autowired
    protected IncomingMailRepository incomingMail;
    @Autowired
    protected MailConnectionRepository connections;
    @Autowired
    protected TestAgents agents;
    @Autowired
    private PushDeviceRepository devices;

    protected FamilyGroup household;
    protected AppUser alex;

    @BeforeEach
    void watchAlexsInbox() throws Exception {
        super.baseSetUp();
        household = createTestFamilyGroup("Harding");
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", household);
        connections.save(new MailConnection(alex, MailProviderKind.GMAIL, alex.getEmail()));
        devices.save(new PushDevice(PHONE, alex));
        given(pushSender.send(any(), any())).willReturn(Set.of());
        given(mailProvider.positionOf(any())).willReturn("100");
        mailWatch.turnOn(alex);
    }

    @AfterEach
    void stopWatching() {
        mailWatch.forget(alex);
        devices.deleteAllByTokenIn(List.of(PHONE));
    }

    protected void newMail(String... messageIds) throws Exception {
        given(mailProvider.newSince(any(), any(), any())).willReturn(new NewMail(Arrays.stream(messageIds)
                .map(id -> new Header(id, "DVLA <no-reply@dvla.gov.uk>", "About " + id, Instant.parse("2026-12-21T09:00:00Z"), List.of()))
                .toList(), "101"));
        mailWatch.checkAll();
    }

    protected String mailId(String messageId) {
        return alex.getId() + ":" + messageId;
    }

    protected static A2aTask completed(String reply) {
        return new A2aTask(UUID.randomUUID().toString(), "TASK_STATE_COMPLETED", reply);
    }

    /** The triage finishes on another thread. */
    protected MailTriage awaitTriage(MailTriage.Status expected) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(5));
        List<MailTriage> found = mailTriage.triagesOf(alex);
        while ((found.isEmpty() || found.getFirst().getStatus() != expected) && Instant.now().isBefore(deadline)) {
            Thread.sleep(25);
            found = mailTriage.triagesOf(alex);
        }
        assertThat(found).isNotEmpty();
        assertThat(found.getFirst().getStatus()).isEqualTo(expected);
        // The worker thread lets go of the triage just after it stores the status.
        Thread.sleep(50);
        return found.getFirst();
    }
}
