package com.harding.hestia.service.logo;

import com.google.common.net.InternetDomainName;

import java.net.URI;
import java.util.Locale;

/**
 * The registered domain of a website: "https://www.octopus.energy/login" is "octopus.energy".
 *
 * <p>Why only the registered domain leaves Hestia: the agent names the website after it read untrusted email. An
 * email could make it name "household-secret.attacker.com", and the lookup would carry the secret out. Without the
 * subdomain and the path, there is nowhere to put one.
 */
public record WebsiteDomain(String value) {

    public static WebsiteDomain of(String website) {
        String text = website.strip().toLowerCase(Locale.ROOT);
        try {
            String host = URI.create(text.contains("://") ? text : "https://" + text).getHost();
            // Not topPrivateDomain: that keeps the subdomain of a shared host, like "secret.github.io".
            return new WebsiteDomain(InternetDomainName.from(host).topDomainUnderRegistrySuffix().toString());
        } catch (IllegalArgumentException | IllegalStateException | NullPointerException e) {
            throw new IllegalArgumentException("website must be the organisation's own website, like octopus.energy.");
        }
    }
}
