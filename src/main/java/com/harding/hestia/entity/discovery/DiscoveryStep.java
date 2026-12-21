package com.harding.hestia.entity.discovery;

import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatMessage;
import com.harding.hestia.entity.user.AppUser;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/**
 * One area of a member's discovery run, for example Cars. The server starts the steps of a run one at a time,
 * each in its own chat in that area, so that each agent session has one area to work on.
 */
@Entity
@Table(indexes = @Index(name = "idx_discovery_step_member", columnList = "member_id, run_id"))
public class DiscoveryStep {

    public enum Status { WAITING, WORKING, DONE, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    private AppUser member;

    /** The steps of one run share it. */
    @Column(nullable = false)
    private UUID runId;

    /** The area key, which is also the name of its agent guide. */
    @Column(nullable = false)
    private String area;

    /** Steps start in this order. */
    private int position;

    @Column(nullable = false)
    private Instant queuedAt;

    /** Null until the step starts. */
    @OneToOne
    private ChatConversation conversation;

    protected DiscoveryStep() {
    }

    public DiscoveryStep(AppUser member, UUID runId, String area, int position) {
        this.member = member;
        this.runId = runId;
        this.area = area;
        this.position = position;
        this.queuedAt = Instant.now();
    }

    public void started(ChatConversation conversation) {
        this.conversation = conversation;
    }

    public Status status() {
        if (conversation == null) {
            return Status.WAITING;
        }
        if (conversation.isAwaitingReply()) {
            return Status.WORKING;
        }
        boolean failed = conversation.getMessages().stream()
                .reduce((first, second) -> second)
                .map(last -> last.getStatus() == ChatMessage.Status.FAILED)
                .orElse(false);
        return failed ? Status.FAILED : Status.DONE;
    }

    public boolean isFinished() {
        return status() == Status.DONE || status() == Status.FAILED;
    }

    public UUID getId() { return id; }
    public AppUser getMember() { return member; }
    public UUID getRunId() { return runId; }
    public String getArea() { return area; }
    public int getPosition() { return position; }
    public Instant getQueuedAt() { return queuedAt; }
    public ChatConversation getConversation() { return conversation; }
}
