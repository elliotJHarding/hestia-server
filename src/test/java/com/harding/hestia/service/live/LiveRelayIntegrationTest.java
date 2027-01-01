package com.harding.hestia.service.live;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.harding.hestia.controller.area.AreaControllerTestBase;
import com.harding.hestia.dto.area.AreaDtos.TodoInput;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.service.agent.AgentTokenService;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.TodoService;
import com.harding.hestia.service.area.WebJobService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Real connections to the running server, so the data must be stored before they open. */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class LiveRelayIntegrationTest extends AreaControllerTestBase {

    @Autowired
    private AgentTokenService tokens;
    @Autowired
    private TodoService todos;
    @Autowired
    private WebJobService jobs;
    @Autowired
    private LiveTickets tickets;

    private String runner;
    private UUID job;

    @BeforeEach
    void aJobNeedsAlex() {
        UUID household = alex.getFamilyGroup().getUuid();
        runner = tokens.issue(alex, AgentTokenClass.RUNNER).secret();
        UUID todo = todos.add(household, new TodoInput("Book the boiler service", null, null, null, null, null, null, null, null, null),
                Actor.member(alex)).id();
        job = jobs.ask(alex, todo, "Book it").id();
        jobs.takeNext(household);
        jobs.needMember(household, job, JsonNodeFactory.instance.objectNode().put("id", "t1"));
    }

    @Test
    void aLargePictureAndATapPassBetweenTheRunnerAndTheMember() throws Exception {
        Side runnerSide = connectRunner(runner, job);
        Side member = connectMember(tickets.issue(job));

        byte[] picture = new byte[600_000];
        picture[599_999] = 7;
        runnerSide.socket.sendBinary(ByteBuffer.wrap(picture), true).join();
        assertThat(member.next()).isEqualTo(picture);

        member.socket.sendBinary(ByteBuffer.wrap(new byte[]{1, 2}), true).join();
        assertThat(runnerSide.next()).containsExactly(1, 2);
    }

    @Test
    void aMemberWhoComesBackGetsThePicturesAndTheRunnerEndsTheMembersConnection() throws Exception {
        Side runnerSide = connectRunner(runner, job);
        Side before = connectMember(tickets.issue(job));
        Side after = connectMember(tickets.issue(job));
        assertThat(before.closed.get(5, TimeUnit.SECONDS)).isTrue();

        runnerSide.socket.sendBinary(ByteBuffer.wrap(new byte[]{9}), true).join();
        assertThat(after.next()).containsExactly(9);

        runnerSide.socket.sendClose(WebSocket.NORMAL_CLOSURE, "").join();
        assertThat(after.closed.get(5, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void nobodyElseGetsIn() {
        String used = tickets.issue(job);
        assertThat(tickets.use(used)).contains(job);

        assertThatThrownBy(() -> connectMember(used)).hasMessageContaining("Handshake");
        assertThatThrownBy(() -> connectMember(tickets.issue(UUID.randomUUID()))).hasMessageContaining("Handshake");
        assertThatThrownBy(() -> connectRunner(tokens.issue(olly, AgentTokenClass.RUNNER).secret(), job)).hasMessageContaining("Handshake");
        assertThatThrownBy(() -> connectRunner(tokens.issue(alex, AgentTokenClass.MAIN).secret(), job)).hasMessageContaining("Handshake");
        jobs.goOn(alex.getFamilyGroup().getUuid(), job);
        assertThatThrownBy(() -> connectRunner(runner, job)).hasMessageContaining("Handshake");
    }

    private Side connectMember(String ticket) {
        return connect("/live/" + job + "?ticket=" + ticket, null);
    }

    private Side connectRunner(String token, UUID jobId) {
        return connect("/runner/live/" + jobId, token);
    }

    private Side connect(String path, String token) {
        Side side = new Side();
        WebSocket.Builder builder = HttpClient.newHttpClient().newWebSocketBuilder();
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        side.socket = builder.buildAsync(URI.create("ws://localhost:" + port + path), side).join();
        return side;
    }

    private static final class Side implements WebSocket.Listener {
        private final BlockingQueue<byte[]> messages = new LinkedBlockingQueue<>();
        private final CompletableFuture<Boolean> closed = new CompletableFuture<>();
        private final ByteArrayOutputStream parts = new ByteArrayOutputStream();
        private WebSocket socket;

        byte[] next() throws InterruptedException {
            return messages.poll(5, TimeUnit.SECONDS);
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
            byte[] part = new byte[data.remaining()];
            data.get(part);
            parts.writeBytes(part);
            if (last) {
                messages.add(parts.toByteArray());
                parts.reset();
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            closed.complete(true);
            return null;
        }
    }
}
