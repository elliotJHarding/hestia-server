package com.harding.hestia.config;

import com.harding.hestia.entity.user.AppUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.JdkSerializationRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
import org.springframework.session.data.redis.RedisSessionRepository;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A session that an older version of the server stored, with a class that has another name now. In a real Redis. */
@Testcontainers
class SessionConfigTest {

    private static final String SIGNED_IN = "SPRING_SECURITY_CONTEXT";

    @Container
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    private LettuceConnectionFactory connections;

    @BeforeEach
    void connect() {
        connections = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getFirstMappedPort());
        connections.afterPropertiesSet();
        connections.start();
    }

    @AfterEach
    void disconnect() {
        connections.destroy();
    }

    @Test
    void aSessionOfTheOldVersionIsASignedOutSession() {
        String id = signIn(sessions(new OldVersionSerializer()));

        assertThatThrownBy(() -> sessions(new JdkSerializationRedisSerializer()).findById(id)).hasRootCauseInstanceOf(ClassNotFoundException.class);
        Session session = sessions(new SessionConfig().springSessionDefaultRedisSerializer()).findById(id);
        assertThat(session).isNotNull();
        assertThat((Object) session.getAttribute(SIGNED_IN)).isNull();
    }

    @Test
    void aSessionOfThisVersionStaysSignedIn() {
        SessionRepository<? extends Session> sessions = sessions(new SessionConfig().springSessionDefaultRedisSerializer());

        assertThat((Object) sessions.findById(signIn(sessions)).getAttribute(SIGNED_IN)).isInstanceOf(SecurityContextImpl.class);
    }

    private SessionRepository<? extends Session> sessions(RedisSerializer<Object> serializer) {
        RedisTemplate<String, Object> redis = new RedisTemplate<>();
        redis.setConnectionFactory(connections);
        redis.setKeySerializer(RedisSerializer.string());
        redis.setHashKeySerializer(RedisSerializer.string());
        redis.setHashValueSerializer(serializer);
        redis.setDefaultSerializer(serializer);
        redis.afterPropertiesSet();
        return new RedisSessionRepository(redis);
    }

    private static <S extends Session> String signIn(SessionRepository<S> sessions) {
        AppUser member = new AppUser();
        member.setEmail("alex@test.local");
        S session = sessions.createSession();
        session.setAttribute(SIGNED_IN, new SecurityContextImpl(new UsernamePasswordAuthenticationToken(member, null, List.of())));
        sessions.save(session);
        return session.getId();
    }

    /** Writes Hestia's classes under a package name that this version does not have. */
    private static class OldVersionSerializer extends JdkSerializationRedisSerializer {
        @Override
        public byte[] serialize(Object value) {
            String bytes = new String(super.serialize(value), StandardCharsets.ISO_8859_1);
            return bytes.replace("com.harding.hestia", "com.harding.before").getBytes(StandardCharsets.ISO_8859_1);
        }
    }
}
