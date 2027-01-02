package com.harding.hestia.entity.area;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.service.crypto.EncryptedTextConverter;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/**
 * Something that a form asks and no area has a field for, like the locks on the front door. Hestia keeps it, so that
 * nobody has to give it twice. It can come from a website, so it is only a likely answer until a member confirms it.
 */
@Entity
@Table(indexes = @Index(name = "ix_household_fact_household", columnList = "household_uuid"))
public class HouseholdFact {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    /** The one member who sees it, because it comes from their private chat. Null when the household sees it. */
    @ManyToOne
    private AppUser member;

    /** What it is about, like "Home" or "Home insurance". */
    @Column(nullable = false, length = 60)
    private String about;

    /** What a form calls it, like "Front door lock". */
    @Column(nullable = false, length = 80)
    private String name;

    @Convert(converter = EncryptedTextConverter.class)
    @Column(name = "fact_value", columnDefinition = "text", nullable = false)
    private String value;

    /** Where it comes from, like "insurer.example, 2 January 2027". */
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text", nullable = false)
    private String source;

    @Column(nullable = false)
    private boolean confirmed;

    @Column(nullable = false)
    private Instant changedAt;

    protected HouseholdFact() {
    }

    public HouseholdFact(FamilyGroup household, AppUser member, String about, String name) {
        this.household = household;
        this.member = member;
        this.about = about;
        this.name = name;
    }

    /** What a member confirmed stays, until a member says something else. */
    public void learn(String value, String source, boolean confirmed, Instant now) {
        if (this.confirmed && !confirmed) {
            return;
        }
        this.value = value;
        this.source = source;
        this.confirmed = confirmed;
        this.changedAt = now;
    }

    public boolean isFor(AppUser reader) {
        return member == null || member.getId().equals(reader.getId());
    }

    public UUID getId() { return id; }
    public AppUser getMember() { return member; }
    public String getAbout() { return about; }
    public String getName() { return name; }
    public String getValue() { return value; }
    public String getSource() { return source; }
    public boolean isConfirmed() { return confirmed; }
    public Instant getChangedAt() { return changedAt; }
}
