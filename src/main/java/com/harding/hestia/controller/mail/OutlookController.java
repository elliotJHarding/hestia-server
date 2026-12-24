package com.harding.hestia.controller.mail;

import com.harding.hestia.controller.mail.MailController.MailConnectionDto;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.mail.microsoft.OutlookConnectionService;
import com.harding.hestia.service.mail.microsoft.OutlookConnectionService.ReturnTo;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** A member connects their own Outlook inbox through Microsoft's consent page. The rest of /mail is the same as for Gmail. */
@RestController
@RequestMapping("/mail/outlook")
public class OutlookController {

    public record StartConsentRequest(ReturnTo returnTo) {
    }

    public record ConsentPageDto(URI url) {
    }

    public record ConnectOutlookRequest(String code, String state) {
    }

    private final OutlookConnectionService outlookConnections;

    public OutlookController(OutlookConnectionService outlookConnections) {
        this.outlookConnections = outlookConnections;
    }

    @PostMapping("/consent")
    public ConsentPageDto startConsent(@RequestBody StartConsentRequest body, @AuthenticationPrincipal AppUser member) {
        if (body.returnTo() == null) {
            throw new IllegalArgumentException("returnTo is required.");
        }
        return new ConsentPageDto(outlookConnections.startConsent(member, body.returnTo()));
    }

    /** Public: Microsoft sends the member's browser here. It stores nothing, and passes the answer on to the app. */
    @GetMapping("/callback")
    public ResponseEntity<Void> callback(@RequestParam(required = false) String code,
                                         @RequestParam(required = false) String state,
                                         @RequestParam(required = false) String error) {
        UriComponentsBuilder location = UriComponentsBuilder.fromUriString(outlookConnections.returnFor(state).url());
        addTo(location, "code", code);
        addTo(location, "state", state);
        addTo(location, "error", error);
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, location.build(true).toUriString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("Referrer-Policy", "no-referrer")
                .build();
    }

    private static void addTo(UriComponentsBuilder location, String name, String value) {
        if (value != null) {
            location.queryParam(name, UriUtils.encode(value, StandardCharsets.UTF_8));
        }
    }

    @PostMapping("/connection")
    public MailConnectionDto connect(@RequestBody ConnectOutlookRequest body, @AuthenticationPrincipal AppUser member) throws IOException {
        if (body.code() == null || body.code().isBlank() || body.state() == null) {
            throw new IllegalArgumentException("code and state are required.");
        }
        return MailConnectionDto.of(outlookConnections.connect(member, body.code(), body.state()), true);
    }
}
