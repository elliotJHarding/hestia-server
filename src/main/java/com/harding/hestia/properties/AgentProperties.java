package com.harding.hestia.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;


/**
 * How the server talks to the households' agents over A2A JSON-RPC. The connections themselves are not here: each
 * household connects its own agent (HouseholdAgent).
 */
@Component
@ConfigurationProperties(prefix = "hestia.agent")
public class AgentProperties {

    /** Only for a local server, whose agent answers on this computer. In production, a member could reach the cluster. */
    private boolean allowPrivateAddresses = false;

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

    public boolean isAllowPrivateAddresses() { return allowPrivateAddresses; }
    public void setAllowPrivateAddresses(boolean allowPrivateAddresses) { this.allowPrivateAddresses = allowPrivateAddresses; }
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
