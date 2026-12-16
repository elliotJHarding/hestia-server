package com.harding.meals.config.security;

import com.harding.meals.entity.agent.AgentToken;
import com.harding.meals.entity.agent.AgentTokenClass;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.UUID;

/** The household agent, signed in with an agent token. Its authority names the token class. */
public class AgentAuthentication extends AbstractAuthenticationToken {

    private final UUID householdId;

    public AgentAuthentication(AgentToken token) {
        super(List.of(new SimpleGrantedAuthority(authorityOf(token.getTokenClass()))));
        this.householdId = token.getHousehold().getUuid();
        setAuthenticated(true);
    }

    public static String authorityOf(AgentTokenClass tokenClass) {
        return "AGENT_" + tokenClass.name();
    }

    public UUID householdId() {
        return householdId;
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
