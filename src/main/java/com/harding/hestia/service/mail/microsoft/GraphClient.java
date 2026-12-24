package com.harding.hestia.service.mail.microsoft;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.properties.MicrosoftOauthProperties;
import com.harding.hestia.service.mail.MailAccessLostException;
import com.harding.hestia.service.mail.MailLimitReachedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/** Reads from Microsoft Graph as a member. It renews the token, and waits when Graph asks for that. */
@Component
class GraphClient {

    private static final Logger log = LoggerFactory.getLogger(GraphClient.class);
    /** Ids that stay the same when a message moves to another folder, and bodies as text. */
    private static final String PREFER = "IdType=\"ImmutableId\", outlook.body-content-type=\"text\"";
    private static final int MAX_TRIES = 3;
    private static final Duration MAX_WAIT = Duration.ofSeconds(20);

    private final MicrosoftOauthProperties properties;
    private final MicrosoftAuthService auth;

    GraphClient(MicrosoftOauthProperties properties, MicrosoftAuthService auth) {
        this.properties = properties;
        this.auth = auth;
    }

    JsonNode get(AppUser member, String path, Map<String, String> query) throws IOException {
        return MicrosoftHttp.json(getAs(member, path, query));
    }

    byte[] getBytes(AppUser member, String path) throws IOException {
        return getAs(member, path, Map.of()).body();
    }

    /** With a grant that is not stored yet: to see whose inbox it opens before it is stored. */
    JsonNode get(MicrosoftAuthService.Grant grant, String path, Map<String, String> query) throws IOException {
        return MicrosoftHttp.json(successful(send(grant.accessToken(), path, query)));
    }

    private HttpResponse<byte[]> getAs(AppUser member, String path, Map<String, String> query) throws IOException {
        HttpResponse<byte[]> response = send(auth.accessToken(member), path, query);
        if (response.statusCode() == 401) {
            response = send(auth.refreshedAccessToken(member), path, query);
        }
        if (response.statusCode() == 401 || response.statusCode() == 403) {
            throw new MailAccessLostException("Microsoft Graph answered " + response.statusCode(), refusalOf(response));
        }
        return successful(response);
    }

    private HttpResponse<byte[]> send(String accessToken, String path, Map<String, String> query) throws IOException {
        String queryString = query.isEmpty() ? "" : "?" + MicrosoftHttp.encoded(query);
        HttpRequest request = HttpRequest.newBuilder(URI.create(properties.getGraphUrl() + path + queryString))
                .timeout(MicrosoftHttp.TIMEOUT)
                .header("Authorization", "Bearer " + accessToken)
                .header("Prefer", PREFER)
                .build();
        for (int tries = 1; ; tries++) {
            HttpResponse<byte[]> response = MicrosoftHttp.send(request);
            if (response.statusCode() != 429 && response.statusCode() != 503) {
                return response;
            }
            Duration wait = Duration.ofSeconds(response.headers().firstValueAsLong("Retry-After").orElse(1L << tries));
            if (tries == MAX_TRIES || wait.compareTo(MAX_WAIT) > 0) {
                throw new MailLimitReachedException("Outlook asks Hestia to wait %d seconds before it uses this inbox again."
                        .formatted(wait.toSeconds()));
            }
            log.warn("Microsoft Graph answered {}. Try {} again in {}", response.statusCode(), tries, wait);
            pause(wait);
        }
    }

    private static HttpResponse<byte[]> successful(HttpResponse<byte[]> response) throws GraphException {
        if (response.statusCode() / 100 != 2) {
            throw refusalOf(response);
        }
        return response;
    }

    private static GraphException refusalOf(HttpResponse<byte[]> response) {
        try {
            JsonNode error = MicrosoftHttp.json(response).path("error");
            return new GraphException(response.statusCode(), error.path("code").asText(), error.path("message").asText());
        } catch (IOException e) {
            return new GraphException(response.statusCode(), "", "no JSON body");
        }
    }

    private static void pause(Duration duration) throws InterruptedIOException {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("The mail request stopped while it waited for Outlook");
        }
    }
}
