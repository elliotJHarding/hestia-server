package com.harding.meals.service.crypto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Encrypts again the Google tokens that pgcrypto sealed with the key that was in the source code.
 * Runs at each start on PostgreSQL and changes only rows that are still in the old format.
 * Remove this class, and the old key, when production runs it once.
 */
@Component
public class LegacyTokenReencryption implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LegacyTokenReencryption.class);

    /** The old key. It was public in the source code, so it protects nothing now. */
    private static final String LEGACY_KEY = "calendarTokenEncryptionKey";

    /** A pgcrypto value starts with an OpenPGP packet header (high bit set), never with our version byte. */
    private static final String IS_LEGACY = "get_byte(%s, 0) <> " + TokenCipher.VERSION;

    private final JdbcTemplate jdbc;
    private final TokenCipher cipher;

    public LegacyTokenReencryption(JdbcTemplate jdbc, TokenCipher cipher) {
        this.jdbc = jdbc;
        this.cipher = cipher;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (isPostgres()) {
            int count = reencrypt();
            if (count > 0) {
                log.info("Encrypted {} Google token rows again with the new key", count);
            }
        }
    }

    int reencrypt() {
        List<LegacyRow> rows = jdbc.query("""
                select id,
                       case when %1$s then pgp_sym_decrypt(access_token, ?) end as access_token,
                       case when %2$s then pgp_sym_decrypt(refresh_token, ?) end as refresh_token
                from google_oauth_token
                where %1$s or %2$s
                """.formatted(IS_LEGACY.formatted("access_token"), IS_LEGACY.formatted("refresh_token")),
                (rs, i) -> new LegacyRow(rs.getString("id"), rs.getString("access_token"), rs.getString("refresh_token")),
                LEGACY_KEY, LEGACY_KEY);

        rows.forEach(row -> jdbc.update(
                "update google_oauth_token set access_token = coalesce(?, access_token), refresh_token = coalesce(?, refresh_token) where id = ?",
                sealOrNull(row.accessToken()), sealOrNull(row.refreshToken()), row.id()));
        return rows.size();
    }

    private byte[] sealOrNull(String plainText) {
        return plainText == null ? null : cipher.seal(plainText);
    }

    private boolean isPostgres() {
        return "PostgreSQL".equals(jdbc.execute((ConnectionCallback<String>) c -> c.getMetaData().getDatabaseProductName()));
    }

    private record LegacyRow(String id, String accessToken, String refreshToken) {
    }
}
