package com.harding.hestia.service.household;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.PublicDetails;
import com.harding.hestia.repository.AppUserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** The people who run this server. Only they can open a new household. */
@Component
public class Operators {

    private final AppUserRepository members;
    private final List<String> emails;

    public Operators(AppUserRepository members, @Value("${hestia.operators:}") List<String> emails) {
        this.members = members;
        this.emails = emails.stream().map(String::strip).filter(email -> !email.isEmpty()).toList();
    }

    public boolean include(AppUser member) {
        return member.getPublicDetails().isEmailVerified()
                && emails.stream().anyMatch(email -> email.equalsIgnoreCase(member.getEmail()));
    }

    /** Who a member must trust with their data, by first name. Empty until the first operator has signed in. */
    public Optional<String> firstName() {
        return emails.stream()
                .map(members::findByEmail)
                .filter(Objects::nonNull)
                .filter(this::include)
                .map(AppUser::getPublicDetails)
                .map(Operators::firstNameOf)
                .findFirst();
    }

    private static String firstNameOf(PublicDetails details) {
        return details.getGivenName() != null ? details.getGivenName() : details.getName();
    }
}
