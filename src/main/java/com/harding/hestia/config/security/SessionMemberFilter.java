package com.harding.hestia.config.security;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.AppUserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * A session keeps the member as they were at the sign-in, for example with no household yet. This loads them again for
 * each request, as {@link JwtAuthenticationConverter} does for the phone app.
 */
class SessionMemberFilter extends OncePerRequestFilter {

    private final AppUserRepository members;

    SessionMemberFilter(AppUserRepository members) {
        this.members = members;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication session = SecurityContextHolder.getContext().getAuthentication();
        if (session != null && session.getPrincipal() instanceof AppUser atSignIn) {
            // A new context: the old one can be the session's own object.
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            members.findById(atSignIn.getId())
                    .map(member -> UsernamePasswordAuthenticationToken.authenticated(member, null, member.getAuthorities()))
                    .ifPresent(context::setAuthentication);
            SecurityContextHolder.setContext(context);
        }
        chain.doFilter(request, response);
    }
}
