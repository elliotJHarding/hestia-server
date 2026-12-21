package com.harding.hestia.service.maps;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.harding.hestia.properties.MapsProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;

/**
 * The Street View Static API: the photo of an address, as the agent's reference for the house drawing.
 * The key goes in each URL, so neither the key nor a URL is ever logged or put in a message. Why the JDK client:
 * Spring's clients log request URLs at DEBUG, which this server turns on.
 */
@Component
public class StreetViewClient {

    private static final String BASE_URL = "https://maps.googleapis.com/maps/api/streetview";
    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    /** A panorama of the place, and the month Google took it, like "2025-07". */
    public record Panorama(String panoId, String date) {
    }

    private final MapsProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    public StreetViewClient(MapsProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    /** The panorama nearest the location. Empty when Google has none. The metadata request is free. */
    public Optional<Panorama> panoramaAt(String location) {
        JsonNode metadata = readJson(get(url("/metadata", location)));
        String status = metadata.path("status").asText();
        return switch (status) {
            case "OK" -> Optional.of(new Panorama(metadata.path("pano_id").asText(null),
                    metadata.path("date").asText(null)));
            case "ZERO_RESULTS", "NOT_FOUND" -> Optional.empty();
            default -> throw new StreetViewUnavailableException("Google Street View answered " + status + ".");
        };
    }

    /** The 640 × 640 photo of the location, as a JPEG. */
    public byte[] photoAt(String location) {
        return get(url("", location)
                .queryParam("size", "640x640")
                .queryParam("fov", 70)
                .queryParam("pitch", 8)
                .queryParam("source", "outdoor")
                .queryParam("return_error_code", true));
    }

    private UriComponentsBuilder url(String path, String location) {
        if (!properties.isConfigured()) {
            throw new StreetViewUnavailableException(
                    "Street View is not set up on this server: hestia.maps.api-key (GOOGLE_MAPS_API_KEY) is not set.");
        }
        return UriComponentsBuilder.fromUriString(BASE_URL + path)
                .queryParam("location", location)
                .queryParam("key", properties.getApiKey());
    }

    private byte[] get(UriComponentsBuilder url) {
        URI uri = url.encode().build().toUri();
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(TIMEOUT).GET().build();
        try {
            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                throw new StreetViewUnavailableException("Google Street View answered HTTP " + response.statusCode() + ".");
            }
            return response.body();
        } catch (IOException e) {
            // Only the exception's class: its message or cause could hold the URL, and so the key.
            throw new StreetViewUnavailableException("Could not reach Google Street View: " + e.getClass().getSimpleName() + ".");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new StreetViewUnavailableException("The Street View request was interrupted.");
        }
    }

    private JsonNode readJson(byte[] body) {
        try {
            return objectMapper.readTree(body);
        } catch (IOException e) {
            throw new StreetViewUnavailableException("Google Street View sent metadata that is not JSON.");
        }
    }
}
