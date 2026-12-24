package com.harding.hestia.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Hestia's app registration at Microsoft, for personal accounts. */
@Component
@ConfigurationProperties("oauth.microsoft")
public class MicrosoftOauthProperties {

    private String clientId = "";
    private String clientSecret = "";
    /** The public URL of /mail/outlook/callback, exactly as the app registration has it. */
    private String redirectUrl = "";
    /** "consumers": personal accounts only. */
    private String loginUrl = "https://login.microsoftonline.com/consumers/oauth2/v2.0";
    private String graphUrl = "https://graph.microsoft.com/v1.0";

    public boolean isConfigured() {
        return !clientId.isBlank() && !clientSecret.isBlank() && !redirectUrl.isBlank();
    }

    public String getClientId() { return clientId; }
    public void setClientId(String clientId) { this.clientId = clientId; }
    public String getClientSecret() { return clientSecret; }
    public void setClientSecret(String clientSecret) { this.clientSecret = clientSecret; }
    public String getRedirectUrl() { return redirectUrl; }
    public void setRedirectUrl(String redirectUrl) { this.redirectUrl = redirectUrl; }
    public String getLoginUrl() { return loginUrl; }
    public void setLoginUrl(String loginUrl) { this.loginUrl = loginUrl; }
    public String getGraphUrl() { return graphUrl; }
    public void setGraphUrl(String graphUrl) { this.graphUrl = graphUrl; }
}
