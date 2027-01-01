package com.harding.hestia.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.base.TestPdfs;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.mail.MailAccessKind;
import com.harding.hestia.entity.mail.MailConnection;
import com.harding.hestia.entity.mail.MailProviderKind;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.AgentTokenRepository;
import com.harding.hestia.repository.MailAccessRepository;
import com.harding.hestia.repository.MailConnectionRepository;
import com.harding.hestia.service.agent.AgentTokenService;
import com.harding.hestia.service.agent.AgentTokenService.IssuedToken;
import com.harding.hestia.service.mail.MailProvider;
import com.harding.hestia.service.mail.MailProvider.Attachment;
import com.harding.hestia.service.mail.MailProvider.Header;
import com.harding.hestia.service.mail.MailProvider.Message;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * The mail tools, called through a real MCP client over HTTP with the main and the reader token.
 * Gmail is a mock. Not transactional: the MCP servlet works on its own request thread.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = {"hestia.mail.inbox-searches-per-hour=3", "hestia.mail.reads-per-hour=2"})
class McpMailToolsIntegrationTest extends BaseControllerTest {

    private static final Instant MONDAY = Instant.parse("2026-12-14T09:00:00Z");

    @MockitoBean
    private MailProvider mailProvider;

    @Autowired
    private AgentTokenService agentTokenService;
    @Autowired
    private AgentTokenRepository agentTokenRepository;
    @Autowired
    private MailConnectionRepository connectionRepository;
    @Autowired
    private MailAccessRepository accessRepository;

    @Value("${server.servlet.context-path:}")
    private String contextPath;

    private FamilyGroup household;
    private AppUser alex;
    private AppUser sam;
    private AppUser notConnected;
    private AppUser otherHouseholdMember;
    private IssuedToken mainToken;
    private IssuedToken readerToken;
    private McpTestClient mainAgent;
    private McpTestClient readerAgent;

    @BeforeEach
    void setUp() {
        super.baseSetUp();
        household = createTestFamilyGroup("Harding");
        alex = connectedMember("alex", household);
        sam = connectedMember("sam", household);
        notConnected = createTestUserWithFamily(uniqueEmail("robin"), "Robin", household);
        otherHouseholdMember = connectedMember("other", createTestFamilyGroup("Other"));
        mainToken = agentTokenService.issue(alex, AgentTokenClass.MAIN);
        readerToken = agentTokenService.issue(alex, AgentTokenClass.READER);
        mainAgent = new McpTestClient(baseUrl(), contextPath + "/mcp", mainToken.secret(), objectMapper);
        readerAgent = new McpTestClient(baseUrl(), contextPath + "/mcp/reader", readerToken.secret(), objectMapper);
    }

    @AfterEach
    void removeHouseholds() {
        mainAgent.close();
        readerAgent.close();
        List<AppUser> members = List.of(alex, sam, notConnected, otherHouseholdMember);
        members.forEach(member -> accessRepository.deleteAll(accessRepository.findAllByInbox(member)));
        members.forEach(member -> connectionRepository.findByMember(member).ifPresent(connectionRepository::delete));
        agentTokenRepository.deleteAll(agentTokenRepository.findAllByHouseholdOrderByCreatedAt(household));
        appUserRepository.deleteAll(members);
        familyGroupRepository.deleteAll(List.of(household, otherHouseholdMember.getFamilyGroup()));
    }

    // --- which token sees which tool

    @Test
    void theMainTokenSearchesAndReadsButTheReaderTokenOnlyReads() {
        assertThat(mainAgent.toolNames()).contains("search_mail", "read_mail", "read_attachment");
        assertThat(readerAgent.toolNames()).containsExactlyInAnyOrder(
                "read_mail", "read_attachment", "list_vehicles", "list_insurance_policies", "save_vehicle", "save_insurance_policy",
                "list_todos", "add_todo", "close_todo");
    }

    @Test
    void eachEndpointRefusesTheOtherTokenClass() throws Exception {
        assertThat(statusOfToolList("/mcp/reader", mainToken.secret())).isEqualTo(403);
        assertThat(statusOfToolList("/mcp/reader", null)).isEqualTo(401);
        assertThat(statusOfToolList("/mcp", readerToken.secret())).isEqualTo(403);
    }

    // --- search_mail

    @Test
    void searchMailSearchesEachConnectedInboxAndGivesTheNewestFirst() throws Exception {
        given(mailProvider.search(inbox(alex), eq("from:tesco.com"), anyInt())).willReturn(List.of(
                header("a1", "Your Tesco order", MONDAY)));
        given(mailProvider.search(inbox(sam), eq("from:tesco.com"), anyInt())).willReturn(List.of(
                header("s1", "Your Tesco receipt", MONDAY.plusSeconds(3600))));

        JsonNode result = mainAgent.call("search_mail", Map.of("query", "from:tesco.com"));

        assertThat(result.get("messages")).extracting(message -> message.get("subject").asText())
                .containsExactly("Your Tesco receipt", "Your Tesco order");
        assertThat(result.get("messages").get(0).get("id").asText()).isEqualTo(sam.getId() + ":s1");
        assertThat(result.get("messages").get(0).get("inbox").asText()).isEqualTo("Sam");
        assertThat(result.get("messages").get(0).has("text")).isFalse();
        assertThat(result.get("inboxesSearched")).extracting(JsonNode::asText).containsExactlyInAnyOrder("Alex", "Sam");
    }

