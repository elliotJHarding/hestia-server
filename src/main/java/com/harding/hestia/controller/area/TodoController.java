package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.AreaDtos.AssigneeInput;
import com.harding.hestia.dto.area.AreaDtos.TodoInput;
import com.harding.hestia.dto.area.AreaDtos.TodoView;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.TodoService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The household's todos: one list that Home shows whole and each area filters. */
@RestController
@RequestMapping("/todos")
public class TodoController {

    private final TodoService todos;

    public TodoController(TodoService todos) {
        this.todos = todos;
    }

    /** The open todos by due date, then those closed in the last 30 days. */
    @GetMapping
    List<TodoView> list(@AuthenticationPrincipal AppUser member) {
        return todos.list(MemberHousehold.of(member), LocalDate.now());
    }

    @PostMapping
    TodoView add(@AuthenticationPrincipal AppUser member, @RequestBody TodoInput todo) {
        return todos.add(MemberHousehold.of(member), todo, Actor.member(member));
    }

    @PutMapping("/{id}")
    TodoView change(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody TodoInput todo) {
        return todos.change(MemberHousehold.of(member), id, todo, Actor.member(member));
    }

    @PostMapping("/{id}/done")
    TodoView done(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        return todos.done(MemberHousehold.of(member), id, Actor.member(member));
    }

    @PostMapping("/{id}/reopen")
    TodoView reopen(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        return todos.reopen(MemberHousehold.of(member), id, Actor.member(member));
    }

    @PutMapping("/{id}/assignee")
    TodoView assign(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody AssigneeInput assignee) {
        return todos.assign(MemberHousehold.of(member), id, assignee.memberId(), member);
    }

    /** A member's own todo goes. A todo from the agent or a rule closes as not needed, so it does not come back. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        todos.remove(MemberHousehold.of(member), id, Actor.member(member));
    }
}
