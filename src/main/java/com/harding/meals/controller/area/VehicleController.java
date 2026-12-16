package com.harding.meals.controller.area;

import com.harding.meals.dto.area.AreaDtos.VehicleInput;
import com.harding.meals.dto.area.AreaDtos.VehicleView;
import com.harding.meals.entity.user.AppUser;
import com.harding.meals.service.area.Actor;
import com.harding.meals.service.area.VehicleService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** The Cars area: the household's vehicles. */
@RestController
@RequestMapping("/vehicles")
public class VehicleController {

    private final VehicleService vehicles;

    public VehicleController(VehicleService vehicles) {
        this.vehicles = vehicles;
    }

    @GetMapping
    List<VehicleView> list(@AuthenticationPrincipal AppUser member) {
        return vehicles.list(MemberHousehold.of(member));
    }

    @PostMapping
    VehicleView add(@AuthenticationPrincipal AppUser member, @RequestBody VehicleInput vehicle) {
        return vehicles.save(MemberHousehold.of(member), null, vehicle, Actor.member(member));
    }

    @PutMapping("/{id}")
    VehicleView change(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody VehicleInput vehicle) {
        return vehicles.save(MemberHousehold.of(member), id, vehicle, Actor.member(member));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        vehicles.delete(MemberHousehold.of(member), id);
    }
}
