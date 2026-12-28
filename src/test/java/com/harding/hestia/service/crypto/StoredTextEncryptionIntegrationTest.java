package com.harding.hestia.service.crypto;

import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.mail.IncomingMail;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.ChatConversationRepository;
import com.harding.hestia.repository.IncomingMailRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The database holds chats and mail headers only as sealed text, also those from before the encryption. */
class StoredTextEncryptionIntegrationTest extends BaseControllerTest {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private ChatConversationRepository chats;
    @Autowired
    private IncomingMailRepository incomingMail;
    @Autowired
    private StoredTextSealer sealer;

    private AppUser alex;

    @BeforeEach
    void setUp() {
        super.baseSetUp();
        alex = createTestUser(uniqueEmail("alex"), "Alex");
    }

    @Test
    void aChatIsStoredSealedAndReadsBackAsText() {
        ChatConversation chat = savedChat("Is my biopsy letter here?");

        assertThat(storedTitleOf(chat)).startsWith(EncryptedTextConverter.MARK).doesNotContain("biopsy");
        assertThat(jdbc.queryForObject("select text from chat_message where conversation_id = ?", String.class, chat.getId()))
                .startsWith(EncryptedTextConverter.MARK);
        assertThat(chats.findById(chat.getId()).orElseThrow().getMessages().getFirst().getText())
                .isEqualTo("Is my biopsy letter here?");
    }

    @Test
    void theLongestMailHeaderStillFitsWhenItIsSealed() {
        String subject = "é".repeat(500);
        IncomingMail mail = incomingMail.save(
                new IncomingMail(alex, "m1", "Clinic <a@b.uk>", subject, Instant.now(), Instant.now()));
        entityManager.flush();
        entityManager.clear();

        assertThat(incomingMail.findById(idOf(mail)).orElseThrow().getSubject()).isEqualTo(subject);
    }

    @Test
    void textFromBeforeTheEncryptionIsReadableAndIsSealedAtTheNextStart() {
        ChatConversation chat = savedChat("anything");
        jdbc.update("update chat_conversation set title = 'Old plain title' where id = ?", chat.getId());
        assertThat(titleOf(chat)).isEqualTo("Old plain title");

        sealer.run(null);
        String sealed = storedTitleOf(chat);
        sealer.run(null);

        assertThat(sealed).startsWith(EncryptedTextConverter.MARK);
        assertThat(storedTitleOf(chat)).as("a sealed value stays as it is").isEqualTo(sealed);
        assertThat(titleOf(chat)).isEqualTo("Old plain title");
    }

    private ChatConversation savedChat(String text) {
        ChatConversation chat = new ChatConversation(alex, null);
        chat.addMemberMessage(text);
        chats.saveAndFlush(chat);
        entityManager.clear();
        return chat;
    }

    private String storedTitleOf(ChatConversation chat) {
        return jdbc.queryForObject("select title from chat_conversation where id = ?", String.class, chat.getId());
    }

    private String titleOf(ChatConversation chat) {
        entityManager.clear();
        return chats.findById(chat.getId()).orElseThrow().getTitle();
    }

    private UUID idOf(IncomingMail mail) {
        return (UUID) entityManager.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(mail);
    }
}
