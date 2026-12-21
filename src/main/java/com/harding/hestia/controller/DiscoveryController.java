package com.harding.hestia.controller;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.discovery.DiscoveryService;
import com.harding.hestia.service.discovery.DiscoveryService.DiscoveryStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * A member asks Hestia to fill the areas from their inbox. The server works through the areas one at a time:
 * poll the status to see each area's chat and progress.
 */
@RestController
public class DiscoveryController {

    private final DiscoveryService discoveryService;

    public DiscoveryController(DiscoveryService discoveryService) {
        this.discoveryService = discoveryService;
    }

    @GetMapping("/discovery")
    DiscoveryStatus status(@AuthenticationPrincipal AppUser member) {
        return discoveryService.statusOf(member);
    }

    @PostMapping("/discovery")
    DiscoveryStatus start(@AuthenticationPrincipal AppUser member) {
        return discoveryService.start(member);
    }
}
