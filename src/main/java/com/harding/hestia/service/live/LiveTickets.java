package com.harding.hestia.service.live;

import com.harding.hestia.service.crypto.Secrets;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** One-time tickets for the members' live connections. In memory: right while the server runs as one replica. */
@Component
public class LiveTickets {

    private static final Duration GOOD_FOR = Duration.ofSeconds(30);

    private record Ticket(UUID jobId, Instant endsAt) {
    }

    private final Map<String, Ticket> tickets = new ConcurrentHashMap<>();

    public String issue(UUID jobId) {
        Instant now = Instant.now();
        tickets.values().removeIf(ticket -> ticket.endsAt().isBefore(now));
        String secret = Secrets.random();
        tickets.put(Secrets.hash(secret), new Ticket(jobId, now.plus(GOOD_FOR)));
        return secret;
    }

    /** The job that the ticket opens. The ticket then stops working. */
    public Optional<UUID> use(String secret) {
        return Optional.ofNullable(tickets.remove(Secrets.hash(secret)))
                .filter(ticket -> ticket.endsAt().isAfter(Instant.now()))
                .map(Ticket::jobId);
    }
}
