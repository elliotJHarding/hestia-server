package com.harding.hestia.service.agent;

/**
 * How the server reaches one household's agent.
 *
 * @param a2aUrl the agent's A2A JSON-RPC endpoint, for example https://host/a2a/v1
 * @param token  the bearer token that the agent expects from this server as an A2A peer
 */
public record AgentConnection(String a2aUrl, String token) {

    /** Without the token, so that no log shows it. */
    @Override
    public String toString() {
        return "AgentConnection[a2aUrl=%s]".formatted(a2aUrl);
    }
}
