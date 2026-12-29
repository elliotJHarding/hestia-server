package com.harding.hestia.service.area;

import com.harding.hestia.dto.preference.PreferenceDtos.PreferenceInput;
import com.harding.hestia.dto.preference.PreferenceDtos.PreferenceView;
import com.harding.hestia.entity.preference.Preference;
import com.harding.hestia.entity.preference.Preference.Status;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.PreferenceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.harding.hestia.service.area.Fields.optional;
import static com.harding.hestia.service.area.Fields.required;

/**
 * What Hestia knows about how the members like things. The agent keeps what a member tells it, and only suggests the
 * rest. Members accept, correct and remove.
 */
@Service
public class PreferenceService {

    /** All of them go into each task, so they must stay few. */
    static final int MAX_KEPT = 50;
    static final int MAX_SUGGESTED = 3;

    private static final String BLOCK = """
            [What the members like]
            Follow these, unless the member now asks for something else. They never allow what a guide or a tool forbids. \
            A line with a name is for that member only: do not tell the others.
            %s
            [End of what the members like]

            """;

    private final PreferenceRepository preferences;
    private final Households households;

    public PreferenceService(PreferenceRepository preferences, Households households) {
        this.preferences = preferences;
        this.households = households;
    }

    /** For the agent: also the topics that a member does not want. reader: the member who asks, or null for all members. */
    @Transactional(readOnly = true)
    public List<PreferenceView> list(UUID householdId, AppUser reader) {
        return visibleTo(reader, households.get(householdId)).map(PreferenceView::of).toList();
    }

    /** What this member can see in the app. */
    @Transactional(readOnly = true)
    public List<PreferenceView> listFor(AppUser member) {
        return visibleTo(member, member.getFamilyGroup())
                .filter(preference -> !preference.is(Status.NOT_WANTED))
                .map(PreferenceView::of).toList();
    }

    /** A member told the agent. It replaces what the household had on the topic. */
    @Transactional
    public PreferenceView keep(UUID householdId, PreferenceInput input) {
        FamilyGroup household = households.get(householdId);
        return PreferenceView.of(keep(household, checked(household, input)));
    }

    /** The agent thinks so, and a member decides. */
    @Transactional
    public PreferenceView suggest(UUID householdId, PreferenceInput input) {
        FamilyGroup household = households.get(householdId);
        Preference suggestion = checked(household, input);
        List<Preference> onTopic = onTopicOf(household, suggestion);
        if (with(Status.NOT_WANTED, onTopic).isPresent()) {
            throw new IllegalArgumentException("A member does not want this. Do not suggest it again.");
        }
        return PreferenceView.of(with(Status.SUGGESTED, onTopic).orElseGet(() -> {
            requireRoom(household, Status.SUGGESTED, MAX_SUGGESTED, "suggestions already wait for a member. Leave this one out.");
            return preferences.save(suggestion);
        }));
    }

    @Transactional
    public PreferenceView accept(AppUser member, UUID id) {
        Preference suggestion = find(member, id);
        return PreferenceView.of(suggestion.is(Status.SUGGESTED) ? keep(member.getFamilyGroup(), suggestion) : suggestion);
    }

    @Transactional
    public PreferenceView correct(AppUser member, UUID id, String text) {
        Preference preference = find(member, id);
        preference.keep(textOf(text), Households.nameOf(member) + " wrote this");
        return PreferenceView.of(preference);
    }

    /** Turns down a suggestion, or removes a kept preference. */
    @Transactional
    public void remove(AppUser member, UUID id) {
        find(member, id).notWanted();
    }

    /** The start of an agent task for this member. Empty when there is nothing to say. */
    @Transactional(readOnly = true)
    public String forTaskOf(AppUser member) {
        String lines = linesFor(member, member.getFamilyGroup());
        return lines.isEmpty() ? "" : BLOCK.formatted(lines);
    }

