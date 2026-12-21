package com.harding.hestia.service.crypto;

import com.google.api.client.auth.oauth2.StoredCredential;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.token.GoogleOauthToken;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class GoogleOauthTokenEncryptionIntegrationTest extends BaseControllerTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    @Test
    void tokensAreStoredSealedAndReadBackAsText() {
        AppUser user = createTestUser(uniqueEmail("alex"), "Alex");
        StoredCredential credential = new StoredCredential()
                .setAccessToken("access-plain")
                .setRefreshToken("refresh-plain")
                .setExpirationTimeMilliseconds(System.currentTimeMillis());
        accessTokenRepository.saveAndFlush(new GoogleOauthToken(user, credential));
        entityManager.clear();

        byte[] stored = jdbc.queryForObject("select refresh_token from google_oauth_token where id = ?", byte[].class, user.getEmail());
        assertThat(TokenCipher.isSealed(stored)).isTrue();
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("refresh-plain");

        assertThat(accessTokenRepository.findById(user.getEmail()).orElseThrow().getRefreshToken()).isEqualTo("refresh-plain");
    }
}
