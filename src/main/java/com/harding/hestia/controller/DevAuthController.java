package com.harding.hestia.controller;

import com.harding.meals.dto.LoginResponse;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.PublicDetails;
import com.harding.hestia.mapping.UserMapper;
import com.harding.hestia.repository.AppUserRepository;
import com.harding.hestia.service.auth.JwtTokenService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static java.util.Objects.isNull;

/**
 * Session login without Google, for local development and UI test automation
 * (Playwright) only. Active solely under the 'localdev' Spring profile —
 * never enabled in deployed environments.
 *
 * Establishes the session exactly as AuthController.login does (security
 * context saved to the HTTP session). A mobile client (X-Client-Type: mobile)
 * also gets the JWT pair, as from AuthController.login, so the Expo app can
 * sign in against a local server, where Google sign-in cannot work.
 */
@RestController
@RequestMapping("/auth")
@Profile("localdev")
public class DevAuthController {

    private static final Logger log = LoggerFactory.getLogger(DevAuthController.class);

    private final SecurityContextHolderStrategy securityContextHolderStrategy =
            SecurityContextHolder.getContextHolderStrategy();
    private final SecurityContextRepository securityContextRepository =
            new HttpSessionSecurityContextRepository();

    private final AppUserRepository appUserRepository;
    private final UserMapper userMapper;
    private final JwtTokenService jwtTokenService;

    public DevAuthController(AppUserRepository appUserRepository, UserMapper userMapper, JwtTokenService jwtTokenService) {
        this.appUserRepository = appUserRepository;
        this.userMapper = userMapper;
        this.jwtTokenService = jwtTokenService;
    }

    @PostMapping("/dev-login")
    public ResponseEntity<?> devLogin(@RequestParam String email,
                               HttpServletRequest request,
                               HttpServletResponse response) {
        log.warn("DEV LOGIN for {} — localdev profile only", email);

        AppUser user = appUserRepository.findByEmail(email);
        if (isNull(user)) {
            user = new AppUser();
            user.setEmail(email);
            user.setUsername("dev_" + email.replace("@", "_").replace(".", "_"));
            PublicDetails publicDetails = new PublicDetails();
            publicDetails.setName("Dev " + email.substring(0, email.indexOf('@')));
            publicDetails.setEmailVerified(true);
            user.setPublicDetails(publicDetails);
            user = appUserRepository.save(user);
        }

        Authentication authentication =
                UsernamePasswordAuthenticationToken.authenticated(user, null, List.of());

        SecurityContext context = securityContextHolderStrategy.createEmptyContext();
        context.setAuthentication(authentication);
        securityContextHolderStrategy.setContext(context);
        securityContextRepository.saveContext(context, request, response);

        if ("mobile".equalsIgnoreCase(request.getHeader("X-Client-Type"))) {
            JwtTokenService.TokenPair tokenPair = jwtTokenService.generateTokenPair(user, request);
            return ResponseEntity.ok(new LoginResponse()
                    .user(userMapper.toDto(user.getPublicDetails()))
                    .accessToken(tokenPair.accessToken())
                    .refreshToken(tokenPair.refreshToken())
                    .expiresIn(tokenPair.expiresIn())
                    .tokenType("Bearer"));
        }

        return ResponseEntity.ok(userMapper.toDto(user.getPublicDetails()));
    }
}
