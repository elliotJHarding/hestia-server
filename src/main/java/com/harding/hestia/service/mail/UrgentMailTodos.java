package com.harding.hestia.service.mail;

import com.harding.hestia.entity.mail.MailTriage;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.MailTriageRepository;
import com.harding.hestia.service.area.TodoService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/** The urgent todos that triages added, and that the member's phone was not told about yet. */
@Component
public class UrgentMailTodos {

    private final MailTriageRepository triages;
    private final TodoService todos;

    public UrgentMailTodos(MailTriageRepository triages, TodoService todos) {
        this.triages = triages;
        this.todos = todos;
    }

    /** How many there are. The caller tells the member, so the next call counts only newer ones. */
    @Transactional
    public int take(AppUser member) {
        List<MailTriage> finished = triages.findAllByMemberAndNotificationDueTrue(member);
        int urgent = finished.stream().map(MailTriage::getStartedAt).min(Instant::compareTo)
                .map(since -> todos.urgentFromAgentSince(member.getFamilyGroup(), since))
                .orElse(0);
        finished.forEach(MailTriage::notified);
        return urgent;
    }
}
