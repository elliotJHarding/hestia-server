package com.harding.hestia.controller.mail;

import com.harding.hestia.controller.ClientTypes;
import com.harding.hestia.entity.mail.MailAccess;
import com.harding.hestia.entity.mail.MailAccessKind;
import com.harding.hestia.entity.mail.MailConnection;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.mail.MailConnectionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * A member connects their own inbox, so that the household agent can search and read it, and sees
 * each search and read. The DTOs stay here until the mail API settles, then move to meals_model.
 */
@RestController
@RequestMapping("/mail")
public class MailController {

    public record MailConnectionDto(boolean connected, String address, OffsetDateTime connectedAt) {
        static MailConnectionDto of(MailConnection connection) {
            return new MailConnectionDto(true, connection.getAddress(), connection.getConnectedAt());
        }

        static final MailConnectionDto NONE = new MailConnectionDto(false, null, null);
    }

    /** A Google auth code that includes the gmail.readonly scope, and how the client got it. */
    public record ConnectMailRequest(String authCode, ClientTypes.GoogleCodeFlow codeFlow) {
    }

    public record MailAccessDto(OffsetDateTime at, MailAccessKind kind, String detail, int resultCount) {
        static MailAccessDto of(MailAccess access) {
            return new MailAccessDto(access.getAccessedAt(), access.getKind(), access.getDetail(), access.getResultCount());
        }
    }

    private final MailConnectionService mailConnectionService;

    public MailController(MailConnectionService mailConnectionService) {
        this.mailConnectionService = mailConnectionService;
    }

    @GetMapping("/connection")
    public MailConnectionDto connection(@AuthenticationPrincipal AppUser member) {
        return mailConnectionService.connectionOf(member).map(MailConnectionDto::of).orElse(MailConnectionDto.NONE);
    }

    @PostMapping("/connection")
    public MailConnectionDto connect(@RequestBody ConnectMailRequest body, @AuthenticationPrincipal AppUser member,
                                     HttpServletRequest request) throws IOException {
        if (body.authCode() == null || body.authCode().isBlank()) {
            throw new IllegalArgumentException("authCode is required.");
        }
        return MailConnectionDto.of(mailConnectionService.connect(member, body.authCode(), ClientTypes.googleRedirectUri(request, body.codeFlow())));
    }

    /** Ends the whole Google grant: the calendar link ends too, and the member links Google again for it. */
    @DeleteMapping("/connection")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disconnect(@AuthenticationPrincipal AppUser member) throws IOException {
        mailConnectionService.disconnect(member);
    }

    @GetMapping("/access")
    public List<MailAccessDto> accessLog(@AuthenticationPrincipal AppUser member) {
        return mailConnectionService.accessLogOf(member).stream().map(MailAccessDto::of).toList();
    }
}