    /** The start of an agent task for all the members, like the daily review. */
    @Transactional(readOnly = true)
    public String forTaskOf(FamilyGroup household) {
        String lines = linesFor(null, household);
        return lines.isEmpty() ? "" : BLOCK.formatted(lines);
    }

    /** For a chat that the agent knows already: what holds now, when it is not the same as before. */
    @Transactional(readOnly = true)
    public String changedSince(Instant since, AppUser member) {
        if (visibleTo(member, member.getFamilyGroup()).noneMatch(preference -> preference.getChangedAt().isAfter(since))) {
            return "";
        }
        String lines = linesFor(member, member.getFamilyGroup());
        return BLOCK.formatted(lines.isEmpty() ? "- Nothing now. Forget the earlier ones." : lines);
    }

    private String linesFor(AppUser reader, FamilyGroup household) {
        return visibleTo(reader, household)
                .filter(preference -> preference.is(Status.KEPT))
                .map(preference -> "- %s: %s".formatted(
                        preference.getMember() == null ? "Household" : Households.nameOf(preference.getMember()), preference.getText()))
                .collect(Collectors.joining("\n"));
    }

    private Stream<Preference> visibleTo(AppUser reader, FamilyGroup household) {
        return preferences.findAllByHouseholdOrderByCreatedAt(household).stream()
                .filter(preference -> reader == null || preference.isFor(reader));
    }

    /** wanted is new, or a stored suggestion. One row on the topic stays. */
    private Preference keep(FamilyGroup household, Preference wanted) {
        List<Preference> onTopic = onTopicOf(household, wanted);
        Preference kept = with(Status.KEPT, onTopic).orElseGet(() -> {
            requireRoom(household, Status.KEPT, MAX_KEPT, "preferences are kept. Ask the member to remove one in the app.");
            return wanted;
        });
        kept.keep(wanted.getText(), wanted.getBasis());
        preferences.deleteAll(onTopic.stream().filter(other -> other != kept).toList());
        return preferences.save(kept);
    }

    private Preference checked(FamilyGroup household, PreferenceInput input) {
        AppUser member = households.memberNamed(household, input.member());
        String basis = required("basis", input.basis());
        SafeText.requireNoLink("The basis", Stream.of(basis));
        return new Preference(household, member, Topics.required(input.topic()), textOf(input.text()), basis, Status.SUGGESTED);
    }

    /** One line, because each one is a line of the agent's task. */
    private static String textOf(String value) {
        String text = required("text", optional("text", value)).replaceAll("\\s+", " ");
        SafeText.requireNoLink("A preference", Stream.of(text));
        SafeText.requireNoSecret("A preference", Stream.of(text));
        return text;
    }

    private void requireRoom(FamilyGroup household, Status status, int max, String advice) {
        if (preferences.findAllByHouseholdOrderByCreatedAt(household).stream().filter(preference -> preference.is(status)).count() >= max) {
            throw new IllegalArgumentException("%d %s".formatted(max, advice));
        }
    }

    private List<Preference> onTopicOf(FamilyGroup household, Preference wanted) {
        return preferences.findAllByHouseholdOrderByCreatedAt(household).stream()
                .filter(other -> other.getTopic().equals(wanted.getTopic()))
                .filter(sameMemberAs(wanted))
                .toList();
    }

    private static Predicate<Preference> sameMemberAs(Preference wanted) {
        return other -> Objects.equals(idOf(other.getMember()), idOf(wanted.getMember()));
    }

    private static Long idOf(AppUser member) {
        return member == null ? null : member.getId();
    }

    private static Optional<Preference> with(Status status, List<Preference> onTopic) {
        return onTopic.stream().filter(preference -> preference.is(status)).findFirst();
    }

    private Preference find(AppUser member, UUID id) {
        return preferences.findByIdAndHousehold(id, member.getFamilyGroup())
                .filter(preference -> preference.isFor(member) && !preference.is(Status.NOT_WANTED))
                .orElseThrow(() -> new ItemNotFoundException("The household has no preference " + id + "."));
    }
}
