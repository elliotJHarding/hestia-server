package com.harding.hestia.service.logo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;

/**
 * Gets an organisation's logo from Google's site icon service. Hestia calls only Google, never the website itself:
 * the agent chooses the website, so a direct call could reach a private address.
 */
@Component
public class LogoClient {

    private static final Logger log = LoggerFactory.getLogger(LogoClient.class);

    private static final String ICON_URL = "https://www.google.com/s2/favicons?sz=128&domain=";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    // Google redirects to its own image host.
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /** The site's icon as an image file. Empty when Google has none, or does not answer. */
    public Optional<byte[]> logoOf(WebsiteDomain domain) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(ICON_URL + domain.value())).timeout(TIMEOUT).GET().build();
        try {
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            return response.statusCode() == 200 ? Optional.of(response.body()) : Optional.empty();
        } catch (IOException e) {
            log.warn("Could not get the logo of {}", domain.value(), e);
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }
}
