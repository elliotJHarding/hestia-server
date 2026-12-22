package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.AreaDtos.AnswerInput;
import com.harding.hestia.dto.area.AreaDtos.QuestionView;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.QuestionService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** What Hestia asks the household. A question for one member does not exist for the other members. */
@RestController
@RequestMapping("/questions")
public class QuestionController {

    private final QuestionService questions;

    public QuestionController(QuestionService questions) {
        this.questions = questions;
    }

    /** The waiting, answered and ended questions, oldest first. */
    @GetMapping
    List<QuestionView> list(@AuthenticationPrincipal AppUser member) {
        return questions.listFor(inHousehold(member));
    }

    /** The first answer. 409 when another member answered in the meantime. */
    @PostMapping("/{id}/answer")
    QuestionView answer(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody AnswerInput input) {
        return questions.answer(inHousehold(member), id, input.answer());
    }

    @PutMapping("/{id}/answer")
    QuestionView changeAnswer(@AuthenticationPrincipal AppUser member, @PathVariable UUID id,
                              @RequestBody AnswerInput input) {
        return questions.changeAnswer(inHousehold(member), id, input.answer());
    }

    /** "Don't ask this". */
    @PostMapping("/{id}/end")
    QuestionView end(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        return questions.end(inHousehold(member), id);
    }

    private static AppUser inHousehold(AppUser member) {
        MemberHousehold.of(member);
        return member;
    }
}
