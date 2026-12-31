package com.harding.hestia.service.mail;

import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.mail.MailTriage;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.MailTriageRepository;
import com.harding.hestia.repository.TodoRepository;
import com.harding.hestia.service.area.TodoService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

/** The todos that triages made from a member's email, and that the member's phone must still hear of. */
@Component
public class MailTodosToTell {

    private final MailTriageRepository triages;
    private final TodoRepository todoRepository;
    private final TodoService todos;

    public MailTodosToTell(MailTriageRepository triages, TodoRepository todoRepository, TodoService todos) {
        this.triages = triages;
        this.todoRepository = todoRepository;
        this.todos = todos;
    }

    /** The members with a finished triage, or with a todo that waits for its date. */
    @Transactional(readOnly = true)
    public List<AppUser> members() {
        return Stream.concat(triages.findAllByNotificationDueTrue().stream().map(MailTriage::getMember),
                        todoRepository.findMembersToTell().stream())
                .distinct().toList();
    }

    /** The ones that cannot wait. The caller tells the member, so the next call gives only others. */
    @Transactional
    public List<Todo> take(AppUser member) {
        List<MailTriage> finished = triages.findAllByMemberAndNotificationDueTrue(member);
        finished.stream().map(MailTriage::getStartedAt).min(Instant::compareTo)
                .ifPresent(since -> todos.keepToTell(member, since));
        finished.forEach(MailTriage::notified);
        return todos.takeToTell(member);
    }
}
