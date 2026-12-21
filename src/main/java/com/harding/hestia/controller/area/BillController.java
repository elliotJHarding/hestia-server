package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.AreaDtos.BillInput;
import com.harding.hestia.dto.area.AreaDtos.BillView;
import com.harding.hestia.dto.area.AreaDtos.MeterReadingInput;
import com.harding.hestia.dto.area.AreaDtos.MeterReadingView;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.BillService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** The Bills area: the household's bills and their meter readings. */
@RestController
@RequestMapping("/bills")
public class BillController {

    private final BillService bills;

    public BillController(BillService bills) {
        this.bills = bills;
    }

    @GetMapping
    List<BillView> list(@AuthenticationPrincipal AppUser member) {
        return bills.list(MemberHousehold.of(member));
    }

    @PostMapping
    BillView add(@AuthenticationPrincipal AppUser member, @RequestBody BillInput bill) {
        return bills.save(MemberHousehold.of(member), null, bill, Actor.member(member));
    }

    @PutMapping("/{id}")
    BillView change(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody BillInput bill) {
        return bills.save(MemberHousehold.of(member), id, bill, Actor.member(member));
    }

    /** Its readings and todos go too. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        bills.delete(MemberHousehold.of(member), id);
    }

    @GetMapping("/{id}/readings")
    List<MeterReadingView> readings(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        return bills.readings(MemberHousehold.of(member), id);
    }

    @PostMapping("/{id}/readings")
    MeterReadingView addReading(@AuthenticationPrincipal AppUser member, @PathVariable UUID id,
                                @RequestBody MeterReadingInput reading) {
        return bills.addReading(MemberHousehold.of(member), id, reading, Actor.member(member));
    }

    @DeleteMapping("/{id}/readings/{readingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteReading(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @PathVariable UUID readingId) {
        bills.deleteReading(MemberHousehold.of(member), id, readingId);
    }
}