    @Test
    void searchMailLogsEachInboxSearchedWithTheCallingToken() throws Exception {
        given(mailProvider.search(inbox(alex), any(), anyInt())).willReturn(List.of(header("a1", "Renewal", MONDAY)));

        mainAgent.call("search_mail", Map.of("query", "subject:renewal", "member", "alex"));

        assertThat(accessRepository.findAllByInbox(alex)).singleElement().satisfies(access -> {
            assertThat(access.getKind()).isEqualTo(MailAccessKind.SEARCH);
            assertThat(access.getDetail()).isEqualTo("subject:renewal");
            assertThat(access.getResultCount()).isEqualTo(1);
            assertThat(access.getAgentTokenId()).isEqualTo(mainToken.token().getId());
        });
        assertThat(accessRepository.findAllByInbox(sam)).isEmpty();
    }

    @Test
    void searchMailNamesAnInboxThatTheProviderRefusesAndSearchesTheRest() throws Exception {
        given(mailProvider.search(inbox(alex), any(), anyInt())).willThrow(new IOException("401 Unauthorized"));
        given(mailProvider.search(inbox(sam), any(), anyInt())).willReturn(List.of());

        JsonNode result = mainAgent.call("search_mail", Map.of("query", "insurance"));

        assertThat(result.get("inboxesSearched")).extracting(JsonNode::asText).containsExactly("Sam");
        assertThat(result.get("inboxesNotSearched")).extracting(JsonNode::asText)
                .containsExactly("Alex: the mail provider refused the search");
    }

    @Test
    void searchMailStopsAtTheHourlyLimitOfInboxSearches() throws Exception {
        given(mailProvider.search(any(), any(), anyInt())).willReturn(List.of());
        mainAgent.call("search_mail", Map.of("query", "one"));
        mainAgent.call("search_mail", Map.of("query", "two", "member", "Alex"));

        CallToolResult refused = mainAgent.callTool("search_mail", Map.of("query", "three"));

        assertThat(refused.isError()).isTrue();
        assertThat(McpTestClient.textOf(refused))
                .isEqualTo("The household used its 3 mail inbox searches for this hour. Try again later.");
    }

    @Test
    void searchMailFindsAMemberByTheNameThatTheHouseholdUses() {
        alex.getPublicDetails().setName("Alex Harding");
        alex.getPublicDetails().setGivenName("Alex");
        appUserRepository.save(alex);

        for (String name : List.of("Alex", " alex harding ")) {
            mainAgent.call("search_mail", Map.of("query", "two", "member", name));
        }
    }

    @Test
    void searchMailRefusesAMemberWhoHasNotConnectedAnInbox() {
        CallToolResult result = mainAgent.callTool("search_mail", Map.of("query", "anything", "member", "Robin"));

        assertThat(result.isError()).isTrue();
        assertThat(McpTestClient.textOf(result)).isEqualTo("Robin has not connected an inbox.");
        verifyNoInteractions(mailProvider);
    }

    // --- read_mail

    @Test
    void readMailGivesTheTextAndLogsTheReadWithTheSubject() throws Exception {
        given(mailProvider.read(inbox(sam), eq("s1"))).willReturn(new Message("s1", "Aviva <renewals@aviva.co.uk>", "sam@example.com",
                "Your car insurance renewal", MONDAY, "Your premium is £412.", List.of(new Attachment("schedule.pdf", "application/pdf", 52_000))));

        JsonNode message = mainAgent.call("read_mail", Map.of("id", sam.getId() + ":s1"));

        assertThat(message.get("text").asText()).isEqualTo("Your premium is £412.");
        assertThat(message.get("inbox").asText()).isEqualTo("Sam");
        assertThat(message.get("attachments").get(0).get("name").asText()).isEqualTo("schedule.pdf");
        assertThat(accessRepository.findAllByInbox(sam)).singleElement().satisfies(access -> {
            assertThat(access.getKind()).isEqualTo(MailAccessKind.READ);
            assertThat(access.getDetail()).isEqualTo("Your car insurance renewal");
            assertThat(access.getMessageId()).isEqualTo("s1");
            assertThat(access.getAgentTokenId()).isEqualTo(mainToken.token().getId());
        });
    }

    @Test
    void readMailRefusesAMessageOutsideTheHouseholdsConnectedInboxes() {
        CallToolResult otherHousehold = mainAgent.callTool("read_mail", Map.of("id", otherHouseholdMember.getId() + ":x1"));
        CallToolResult notAnId = mainAgent.callTool("read_mail", Map.of("id", "x1"));

        assertThat(McpTestClient.textOf(otherHousehold))
                .isEqualTo("No connected inbox in the household has the message " + otherHouseholdMember.getId() + ":x1");
        assertThat(McpTestClient.textOf(notAnId)).isEqualTo("id must be an id from search_mail, not 'x1'.");
        verifyNoInteractions(mailProvider);
    }

