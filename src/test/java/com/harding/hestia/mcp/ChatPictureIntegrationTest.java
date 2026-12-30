package com.harding.hestia.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.base.TestPictures;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.AgentTokenRepository;
import com.harding.hestia.repository.ChatConversationRepository;
import com.harding.hestia.service.agent.A2aClient;
import com.harding.hestia.service.agent.A2aTask;
import com.harding.hestia.service.agent.AgentTokenService;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.ImageContent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.awt.image.BufferedImage;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A member sends pictures in a chat, and the agent looks at them. The agent is an A2A mock that calls the real MCP
 * server over HTTP. Not transactional: the server asks the agent after the commit, on another thread.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ChatPictureIntegrationTest extends BaseControllerTest {

    private static final byte[] LETTER = TestPictures.jpeg(600, 800);
    private static final byte[] LABEL = TestPictures.jpeg(400, 300);

    @MockitoBean
    private A2aClient a2aClient;

    @Autowired
    private AgentTokenService agentTokenService;
    @Autowired
    private AgentTokenRepository agentTokenRepository;
    @Autowired
    private ChatConversationRepository conversations;
    @Autowired
    private JdbcTemplate jdbc;

    @Value("${server.servlet.context-path:}")
    private String contextPath;

    private AppUser sam;
    private AppUser robin;
    private UUID chat;
    /** What the server sends to Sam's agent. */
    private final CompletableFuture<String> messageToAgent = new CompletableFuture<>();

    @BeforeEach
    void setUp() throws Exception {
        super.baseSetUp();
        sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", createTestFamilyGroup("Harding"));
        robin = createTestUserWithFamily(uniqueEmail("robin"), "Robin", createTestFamilyGroup("Other"));
        chat = startChat(sam);
        given(a2aClient.sendMessage(any(), any(), any(), any())).willAnswer(invocation -> {
            messageToAgent.complete(invocation.getArgument(3));
            return new A2aTask(UUID.randomUUID().toString(), "TASK_STATE_COMPLETED", "It renews on 14 January.");
        });
    }

    @AfterEach
    void removeAgentTokens() {
        List.of(sam, robin).forEach(member -> agentTokenRepository.deleteAll(
                agentTokenRepository.findAllByHouseholdOrderByCreatedAt(member.getFamilyGroup())));
    }

    @Test
    void theAgentSeesThePicturesThatTheMessageNames() throws Exception {
        List<String> ids = pictureIds(send("When does this renew?", LETTER, LABEL).andExpect(status().isOk()));

        assertThat(messageToAgent()).contains("When does this renew?")
                .endsWith("[Pictures with this message: 2. Look at each one with hestia__view_chat_picture before you reply. Ids: %s]"
                        .formatted(String.join(", ", ids)));
        BufferedImage letter = pictureSeenBy(sam, ids.getFirst());
        assertThat(letter.getWidth()).isEqualTo(600);
        assertThat(letter.getHeight()).isEqualTo(800);
        assertThat(pictureSeenBy(sam, ids.getLast()).getWidth()).isEqualTo(400);
    }

    @Test
    void theAppGetsThePicture() throws Exception {
        String id = pictureIds(send("Look", LETTER)
                .andExpect(jsonPath("$.messages[1].pictures").isEmpty())).getFirst();

        mockMvc.perform(authenticatedGet(pictureUrl(id), sam))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG));
    }

    @Test
    void aPictureNeedsNoWords() throws Exception {
        send(null, LETTER)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Photo"))
                .andExpect(jsonPath("$.messages[0].text").value(""));

        assertThat(messageToAgent()).contains("[Pictures with this message: 1.");
    }

    @Test
    void aPictureIsPrivateToItsMemberAndTheirAgent() throws Exception {
        String id = pictureIds(send("Look", LETTER)).getFirst();

        mockMvc.perform(authenticatedGet(pictureUrl(id), robin)).andExpect(status().isNotFound());
        try (McpTestClient robinsAgent = agentOf(robin, AgentTokenClass.MAIN)) {
            assertThat(view(robinsAgent, id).isError()).isTrue();
        }
        try (McpTestClient samsReader = agentOf(sam, AgentTokenClass.READER)) {
            assertThat(samsReader.toolNames()).doesNotContain("view_chat_picture");
        }
    }

    @Test
    void aPictureIsEncryptedInTheDatabase() throws Exception {
        String id = pictureIds(send("Look", LETTER)).getFirst();

        byte[] stored = jdbc.queryForObject("select jpeg from chat_picture where id = ?", byte[].class, UUID.fromString(id));

        assertThat(TestPictures.read(stored)).as("the stored bytes as a picture").isNull();
    }

    /** A photographed letter holds a stranger's words. After it, a preference waits for a member's yes. */
    @Test
    void aPictureThatTheAgentSawCountsAsWordsFromOutside() throws Exception {
        CompletableFuture<Boolean> marked = new CompletableFuture<>();
        given(a2aClient.sendMessage(any(), any(), any(), any())).willAnswer(invocation -> {
            String message = invocation.getArgument(3);
            pictureSeenBy(sam, message.substring(message.lastIndexOf(' ') + 1, message.length() - 1));
            marked.complete(conversations.findByIdAndOwner(chat, sam).orElseThrow().isMailRead());
            return new A2aTask(UUID.randomUUID().toString(), "TASK_STATE_COMPLETED", "Noted.");
        });

        send("Look", LETTER);

        assertThat(marked.get(10, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void aMessageWithTooManyPicturesOrAnotherFileReachesNoAgent() throws Exception {
        send("Look", LABEL, LABEL, LABEL, LABEL, LABEL).andExpect(status().isBadRequest());
        send("Look", "not a picture".getBytes()).andExpect(status().isBadRequest());

        mockMvc.perform(authenticatedGet("/chat/conversations/" + chat, sam))
                .andExpect(jsonPath("$.messages.length()").value(0));
        verifyNoInteractions(a2aClient);
    }

    private ResultActions send(String text, byte[]... pictures) throws Exception {
        var request = multipart("/chat/conversations/" + chat + "/messages");
        for (byte[] picture : pictures) {
            request.file(new MockMultipartFile("picture", "photo.jpg", MediaType.IMAGE_JPEG_VALUE, picture));
        }
        if (text != null) {
            request.param("text", text);
        }
        return mockMvc.perform(request.with(SecurityMockMvcRequestPostProcessors.user(sam)));
    }

    private String messageToAgent() throws Exception {
        return messageToAgent.get(10, TimeUnit.SECONDS);
    }

    private BufferedImage pictureSeenBy(AppUser member, String id) {
        try (McpTestClient agent = agentOf(member, AgentTokenClass.MAIN)) {
            ImageContent image = (ImageContent) view(agent, id).content().getFirst();
            assertThat(image.mimeType()).isEqualTo("image/jpeg");
            return TestPictures.read(Base64.getDecoder().decode(image.data()));
        }
    }

    private static CallToolResult view(McpTestClient agent, String id) {
        return agent.callTool("view_chat_picture", Map.of("id", id));
    }

    private McpTestClient agentOf(AppUser member, AgentTokenClass tokenClass) {
        String secret = agentTokenService.issue(member, tokenClass).secret();
        String path = tokenClass == AgentTokenClass.READER ? "/mcp/reader" : "/mcp";
        return new McpTestClient("http://localhost:" + port, contextPath + path, secret, objectMapper);
    }

    private List<String> pictureIds(ResultActions sent) throws Exception {
        JsonNode ids = objectMapper.readTree(sent.andReturn().getResponse().getContentAsString()).at("/messages/0/pictures");
        return List.of(objectMapper.convertValue(ids, String[].class));
    }

    private String pictureUrl(String id) {
        return "/chat/conversations/" + chat + "/pictures/" + id;
    }

    private UUID startChat(AppUser member) throws Exception {
        String response = mockMvc.perform(authenticatedPost("/chat/conversations", member).content("{}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(objectMapper.readTree(response).path("id").asText());
    }
}
