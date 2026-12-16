package com.harding.meals.service.crypto;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.containers.wait.strategy.WaitAllStrategy;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/** Needs real PostgreSQL with pgcrypto: the old values were sealed by pgp_sym_encrypt. */
@Testcontainers
class LegacyTokenReencryptionTest {

    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine")
            // Colima forwards the port to the Mac a moment after PostgreSQL logs that it is ready.
            .waitingFor(new WaitAllStrategy()
                    .withStrategy(Wait.forLogMessage(".*database system is ready to accept connections.*\\s", 2))
                    .withStrategy(Wait.forListeningPort()));

    private final TokenCipher cipher = new TokenCipher(Base64.getEncoder().encodeToString(new byte[32]));
    private JdbcTemplate jdbc;
    private LegacyTokenReencryption reencryption;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));
        jdbc.execute("create extension if not exists pgcrypto");
        jdbc.execute("drop table if exists google_oauth_token");
        jdbc.execute("create table google_oauth_token (id varchar primary key, access_token bytea, refresh_token bytea)");
        reencryption = new LegacyTokenReencryption(jdbc, cipher);
    }

    @Test
    void oldRowsOpenWithTheNewKeyAfterwards() {
        insertLegacy("alex@example.com", "access-a", "refresh-a");
        insertLegacy("sam@example.com", "access-s", null);

        assertThat(reencryption.reencrypt()).isEqualTo(2);

        assertThat(open("access_token", "alex@example.com")).isEqualTo("access-a");
        assertThat(open("refresh_token", "alex@example.com")).isEqualTo("refresh-a");
        assertThat(open("access_token", "sam@example.com")).isEqualTo("access-s");
        assertThat(jdbc.queryForObject("select refresh_token from google_oauth_token where id = 'sam@example.com'", byte[].class)).isNull();
    }

    @Test
    void rowsInTheNewFormatAreLeftAsTheyAre() {
        byte[] sealed = cipher.seal("access-new");
        jdbc.update("insert into google_oauth_token values ('new@example.com', ?, null)", (Object) sealed);
        insertLegacy("old@example.com", "access-old", "refresh-old");

        assertThat(reencryption.reencrypt()).isEqualTo(1);
        assertThat(reencryption.reencrypt()).isZero();

        assertThat(jdbc.queryForObject("select access_token from google_oauth_token where id = 'new@example.com'", byte[].class)).isEqualTo(sealed);
    }

    private void insertLegacy(String id, String accessToken, String refreshToken) {
        jdbc.update("""
                insert into google_oauth_token values (?,
                    pgp_sym_encrypt(?, 'calendarTokenEncryptionKey'),
                    pgp_sym_encrypt(?, 'calendarTokenEncryptionKey'))
                """, id, accessToken, refreshToken);
    }

    private String open(String column, String id) {
        return cipher.open(jdbc.queryForObject("select " + column + " from google_oauth_token where id = ?", byte[].class, id));
    }
}
