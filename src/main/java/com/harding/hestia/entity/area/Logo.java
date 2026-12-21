package com.harding.hestia.entity.area;

import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/**
 * The logo of an organisation that the household deals with, like "Octopus Energy". One logo serves every row that
 * names the organisation: its bill, its policy, a car's finance.
 */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(name = "uk_logo_household_name", columnNames = {"household_uuid", "name"}))
public class Logo {

    public static final int MAX_BYTES = 500_000;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @Column(nullable = false)
    private String name;
    /** Where the logo came from, like "octopus.energy". */
    @Column(nullable = false)
    private String domain;
    @Column(nullable = false, length = MAX_BYTES)
    private byte[] png;
    @Column(nullable = false)
    private Instant savedAt;

    protected Logo() {
    }

    public Logo(FamilyGroup household, String name) {
        this.household = household;
        this.name = name;
    }

    public void replace(String domain, byte[] png, Instant savedAt) {
        this.domain = domain;
        this.png = png;
        this.savedAt = savedAt;
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getDomain() { return domain; }
    public byte[] getPng() { return png; }
    public Instant getSavedAt() { return savedAt; }
}
