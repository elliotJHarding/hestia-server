package com.harding.hestia.service.chat;

import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatMessage;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.ChatMessageRepository;
import com.harding.hestia.service.push.PushNotifications;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * Tells the member's phones about a finished reply, with the answer in the notification. It waits a moment first:
 * a member who reads the reply in the open app or on the web needs no notification.
 */
@Component
public class ReplyNotifier {

    private static final int MAX_TITLE = 60;
    private static final int MAX_BODY = 140;

    private final ChatMessageRepository messages;
    private final PushNotifications notifications;
    private final TransactionTemplate transaction;
    private final Executor afterMemberHadTimeToSee;

    public ReplyNotifier(ChatMessageRepository messages, PushNotifications notifications,
                         TransactionTemplate transaction, TaskExecutor taskExecutor,
                         @Value("${hestia.push.reply-unseen-after-ms:10000}") long unseenAfterMs) {
        this.messages = messages;
        this.notifications = notifications;
        this.transaction = transaction;
        this.afterMemberHadTimeToSee =
                CompletableFuture.delayedExecutor(unseenAfterMs, TimeUnit.MILLISECONDS, taskExecutor);
    }

    private record Notice(AppUser member, UUID chatId, String title, String body) {
    }

    public void notifyUnlessSeen(Long replyId) {
        afterMemberHadTimeToSee.execute(() -> unseenNotice(replyId).ifPresent(notice ->
                notifications.chatReply(notice.member(), notice.chatId(), notice.title(), notice.body())));
    }

    /** Empty when a screen showed the reply, or when the chat is gone. */
    private Optional<Notice> unseenNotice(Long replyId) {
        return transaction.execute(status -> messages.findById(replyId)
                .filter(reply -> !reply.isSeen())
                .map(ReplyNotifier::noticeOf));
    }

    private static Notice noticeOf(ChatMessage reply) {
        ChatConversation chat = reply.getConversation();
        List<ChatMessage> questions = chat.getMessages().stream()
                .filter(message -> message.getAuthor() == ChatMessage.Author.MEMBER && message.getId() < reply.getId())
                .toList();
        String question = questions.getLast().getText();
        if (!reply.isCompletedAgentReply()) {
            return new Notice(chat.getOwner(), chat.getId(), "Hestia could not answer", ReplyPreview.cut(question, MAX_BODY));
        }
        boolean finishedTask = chat.getTask() != null && questions.size() == 1;
        String title = finishedTask ? taskTitle(chat) : ReplyPreview.cut(question, MAX_TITLE);
        return new Notice(chat.getOwner(), chat.getId(), title, ReplyPreview.of(reply.getText(), MAX_BODY));
    }

    private static String taskTitle(ChatConversation chat) {
        return switch (chat.getTask()) {
            case DISCOVERY -> StringUtils.capitalize(chat.getArea()) + " filled in";
            case CAR_PICTURE -> "Your car's picture";
            case TRIP_PICTURE -> "Your trip's picture";
            case HOUSE_PICTURE -> "Your house's picture";
            case HOUSE_LOOK -> "Your house's new look";
            case CALENDAR_LOOK -> "Your calendars";
        };
    }
}
