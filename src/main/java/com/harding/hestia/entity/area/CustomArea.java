package com.harding.hestia.entity.area;

import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** An area that the agent made, with a dashboard that the agent composes from blocks. */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(name = "uk_custom_area_household_key",
        columnNames = {"household_uuid", "area_key"}))
public class CustomArea {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    /** What chats store as their area. Lower-case kebab-case, unique in the household. */
    @Column(name = "area_key", nullable = false, length = 40)
    private String key;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AreaIcon icon;

    /** What the area is for. The agent gets it as the area's context in chats. */
    @Column(nullable = false, length = 2000)
    private String purpose;

    @Convert(converter = BlocksConverter.class)
    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Column(nullable = false)
    private List<Block> blocks = new ArrayList<>();

    @Embedded
    private LastChange lastChange;

    protected CustomArea() {
    }

    public CustomArea(FamilyGroup household, String key) {
        this.household = household;
        this.key = key;
    }

    public UUID getId() { return id; }
    public FamilyGroup getHousehold() { return household; }
    public String getKey() { return key; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public AreaIcon getIcon() { return icon; }
    public void setIcon(AreaIcon icon) { this.icon = icon; }
    public String getPurpose() { return purpose; }
    public void setPurpose(String purpose) { this.purpose = purpose; }
    public List<Block> getBlocks() { return blocks; }
    public void setBlocks(List<Block> blocks) { this.blocks = new ArrayList<>(blocks); }
    public LastChange getLastChange() { return lastChange; }
    public void setLastChange(LastChange lastChange) { this.lastChange = lastChange; }
}
