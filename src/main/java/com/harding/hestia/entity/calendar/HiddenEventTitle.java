package com.harding.hestia.entity.calendar;

import com.harding.hestia.entity.user.AppUser;
import jakarta.persistence.*;

import java.util.UUID;

/** A member does not want events with this title in what is coming up, for example "Recycling". */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"member_id", "title"}))
public class HiddenEventTitle {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "member_id")
    private AppUser member;

    @Column(nullable = false, length = 1024)
    private String title;

    protected HiddenEventTitle() {
    }

    public HiddenEventTitle(AppUser member, String title) {
        this.member = member;
        this.title = title;
    }

    public String getTitle() { return title; }
}
