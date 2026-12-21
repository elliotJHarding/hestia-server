package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.AreaDtos.HouseItemInput;
import com.harding.hestia.dto.area.AreaDtos.HouseItemView;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.HouseItemService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** The House area's items: safety checks, appliances and tradespeople. */
@RestController
@RequestMapping("/house-items")
public class HouseItemController {

    private final HouseItemService items;

    public HouseItemController(HouseItemService items) {
        this.items = items;
    }

    @GetMapping
    List<HouseItemView> list(@AuthenticationPrincipal AppUser member) {
        return items.list(MemberHousehold.of(member));
    }

    @PostMapping
    HouseItemView add(@AuthenticationPrincipal AppUser member, @RequestBody HouseItemInput item) {
        return items.save(MemberHousehold.of(member), null, item, Actor.member(member));
    }

    @PutMapping("/{id}")
    HouseItemView change(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody HouseItemInput item) {
        return items.save(MemberHousehold.of(member), id, item, Actor.member(member));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        items.delete(MemberHousehold.of(member), id);
    }
}
