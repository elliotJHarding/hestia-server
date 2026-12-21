package com.harding.hestia.config.security;

import com.harding.hestia.service.agent.AgentTokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Signs in the household agent from its bearer token. A request with no known token
 * stays anonymous, and the filter chain then refuses it.
 */
public class AgentTokenAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AgentTokenAuthenticationFilter.class);
    private static final String BEARER = "Bearer ";

    private final AgentTokenService agentTokenService;

    public AgentTokenAuthenticationFilter(AgentTokenService agentTokenService) {
        this.agentTokenService = agentTokenService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER)) {
            log.debug("MCP request with no bearer token");
        } else {
            agentTokenService.find(header.substring(BEARER.length()).trim())
                    .map(AgentAuthentication::new)
                    .ifPresentOrElse(SecurityContextHolder.getContext()::setAuthentication,
                            () -> log.debug("MCP request with an unknown agent token"));
        }
        chain.doFilter(request, response);
    }
}
