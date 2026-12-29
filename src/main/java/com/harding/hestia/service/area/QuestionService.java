package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.AgentQuestionInput;
import com.harding.hestia.dto.area.AreaDtos.QuestionView;
import com.harding.hestia.entity.area.Question;
import com.harding.hestia.entity.area.QuestionContent;
import com.harding.hestia.entity.area.QuestionContent.QuickAnswer;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.QuestionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static com.harding.hestia.service.area.Fields.atMost;
import static com.harding.hestia.service.area.Fields.orKept;
import static com.harding.hestia.service.area.Fields.required;
import static com.harding.hestia.service.area.Fields.requiredLong;

/**
 * What Hestia asks the household outside a chat. The agent asks, and works from its guess until a member answers.
 * The first answer counts for the household, and each member can change it.
 */
@Service
public class QuestionService {

    /** Hestia asks little: the agent cannot fill Home with questions. */
    static final int MAX_WAITING = 5;

    private static final int MAX_FACTS = 20;
    private static final int MIN_ANSWERS = 2;
    private static final int MAX_ANSWERS = 5;
    private static final int MAX_FOOD_RULES = 12;

    private final QuestionRepository questions;
    private final Households households;

    public QuestionService(QuestionRepository questions, Households households) {
        this.questions = questions;
        this.households = households;
    }

    /** Every question of the household, oldest first, with its answer. For the agent. */
    @Transactional(readOnly = true)
    public List<QuestionView> list(UUID householdId) {
        return questions.findAllByHouseholdOrderByAskedAt(households.get(householdId)).stream()
                .map(QuestionService::view)
                .toList();
    }

    /** The questions that this member can see, oldest first. */
    @Transactional(readOnly = true)
    public List<QuestionView> listFor(AppUser member) {
        return questions.findAllByHouseholdOrderByAskedAt(member.getFamilyGroup()).stream()
                .filter(question -> question.isFor(member))
                .map(QuestionService::view)
                .toList();
    }

    /** Asks a question once. A topic that Hestia already asked about gives back that question, with its answer. */
    @Transactional
    public QuestionView ask(UUID householdId, AgentQuestionInput input) {
        FamilyGroup household = households.get(householdId);
        AppUser member = households.memberNamed(household, input.member());
        String topic = Topics.required(input.topic());
        return questions.findFirstByHouseholdAndMemberAndTopic(household, member, topic)
                .map(QuestionService::view)
                .orElseGet(() -> view(questions.save(newQuestion(household, member, topic, input))));
    }

    /** The first answer. When another member answered in the meantime, this member must see that answer first. */
    @Transactional
    public QuestionView answer(AppUser member, UUID id, String answer) {
        return change(member, id, question -> {
            requireNotAnswered(question);
            question.answer(requiredLong("answer", answer), Households.nameOf(member));
        });
    }

    @Transactional
    public QuestionView changeAnswer(AppUser member, UUID id, String answer) {
        return change(member, id, question -> question.answer(requiredLong("answer", answer), Households.nameOf(member)));
    }

    /** The member does not want this question. An answer can still come later. */
    @Transactional
    public QuestionView end(AppUser member, UUID id) {
        return change(member, id, question -> {
            requireNotAnswered(question);
            question.end(Households.nameOf(member));
        });
    }

    private QuestionView change(AppUser member, UUID id, Consumer<Question> change) {
        Question question = questions.findByIdAndHousehold(id, member.getFamilyGroup())
                .filter(found -> found.isFor(member))
                .orElseThrow(() -> new ItemNotFoundException("The household has no question " + id + "."));
        change.accept(question);
        return view(question);
    }

    private static void requireNotAnswered(Question question) {
        if (question.getStatus() == Question.Status.ANSWERED) {
            throw new AlreadyAnsweredException(question.getDecidedBy(), question.getAnswer());
        }
    }

    private Question newQuestion(FamilyGroup household, AppUser member, String topic, AgentQuestionInput input) {
        if (questions.countByHouseholdAndStatus(household, Question.Status.WAITING) >= MAX_WAITING) {
            throw new IllegalArgumentException(("%d questions already wait for an answer. Work from your guess, and "
                    + "ask this another time.").formatted(MAX_WAITING));
        }
        Question.Kind kind = orKept(input.kind(), Question.Kind.CHOICE);
        String text = required("text", input.text());
        String guess = required("guess", input.guess());
        Question question = switch (kind) {
            case CHOICE -> new Question(household, member, kind, topic, text, required("evidence", input.evidence()),
                    new QuestionContent(required("finding", input.finding()), factsOf(input),
                            quickAnswersOf(input)), guess);
            case FOOD_RULES -> new Question(household, member, kind, topic, text, null,
                    new QuestionContent(null, List.of(), foodRulesOf(input)), guess);
        };
        requireSafe(question);
        return question;
    }

    private static List<String> factsOf(AgentQuestionInput input) {
        List<String> facts = atMost("facts", input.facts(), MAX_FACTS).stream()
                .map(fact -> required("facts", fact))
                .toList();
        if (facts.isEmpty()) {
            throw new IllegalArgumentException("facts is required: a member must be able to check why you ask.");
        }
        return facts;
    }

    private static List<QuickAnswer> quickAnswersOf(AgentQuestionInput input) {
        return severalDifferent(atMost("answers", input.answers(), MAX_ANSWERS).stream()
                .map(quick -> new QuickAnswer(required("answer", quick.answer()), required("then", quick.then())))
                .toList());
    }

    private static List<QuickAnswer> foodRulesOf(AgentQuestionInput input) {
        return severalDifferent(atMost("answers", input.answers(), MAX_FOOD_RULES).stream()
                .map(rule -> new QuickAnswer(required("answer", rule.answer()), null))
                .toList());
    }

    private static List<QuickAnswer> severalDifferent(List<QuickAnswer> answers) {
        if (answers.size() < MIN_ANSWERS) {
            throw new IllegalArgumentException("answers needs at least %d answers.".formatted(MIN_ANSWERS));
        }
        if (answers.stream().map(QuickAnswer::answer).distinct().count() < answers.size()) {
            throw new IllegalArgumentException("Each answer must be different.");
        }
        return answers;
    }

    private static void requireSafe(Question question) {
        Stream<String> answers = question.getContent().answers().stream()
                .flatMap(quick -> Stream.of(quick.answer(), quick.then()));
        List<String> shown = Stream.of(
                        Stream.of(question.getText(), question.getEvidence(), question.getContent().finding(),
                                question.getGuess()),
                        question.getContent().facts().stream(),
                        answers)
                .flatMap(texts -> texts)
                .toList();
        SafeText.requireNoLink("A question", shown.stream());
        SafeText.requireNoSecret("A question", shown.stream());
    }

    private static QuestionView view(Question question) {
        return new QuestionView(question.getId(), question.getKind(), question.getTopic(), question.getText(),
                question.getEvidence(), question.getContent().finding(), question.getContent().facts(),
                question.getContent().answers(), question.getGuess(),
                question.getMember() == null ? null : Households.nameOf(question.getMember()), question.getStatus(),
                question.getAnswer(), question.getAskedAt(), question.getDecidedBy(), question.getDecidedAt());
    }
}
