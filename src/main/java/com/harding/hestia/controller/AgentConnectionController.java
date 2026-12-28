package com.harding.hestia.controller;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.agent.AgentConnections;
import com.harding.hestia.service.agent.AgentConnections.AgentKeys;
import com.harding.hestia.service.agent.AgentConnections.AgentView;
import com.harding.hestia.service.agent.AgentConnections.Pairing;
import com.harding.hestia.service.agent.AgentSetupGuide;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** Connects a household to its own agent: the member's side (/household/agent), and the agent's side. */
@RestController
public class AgentConnectionController {

    public record PairingCode(String code) {
    }

    public record Address(String url) {
    }

    private final AgentConnections connections;
    private final AgentSetupGuide guide;

    public AgentConnectionController(AgentConnections connections, AgentSetupGuide guide) {
        this.connections = connections;
        this.guide = guide;
    }

    @GetMapping("/household/agent")
    AgentView status(@AuthenticationPrincipal AppUser member) {
        return connections.of(member);
    }

    @PostMapping("/household/agent/pairing")
    @ResponseStatus(HttpStatus.CREATED)
    Pairing startPairing(@AuthenticationPrincipal AppUser member) {
        return connections.startPairing(member);
    }

    /** For a member who set the agent up by hand, or whose agent could not send its address. */
    @PutMapping("/household/agent/address")
    AgentView addressFromMember(@AuthenticationPrincipal AppUser member, @RequestBody Address address) {
        return connections.answersAt(member, address.url());
    }

    @PostMapping("/household/agent/checks")
    AgentView checkAgain(@AuthenticationPrincipal AppUser member) {
        return connections.checkAgain(member);
    }

    @DeleteMapping("/household/agent")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disconnect(@AuthenticationPrincipal AppUser member) {
        connections.disconnect(member);
    }

    /** Public: the instructions hold no secret. */
    @GetMapping(value = "/agent-setup", produces = "text/markdown;charset=UTF-8")
    String setupGuide() {
        return guide.text();
    }

    /** Public: the pairing code is the permission. */
    @PostMapping("/agent-setup/keys")
    AgentKeys keys(@RequestBody PairingCode pairing) {
        return connections.keysFor(pairing.code());
    }

    /** With the agent's tools token. */
    @PutMapping("/agent/address")
    AgentView addressFromAgent(@AuthenticationPrincipal UUID householdId, @RequestBody Address address) {
        return connections.answersAt(householdId, address.url());
    }
}
