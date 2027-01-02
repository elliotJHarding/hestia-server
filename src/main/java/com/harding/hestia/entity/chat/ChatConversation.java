package com.harding.hestia.entity.chat;

import com.harding.hestia.service.crypto.EncryptedTextConverter;
import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.user.AppUser;
import jakarta.persistence.*;
import org.hibernate.annotations.ColumnDefault;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One chat between a member and the agent. Private to its owner.
 * The id doubles as the A2A contextId, so each conversation is its own agent session.
 */
@Entity
@Table(indexes = @Index(name = "idx_chat_conversation_owner", columnList = "owner_id"))
public class ChatConversation {

    private static final int TITLE_LENGTH = 60;
    private static final String PICTURE_TITLE = "Photo";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    private AppUser owner;

    /** The area the chat belongs to, for example "insurance". Null for no area. */
    private String area;

    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String title;

    /** The todo that the chat is about. Null for none. Not a link: a member can delete the todo and keep the chat. */
    private UUID todoId;

    /** Null for a chat that the member started. */
    @Enumerated(EnumType.STRING)
    private ChatTask task;

    /**
     * True once the agent read mail while this chat waited, or got the result of a job in which the browser was signed in.
     * Both can hold private facts and the words of others.
     */
    @Column(nullable = false)
    @ColumnDefault("false")
    private boolean mailRead;

    @Column(nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "conversation", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<ChatMessage> messages = new ArrayList<>();

    protected ChatConversation() {
    }

    public ChatConversation(AppUser owner, String area) {
        this(owner, area, null);
    }

    public ChatConversation(AppUser owner, String area, ChatTask task) {
        this.owner = owner;
        this.area = area;
        this.task = task;
        this.updatedAt = Instant.now();
    }

    /** A chat about one todo has the todo's title. */
    public static ChatConversation about(Todo todo, AppUser owner) {
        ChatConversation conversation = new ChatConversation(owner, null);
        conversation.todoId = todo.getId();
        conversation.title = todo.getTitle();
        return conversation;
    }

    /** The first message names the chat. A message can be pictures only, with empty text. */
    public ChatMessage addMemberMessage(String text) {
        if (title == null) {
            title = text.isEmpty() ? PICTURE_TITLE : text.length() <= TITLE_LENGTH ? text : text.substring(0, TITLE_LENGTH - 1).strip() + "…";
        }
        return add(ChatMessage.fromMember(this, text));
    }

    public ChatMessage addPendingAgentReply() {
        return add(ChatMessage.pendingAgentReply(this));
    }

    public boolean isAwaitingReply() {
        return messages.stream().anyMatch(ChatMessage::isPending);
    }

    /** True until the agent's first reply arrives. Until then, each message carries the chat's context. */
    public boolean isUnknownToAgent() {
        return messages.stream().noneMatch(ChatMessage::isAgentsOwnReply);
    }

    /**
     * What Hestia's browser found. The chat keeps its last change: preferences that changed since then still go to the
     * agent with the next message.
     */
    public ChatMessage addWebAnswer(String text) {
        ChatMessage answer = ChatMessage.foundOnTheWeb(this, text);
        messages.add(answer);
        return answer;
    }

    /** What the browser found since the agent last replied. The agent does not know it yet. */
    public List<ChatMessage> webAnswersNewToAgent() {
        long lastReply = messages.stream().filter(ChatMessage::isAgentsOwnReply).mapToLong(ChatMessage::getId).max().orElse(0);
        return messages.stream().filter(message -> message.isFromWeb() && message.getId() > lastReply).toList();
    }

    /** True while the agent works on what the server asked. A member can write in the chat after that. */
    public boolean isDoingServersTask() {
        return task != null && messages.stream().filter(message -> message.getAuthor() == ChatMessage.Author.MEMBER).count() == 1;
    }

    /** An email or a website can speak through the chat, so a call from it is not surely the member's own word. */
    public boolean canHoldWordsOfOthers() {
        return mailRead || messages.stream().anyMatch(ChatMessage::isFromWeb);
    }

    public void mailWasRead() {
        mailRead = true;
    }

    public void wordsOfOthersWereRead() {
        mailRead = true;
    }

    /** When the member wrote what the agent last replied to. All that came later is new to the agent. */
    public Instant lastAgentReplyAt() {
        return messages.stream().filter(ChatMessage::isAgentsOwnReply).map(ChatMessage::getCreatedAt).max(Instant::compareTo).orElse(Instant.EPOCH);
    }

    public String a2aContextId() {
        return "hestia-chat-" + id;
    }

    private ChatMessage add(ChatMessage message) {
        messages.add(message);
        updatedAt = Instant.now();
        return message;
    }

    public UUID getId() { return id; }
    public AppUser getOwner() { return owner; }
    public String getArea() { return area; }
    public String getTitle() { return title; }
    public UUID getTodoId() { return todoId; }
    public ChatTask getTask() { return task; }
    public boolean isMailRead() { return mailRead; }
    public Instant getUpdatedAt() { return updatedAt; }
    public List<ChatMessage> getMessages() { return messages; }
}
