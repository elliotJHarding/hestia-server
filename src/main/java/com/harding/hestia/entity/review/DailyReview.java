package com.harding.hestia.entity.review;

import com.harding.hestia.entity.agent.UnattendedRun;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.service.crypto.EncryptedTextConverter;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** The agent's look at one household's coming days, once each morning, and the brief that it wrote. */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"household_uuid", "review_day"}))
public class DailyReview extends UnattendedRun {

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @Column(name = "review_day", nullable = false)
    private LocalDate day;

    /** What the agent got, as JSON. The next review compares with it, to see what is new. */
    @Convert(converter = EncryptedTextConverter.class)
    @Column(nullable = false, columnDefinition = "text")
    private String agenda;

    @Convert(converter = BriefLinesConverter.class)
    @Column(nullable = false, columnDefinition = "text")
    private List<BriefLine> brief = List.of();

    /** The members who closed the brief on Home. */
    @ElementCollection(fetch = FetchType.EAGER)
    private Set<Long> closedBy = new HashSet<>();

    protected DailyReview() {
    }

    public DailyReview(FamilyGroup household, LocalDate day, String agenda, Instant now) {
        super(now);
        this.household = household;
        this.day = day;
        this.agenda = agenda;
    }

    /** A morning with nothing to look at. It stays stored, so that Hestia looks once a day. */
    public static DailyReview skipped(FamilyGroup household, LocalDate day, String agenda, Instant now) {
        DailyReview review = new DailyReview(household, day, agenda, now);
        review.skip(now);
        return review;
    }

    @Override
    public String a2aContextId() {
        return "hestia-review-" + getId();
    }

    @Override
    public UUID householdId() {
        return household.getUuid();
    }

    public void write(List<BriefLine> lines) {
        brief = List.copyOf(lines);
    }

    public List<BriefLine> briefFor(AppUser member) {
        return brief.stream().filter(line -> line.isFor(member)).toList();
    }

    public void close(AppUser member) {
        closedBy.add(member.getId());
    }

    public boolean isClosedBy(AppUser member) {
        return closedBy.contains(member.getId());
    }

    public FamilyGroup getHousehold() { return household; }
    public LocalDate getDay() { return day; }
    public String getAgenda() { return agenda; }
    public List<BriefLine> getBrief() { return brief; }
}
