package com.harding.hestia.controller;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.push.PushNotifications;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** The app registers its phone here to get push notifications, each time the member signs in or opens the app. */
@RestController
@RequestMapping("/push/devices")
public class PushDeviceController {

    record RegisterDeviceRequest(String token) {
    }

    private final PushNotifications notifications;

    public PushDeviceController(PushNotifications notifications) {
        this.notifications = notifications;
    }

    @PutMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void register(@AuthenticationPrincipal AppUser member, @RequestBody RegisterDeviceRequest request) {
        if (request.token() == null || request.token().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A device needs a push token");
        }
        notifications.register(member, request.token());
    }
}
