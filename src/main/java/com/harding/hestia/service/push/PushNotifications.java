package com.harding.hestia.service.push;

import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.area.WebJob;
import com.harding.hestia.entity.push.PushDevice;
import com.harding.hestia.entity.review.BriefLine;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.PushDeviceRepository;
import com.harding.hestia.service.area.SafeText;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Tells a member's phones when something needs them, for example a finished chat reply.
 * It names the todo that it is about, also when the agent wrote that title from an email (user, 2026-12-31). It never
 * holds a link or other words from an email or a website, except in the answer to a member's own chat.
 */
@Service
public class PushNotifications {

    private static final Logger log = LoggerFactory.getLogger(PushNotifications.class);

    private static final DateTimeFormatter WEEKDAY = DateTimeFormatter.ofPattern("EEEE", Locale.UK);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM", Locale.UK);

    private final PushDeviceRepository devices;
    private final PushSender sender;

    public PushNotifications(PushDeviceRepository devices, PushSender sender) {
        this.devices = devices;
        this.sender = sender;
    }

    @Transactional
    public void register(AppUser member, String token) {
        devices.findByToken(token).ifPresentOrElse(
                device -> device.registerTo(member),
                () -> devices.save(new PushDevice(token, member)));
    }

    /** One notification for each chat: a newer reply takes the place of the older one. */
    public void chatReply(AppUser member, UUID chatId, String title, String body) {
        String tag = "chat-" + chatId;
        // The app shows the notification itself while it is open, and reads the tag from the data.
        sendSafely(member, new PushMessage(title, body, Map.of("conversationId", chatId.toString(), "tag", tag), tag));
    }

    /** What the agent found in the member's email. One todo opens on a tap, more than one open the list. */
    public void todosFromMail(AppUser member, List<Todo> todos) {
        if (todos.size() == 1) {
            Todo todo = todos.getFirst();
            sendSafely(member, aboutTodo(todo, whenDue(todo.getDueOn(), LocalDate.now())));
        } else if (!todos.isEmpty()) {
            sendSafely(member, new PushMessage(todos.size() + " todos from your email", titlesOf(todos), Map.of("screen", "todos")));
        }
    }

    /** What today's brief is about, with the todos from the member's email that cannot wait. */
    public void brief(AppUser member, List<BriefLine> lines, List<Todo> fromMail) {
        String body = subjectsOf(lines) + (fromMail.isEmpty() ? "" : ". From your email: " + titlesOf(fromMail));
        sendSafely(member, new PushMessage("Hestia", body, Map.of("screen", "home")));
    }

    /** Other people can read a lock screen, so a line that is for this member only is counted and not named. */
    private static String subjectsOf(List<BriefLine> lines) {
        Stream<String> named = lines.stream().filter(line -> !line.onlyForOneMember()).map(BriefLine::subject);
        long unnamed = lines.stream().filter(BriefLine::onlyForOneMember).count();
        Stream<String> counted = unnamed == 0 ? Stream.empty() : Stream.of(unnamed == 1 ? "1 private reminder" : unnamed + " private reminders");
        return Stream.concat(named, counted).collect(Collectors.joining(" · "));
    }

    public void todoAssigned(AppUser assignee, String by, Todo todo) {
        sendSafely(assignee, aboutTodo(todo, by + " gave you this todo"));
    }

    /** The member asked for the job, so this also comes in the night. */
    /** words are Hestia's own, and never a website's. */
    public void webJobNeedsMember(WebJob job, String words) {
        if (job.getTodo() != null) {
            webJob(job.getAskedBy(), job.getTodo(), words);
        } else {
            chatReply(job.getAskedBy(), job.getChat().getId(), job.getChat().getTitle(), words);
        }
    }

    public void webJobEnded(AppUser member, Todo todo, boolean done, boolean foundPart) {
        webJob(member, todo, done ? "Hestia has finished this" : foundPart ? "Hestia found part of this" : "Hestia couldn't finish this");
    }

    /** Not the runner's words: a website can choose them. */
    private void webJob(AppUser member, Todo todo, String body) {
        String tag = "web-job-" + todo.getId();
        sendSafely(member, new PushMessage(titleOf(todo), body,
                Map.of("screen", "todos", "todoId", todo.getId().toString(), "tag", tag), tag));
    }

    private static PushMessage aboutTodo(Todo todo, String body) {
        return new PushMessage(titleOf(todo), body, Map.of("screen", "todos", "todoId", todo.getId().toString()));
    }

    private static String titlesOf(List<Todo> todos) {
        return todos.stream().map(PushNotifications::titleOf).collect(Collectors.joining(" · "));
    }

    /** An email can put a link in a title, and a phone can make it work on a tap. */
    private static String titleOf(Todo todo) {
        String title = SafeText.withoutLinks(todo.getTitle());
        return title.isEmpty() ? "A todo" : title;
    }

    private static String whenDue(LocalDate dueOn, LocalDate today) {
        if (dueOn == null) {
            return "From your email";
        }
        long days = ChronoUnit.DAYS.between(today, dueOn);
        if (days < 0) {
            return "Was due " + DAY.format(dueOn);
        }
        if (days == 0) {
            return "Due today";
        }
        if (days == 1) {
            return "Due tomorrow";
        }
        return "Due " + (days < 7 ? WEEKDAY : DAY).format(dueOn);
    }

    public void mailAccessLost(AppUser member) {
        sendSafely(member, new PushMessage("Hestia", "Hestia can no longer read your inbox. Connect it again.",
                Map.of("screen", "household")));
    }

    /** A push fault never fails the work that the notification is about: it is logged only. */
    private void sendSafely(AppUser member, PushMessage message) {
        try {
            send(member, message);
        } catch (RuntimeException e) {
            log.warn("Could not send a notification to member {}", member.getId(), e);
        }
    }

    private void send(AppUser member, PushMessage message) {
        List<String> tokens = devices.findAllByOwner(member).stream().map(PushDevice::getToken).toList();
        if (tokens.isEmpty()) {
            return;
        }
        Set<String> unknown = sender.send(tokens, message);
        if (!unknown.isEmpty()) {
            devices.deleteAllByTokenIn(unknown);
        }
    }
}
