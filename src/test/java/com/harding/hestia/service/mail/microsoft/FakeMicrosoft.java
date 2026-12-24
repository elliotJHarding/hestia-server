package com.harding.hestia.service.mail.microsoft;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Microsoft's sign-in and Graph as a local HTTP server. It gives the answers that a test sets for each path. */
public class FakeMicrosoft implements AutoCloseable {

    public record Request(String path, String query, String authorization, String body) {
    }

    private record Answer(int status, String body, Map<String, String> headers) {
    }

    private final HttpServer server;
    private final Map<String, Deque<Answer>> answers = new LinkedHashMap<>();
    private final List<Request> requests = new CopyOnWriteArrayList<>();

    public FakeMicrosoft() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/", this::handle);
        server.start();
    }

    public String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    /** With more than one answer for a path, each request takes the next, and the last one stays. */
    public FakeMicrosoft answers(String path, String body) {
        return answers(path, 200, body, Map.of());
    }

    public FakeMicrosoft answers(String path, int status, String body, Map<String, String> headers) {
        answers.computeIfAbsent(path, key -> new ArrayDeque<>()).add(new Answer(status, body, headers));
        return this;
    }

    public FakeMicrosoft givesTokens(String accessToken, String refreshToken) {
        return answers("/token", """
                {"access_token": "%s", "refresh_token": "%s", "expires_in": 3600, "scope": "User.Read Mail.Read"}"""
                .formatted(accessToken, refreshToken));
    }

    public List<Request> requestsTo(String path) {
        return requests.stream().filter(request -> request.path().equals(path)).toList();
    }

    public void reset() {
        answers.clear();
        requests.clear();
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String query = exchange.getRequestURI().getRawQuery();
        requests.add(new Request(path, query == null ? "" : URLDecoder.decode(query, StandardCharsets.UTF_8),
                exchange.getRequestHeaders().getFirst("Authorization"),
                URLDecoder.decode(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8), StandardCharsets.UTF_8)));
        Deque<Answer> left = answers.getOrDefault(path, new ArrayDeque<>());
        Answer answer = left.isEmpty() ? new Answer(404, "{\"error\": {\"code\": \"NoAnswerInTest\"}}", Map.of())
                : left.size() == 1 ? left.peek() : left.poll();
        answer.headers().forEach(exchange.getResponseHeaders()::add);
        byte[] body = answer.body().getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(answer.status(), body.length == 0 ? -1 : body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
