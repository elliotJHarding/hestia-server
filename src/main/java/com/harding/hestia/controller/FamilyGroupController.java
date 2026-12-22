package com.harding.hestia.controller;

import com.harding.meals.dto.AppUserDto;
import com.harding.meals.dto.FamilyGroupDto;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.mapping.UserMapper;
import com.harding.hestia.repository.AppUserRepository;
import com.harding.hestia.repository.FamilyGroupRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static java.util.Objects.nonNull;

@RestController
public class FamilyGroupController {

    private final AppUserRepository appUserRepository;
    private final UserMapper userMapper;
    private final FamilyGroupRepository familyGroupRepository;

    public FamilyGroupController(AppUserRepository appUserRepository, UserMapper userMapper, FamilyGroupRepository familyGroupRepository) {
        this.appUserRepository = appUserRepository;
        this.userMapper = userMapper;
        this.familyGroupRepository = familyGroupRepository;
    }

    @GetMapping("/familyGroup")
    FamilyGroupDto getFamilyGroup(@AuthenticationPrincipal AppUser user) {

        AppUser appUser = appUserRepository.findByUsername(user.getUsername());

        // A member with no household sees nobody: a search for "no household" would find every such user.
        if (appUser.getFamilyGroup() == null) {
            return new FamilyGroupDto().users(List.of());
        }

        return new FamilyGroupDto()
                .uuid(appUser.getFamilyGroup().getUuid())
                .users(appUserRepository.findAllByFamilyGroup(appUser.getFamilyGroup()).stream()
                        .filter(u -> !u.getUsername().equals(appUser.getUsername()))
                        .map(u -> userMapper.toDto(u.getPublicDetails()))
                        .toList()
                );
    }

    @PostMapping("/familyGroup")
    UUID createFamilyGroup(@AuthenticationPrincipal AppUser user) {

        AppUser appUser = appUserRepository.findByUsername(user.getUsername());

        if (nonNull(appUser.getFamilyGroup())) {
            throw new IllegalStateException("User is already part of a family group");
        }

        FamilyGroup familyGroup = familyGroupRepository.save(new FamilyGroup());
        user.setFamilyGroup(familyGroup);

        appUserRepository.save(user);

        return familyGroup.getUuid();
    }

    /** The household's uuid is its invite code. A member of another household cannot join: their data would stay behind. */
    @PostMapping("/familyGroup/{uuid}")
    FamilyGroupDto joinFamilyGroup(@PathVariable UUID uuid, @AuthenticationPrincipal AppUser user) {
        AppUser appUser = appUserRepository.findByUsername(user.getUsername());
        FamilyGroup household = familyGroupRepository.findById(uuid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No household has this code"));

        FamilyGroup current = appUser.getFamilyGroup();
        if (nonNull(current) && !current.getUuid().equals(uuid)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You are already in another household");
        }

        appUser.setFamilyGroup(household);
        appUserRepository.save(appUser);
        return getFamilyGroup(appUser);
    }

}
