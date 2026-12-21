package com.harding.hestia.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Google Maps Platform, for the Street View photo that the agent draws the house from. */
@Component
@ConfigurationProperties(prefix = "hestia.maps")
public class MapsProperties {

    /** A key that allows only the Street View Static API. With none, the house has no Street View photo. */
    private String apiKey;

    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    public String getApiKey() { return apiKey; }
    public void setApiKey(String apiKey) { this.apiKey = apiKey; }
}