    @Test
    void readMailStopsAtTheHourlyLimitOfReads() throws Exception {
        given(mailProvider.read(any(), any())).willReturn(new Message("a1", null, null, "Subject", MONDAY, "", List.of()));
        mainAgent.call("read_mail", Map.of("id", alex.getId() + ":a1"));
        mainAgent.call("read_mail", Map.of("id", alex.getId() + ":a1"));

        CallToolResult refused = mainAgent.callTool("read_mail", Map.of("id", alex.getId() + ":a1"));

        assertThat(McpTestClient.textOf(refused))
                .isEqualTo("The household used its 2 mail reads for this hour. Try again later.");
    }

    // --- read_attachment

    @Test
    void readAttachmentGivesTheTextOfAPdfAndLogsItWithItsName() throws Exception {
        samReceived(new Attachment("schedule.pdf", "application/octet-stream", 52_000));
        given(mailProvider.download(inbox(sam), eq("s1"), eq("schedule.pdf"))).willReturn(TestPdfs.withText("Cover ends 8 January 2027"));

        JsonNode attachment = mainAgent.call("read_attachment", Map.of("id", sam.getId() + ":s1", "name", "schedule.pdf"));

        assertThat(attachment.get("text").asText()).isEqualTo("Cover ends 8 January 2027");
        assertThat(accessRepository.findAllByInbox(sam)).singleElement().satisfies(access -> {
            assertThat(access.getKind()).isEqualTo(MailAccessKind.READ);
            assertThat(access.getDetail()).isEqualTo("schedule.pdf, from: Your car insurance renewal");
            assertThat(access.getMessageId()).isEqualTo("s1");
        });
    }

    @Test
    void readAttachmentDownloadsOnlyAPdfOfTheMessageThatIsNotTooLarge() throws Exception {
        samReceived(new Attachment("photo.jpg", "image/jpeg", 1_000), new Attachment("huge.pdf", "application/pdf", 11_000_000));

        assertThat(refusalOf("photo.jpg")).isEqualTo("Hestia can read only PDF attachments, and 'photo.jpg' is image/jpeg.");
        assertThat(refusalOf("huge.pdf")).isEqualTo("'huge.pdf' is too large. Hestia reads attachments up to 10 MB.");
        assertThat(refusalOf("other.pdf")).isEqualTo("The message has no attachment 'other.pdf'. It has: [photo.jpg, huge.pdf].");
        verify(mailProvider, never()).download(any(), any(), any());
    }

    @Test
    void readAttachmentRefusesAMessageOfAnotherHousehold() {
        CallToolResult refused = mainAgent.callTool("read_attachment",
                Map.of("id", otherHouseholdMember.getId() + ":x1", "name", "schedule.pdf"));

        assertThat(McpTestClient.textOf(refused))
                .isEqualTo("No connected inbox in the household has the message " + otherHouseholdMember.getId() + ":x1");
        verifyNoInteractions(mailProvider);
    }

    @Test
    void readAttachmentCountsTowardsTheHourlyLimitOfReads() throws Exception {
        samReceived(new Attachment("scan.pdf", "application/pdf", 1_000));
        given(mailProvider.download(any(), any(), any())).willReturn(TestPdfs.withText(""));
        assertThat(refusalOf("scan.pdf")).startsWith("The PDF holds no text.");
        assertThat(refusalOf("scan.pdf")).startsWith("The PDF holds no text.");

        assertThat(refusalOf("scan.pdf")).isEqualTo("The household used its 2 mail reads for this hour. Try again later.");
    }

    // --- helpers

    private void samReceived(Attachment... attachments) throws Exception {
        given(mailProvider.read(inbox(sam), eq("s1"))).willReturn(new Message("s1", "Aviva <renewals@aviva.co.uk>", "sam@example.com",
                "Your car insurance renewal", MONDAY, "Your schedule is attached.", List.of(attachments)));
    }

    private String refusalOf(String attachmentName) {
        CallToolResult result = mainAgent.callTool("read_attachment", Map.of("id", sam.getId() + ":s1", "name", attachmentName));
        assertThat(result.isError()).isTrue();
        return McpTestClient.textOf(result);
    }

    private AppUser connectedMember(String name, FamilyGroup memberHousehold) {
        String displayName = Character.toUpperCase(name.charAt(0)) + name.substring(1);
        AppUser member = createTestUserWithFamily(uniqueEmail(name), displayName, memberHousehold);
        connectionRepository.save(new MailConnection(member, MailProviderKind.GMAIL, member.getEmail()));
        return member;
    }

    /** The server loads its own copy of the member, so match by id. */
    private static AppUser inbox(AppUser member) {
        return argThat(candidate -> candidate != null && candidate.getId().equals(member.getId()));
    }

    private static Header header(String id, String subject, Instant date) {
        return new Header(id, "Tesco <orders@tesco.com>", subject, date, List.of());
    }

    private int statusOfToolList(String path, String token) throws Exception {
        return McpTestClient.statusOfToolList(baseUrl() + contextPath + path, token);
    }

    private String baseUrl() {
        return "http://localhost:" + port;
    }
}
