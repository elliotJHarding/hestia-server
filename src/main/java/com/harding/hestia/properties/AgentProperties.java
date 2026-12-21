package com.harding.hestia.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Connection to the household's agent (OpenClaw) over its A2A JSON-RPC endpoint.
 *
 * One agent for the whole server until households register their own gateway.
 */
@Component
@ConfigurationProperties(prefix = "hestia.agent")
public class AgentProperties {

    /** The agent's A2A JSON-RPC endpoint, for example https://host/a2a/v1. */
    private String a2aUrl;

    /** The bearer token that the agent expects from this server as an A2A peer. */
    private String token;

    /**
     * Client address to send as X-Forwarded-For. Only for a local tunnel: OpenClaw refuses
     * requests that reach it through its trusted Docker proxy without one.
     */
    private String forwardedFor;

    /** How long one SendMessage may block before the server polls the task instead. */
    private int replyTimeoutSeconds = 130;

    private int pollIntervalSeconds = 5;

    /** After this, a reply that has not arrived is shown as failed. */
    private int maxReplyWaitSeconds = 600;

    /** Discovery reads many emails, so its one reply may take longer than a chat reply. */
    private int maxDiscoveryWaitSeconds = 1_800;

    public boolean isConfigured() {
        return a2aUrl != null && !a2aUrl.isBlank() && token != null && !token.isBlank();
    }

    public String getA2aUrl() { return a2aUrl; }
    public void setA2aUrl(String a2aUrl) { this.a2aUrl = a2aUrl; }
    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }
    public String getForwardedFor() { return forwardedFor; }
    public void setForwardedFor(String forwardedFor) { this.forwardedFor = forwardedFor; }
    public int getReplyTimeoutSeconds() { return replyTimeoutSeconds; }
    public void setReplyTimeoutSeconds(int replyTimeoutSeconds) { this.replyTimeoutSeconds = replyTimeoutSeconds; }
    public int getPollIntervalSeconds() { return pollIntervalSeconds; }
    public void setPollIntervalSeconds(int pollIntervalSeconds) { this.pollIntervalSeconds = pollIntervalSeconds; }
    public int getMaxReplyWaitSeconds() { return maxReplyWaitSeconds; }
    public void setMaxReplyWaitSeconds(int maxReplyWaitSeconds) { this.maxReplyWaitSeconds = maxReplyWaitSeconds; }
    public int getMaxDiscoveryWaitSeconds() { return maxDiscoveryWaitSeconds; }
    public void setMaxDiscoveryWaitSeconds(int maxDiscoveryWaitSeconds) { this.maxDiscoveryWaitSeconds = maxDiscoveryWaitSeconds; }
}
