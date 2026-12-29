package com.harding.hestia.service.live;

import com.harding.hestia.config.security.AgentAuthentication;
import com.harding.hestia.service.area.WebJobService;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

/** Lets in the runner of the job's own household, and the member with a ticket for the job. */
@Component
public class LiveHandshake implements HandshakeInterceptor {

    private final LiveTickets tickets;
    private final WebJobService jobs;

    public LiveHandshake(LiveTickets tickets, WebJobService jobs) {
        this.tickets = tickets;
        this.jobs = jobs;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                                   Map<String, Object> attributes) {
        LiveRelay.Side side = request.getPrincipal() instanceof AgentAuthentication ? LiveRelay.Side.RUNNER : LiveRelay.Side.MEMBER;
        try {
            UUID jobId = UUID.fromString(request.getURI().getPath().replaceFirst(".*/", ""));
            if (side == LiveRelay.Side.RUNNER ? isRunnersJob(request, jobId) : hasTicket(request, jobId)) {
                attributes.put(LiveRelay.JOB, jobId);
                attributes.put(LiveRelay.SIDE, side);
                return true;
            }
        } catch (IllegalArgumentException | NoSuchElementException e) {
            // Not a job of this household. The answer does not say why.
        }
        response.setStatusCode(HttpStatus.FORBIDDEN);
        return false;
    }

    private boolean isRunnersJob(ServerHttpRequest request, UUID jobId) {
        return jobs.needsMember(((AgentAuthentication) request.getPrincipal()).householdId(), jobId);
    }

    private boolean hasTicket(ServerHttpRequest request, UUID jobId) {
        String ticket = UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams().getFirst("ticket");
        return ticket != null && tickets.use(ticket).filter(jobId::equals).isPresent();
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler, Exception e) {
    }
}
