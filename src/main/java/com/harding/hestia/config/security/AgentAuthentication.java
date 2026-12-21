package com.harding.hestia.config.security;

import com.harding.hestia.entity.agent.AgentToken;
import com.harding.hestia.entity.agent.AgentTokenClass;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.UUID;

/** The household agent, signed in with an agent token. Its authority names the token class. */
public class AgentAuthentication extends AbstractAuthenticationToken {

    private final UUID householdId;
    private final UUID tokenId;

    public AgentAuthentication(AgentToken token) {
        super(List.of(new SimpleGrantedAuthority(authorityOf(token.getTokenClass()))));
        this.householdId = token.getHousehold().getUuid();
        this.tokenId = token.getId();
        setAuthenticated(true);
    }

    public static String authorityOf(AgentTokenClass tokenClass) {
        return "AGENT_" + tokenClass.name();
    }

    public UUID householdId() {
        return householdId;
    }

    public UUID tokenId() {
        return tokenId;
    }

    @Override
    public Object getCredentials() {
        return "";
    }

    @Override
    public Object getPrincipal() {
        return householdId;
    }
}
