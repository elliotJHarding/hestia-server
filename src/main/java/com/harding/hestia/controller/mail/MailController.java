package com.harding.hestia.controller.mail;

import com.harding.hestia.controller.ClientTypes;
import com.harding.hestia.entity.mail.MailAccess;
import com.harding.hestia.entity.mail.MailAccessKind;
import com.harding.hestia.entity.mail.MailConnection;
import com.harding.hestia.entity.mail.MailProviderKind;
import com.harding.hestia.entity.mail.MailTriage;
import com.harding.hestia.entity.mail.MailWatch;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.mail.MailConnectionService;
import com.harding.hestia.service.mail.MailTriageService;
import com.harding.hestia.service.mail.MailWatchService;
import com.harding.hestia.service.mail.microsoft.MicrosoftAuthService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * A member connects their own inbox, so that the household agent can search and read it, and sees
 * each search and read. The DTOs stay here until the mail API settles, then move to meals_model.
 */
@RestController
@RequestMapping("/mail")
public class MailController {

    /** outlookOffered: this server can connect Outlook inboxes too. */
    public record MailConnectionDto(boolean connected, MailProviderKind provider, String address,
                                    OffsetDateTime connectedAt, boolean outlookOffered) {
        static MailConnectionDto of(MailConnection connection, boolean outlookOffered) {
            return new MailConnectionDto(true, connection.getProvider(), connection.getAddress(),
                    connection.getConnectedAt(), outlookOffered);
        }

        static MailConnectionDto none(boolean outlookOffered) {
            return new MailConnectionDto(false, null, null, null, outlookOffered);
        }
    }

    /** A Google auth code that includes the gmail.readonly scope, and how the client got it. */
    public record ConnectMailRequest(String authCode, ClientTypes.GoogleCodeFlow codeFlow) {
    }

    public record MailAccessDto(OffsetDateTime at, MailAccessKind kind, String detail, int resultCount) {
        static MailAccessDto of(MailAccess access) {
            return new MailAccessDto(access.getAccessedAt(), access.getKind(), access.getDetail(), access.getResultCount());
        }
    }

    /** accessLost: the provider ended the grant, and the member must connect the inbox again. */
    public record MailWatchDto(boolean on, boolean accessLost, Instant checkedAt) {
        static MailWatchDto of(MailWatch watch) {
            return new MailWatchDto(watch.isEnabled(), watch.isEnabled() && watch.isAccessLost(), watch.getCheckedAt());
        }

        static final MailWatchDto OFF = new MailWatchDto(false, false, null);
    }

    public record SetMailWatchRequest(boolean on) {
    }

    /** One batch of new mail that Hestia went through. summary is the agent's, and null until it finishes. */
    public record MailTriageDto(Instant at, int mailCount, MailTriage.Status status, String summary) {
        static MailTriageDto of(MailTriage triage) {
            return new MailTriageDto(triage.getStartedAt(), triage.getMailCount(), triage.getStatus(), triage.getSummary());
        }
    }

    private final MailConnectionService mailConnectionService;
    private final MailWatchService mailWatchService;
    private final MailTriageService mailTriageService;
    private final MicrosoftAuthService microsoftAuth;

    public MailController(MailConnectionService mailConnectionService, MailWatchService mailWatchService,
                          MailTriageService mailTriageService, MicrosoftAuthService microsoftAuth) {
        this.mailConnectionService = mailConnectionService;
        this.mailWatchService = mailWatchService;
        this.mailTriageService = mailTriageService;
        this.microsoftAuth = microsoftAuth;
    }

    @GetMapping("/connection")
    public MailConnectionDto connection(@AuthenticationPrincipal AppUser member) {
        boolean outlookOffered = microsoftAuth.isConfigured();
        return mailConnectionService.connectionOf(member)
                .map(connection -> MailConnectionDto.of(connection, outlookOffered))
                .orElse(MailConnectionDto.none(outlookOffered));
    }

    @PostMapping("/connection")
    public MailConnectionDto connect(@RequestBody ConnectMailRequest body, @AuthenticationPrincipal AppUser member,
                                     HttpServletRequest request) throws IOException {
        if (body.authCode() == null || body.authCode().isBlank()) {
            throw new IllegalArgumentException("authCode is required.");
        }
        MailConnection connection = mailConnectionService.connect(member, body.authCode(),
                ClientTypes.googleRedirectUri(request, body.codeFlow()));
        return MailConnectionDto.of(connection, microsoftAuth.isConfigured());
    }

    /**
     * For Gmail, this ends the whole Google grant: the calendar link ends too, and the member links Google again for it.
     * For Outlook, it deletes the Microsoft tokens only.
     */
    @DeleteMapping("/connection")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disconnect(@AuthenticationPrincipal AppUser member) throws IOException {
        mailConnectionService.disconnect(member);
    }

    @GetMapping("/watch")
    public MailWatchDto watch(@AuthenticationPrincipal AppUser member) {
        return mailWatchService.watchOf(member).map(MailWatchDto::of).orElse(MailWatchDto.OFF);
    }

    /** Hestia watches only the inbox of a member who turned this on. */
    @PutMapping("/watch")
    public MailWatchDto setWatch(@RequestBody SetMailWatchRequest body, @AuthenticationPrincipal AppUser member) throws IOException {
        return body.on()
                ? MailWatchDto.of(mailWatchService.turnOn(member))
                : mailWatchService.turnOff(member).map(MailWatchDto::of).orElse(MailWatchDto.OFF);
    }

    @GetMapping("/triages")
    public List<MailTriageDto> triages(@AuthenticationPrincipal AppUser member) {
        return mailTriageService.triagesOf(member).stream().map(MailTriageDto::of).toList();
    }

    @GetMapping("/access")
    public List<MailAccessDto> accessLog(@AuthenticationPrincipal AppUser member) {
        return mailConnectionService.accessLogOf(member).stream().map(MailAccessDto::of).toList();
    }
}
