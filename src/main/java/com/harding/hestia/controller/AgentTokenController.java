package com.harding.hestia.controller;

import com.harding.hestia.entity.agent.AgentToken;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.agent.AgentTokenService;
import com.harding.hestia.service.agent.AgentTokenService.IssuedToken;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * A member creates and revokes the tokens that the household's agent uses on the MCP endpoint.
 * The DTOs stay here until the agent API settles, then move to meals_model.
 */
@RestController
@RequestMapping("/household/agent-tokens")
public class AgentTokenController {

    public record AgentTokenDto(UUID id, AgentTokenClass tokenClass, String createdBy, OffsetDateTime createdAt) {
        static AgentTokenDto of(AgentToken token) {
            return new AgentTokenDto(token.getId(), token.getTokenClass(),
                    token.getCreatedBy().getPublicDetails().getName(), token.getCreatedAt());
        }
    }

    /** The only response that holds the token text. */
    public record IssuedAgentTokenDto(AgentTokenDto token, String secret) {
        static IssuedAgentTokenDto of(IssuedToken issued) {
            return new IssuedAgentTokenDto(AgentTokenDto.of(issued.token()), issued.secret());
        }
    }

    public record IssueAgentTokenRequest(AgentTokenClass tokenClass) {
    }

    private final AgentTokenService agentTokenService;

    public AgentTokenController(AgentTokenService agentTokenService) {
        this.agentTokenService = agentTokenService;
    }

    @GetMapping
    public List<AgentTokenDto> list(@AuthenticationPrincipal AppUser member) {
        return agentTokenService.tokensOf(member).stream().map(AgentTokenDto::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IssuedAgentTokenDto issue(@RequestBody IssueAgentTokenRequest request, @AuthenticationPrincipal AppUser member) {
        return IssuedAgentTokenDto.of(agentTokenService.issue(member, request.tokenClass()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID id, @AuthenticationPrincipal AppUser member) {
        agentTokenService.revoke(member, id);
    }
}
