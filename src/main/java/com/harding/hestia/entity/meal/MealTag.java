package com.harding.hestia.entity.meal;

import com.harding.hestia.entity.user.AppUser;
import jakarta.persistence.*;

@Entity
@Table(indexes = {
        @Index(name = "idx_meal_tag_user", columnList = "user_id")
})
public class MealTag {
    @Id
    @GeneratedValue
    private Long id;

    private String name;

    @ManyToOne
    private AppUser user;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public AppUser getUser() {
        return user;
    }

    public void setUser(AppUser user) {
        this.user = user;
    }
}
