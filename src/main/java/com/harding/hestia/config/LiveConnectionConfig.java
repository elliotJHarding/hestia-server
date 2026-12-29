package com.harding.hestia.config;

import com.harding.hestia.service.live.LiveHandshake;
import com.harding.hestia.service.live.LiveRelay;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/** The live connection of a web job: the runner's end has its token, and the member's end has a one-time ticket. */
@Configuration
@EnableWebSocket
public class LiveConnectionConfig implements WebSocketConfigurer {

    public static final String MEMBER_PATH = "/live/*";
    public static final String RUNNER_PATH = "/runner/live/*";

    private final LiveRelay relay;
    private final LiveHandshake handshake;

    public LiveConnectionConfig(LiveRelay relay, LiveHandshake handshake) {
        this.relay = relay;
        this.handshake = handshake;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // Any origin: the phone app's page has none of its own. The ticket is the permission, not a cookie.
        registry.addHandler(relay, MEMBER_PATH, RUNNER_PATH).addInterceptors(handshake).setAllowedOriginPatterns("*");
    }
}
