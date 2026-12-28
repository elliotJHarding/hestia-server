package com.harding.hestia.config.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;

import java.security.GeneralSecurityException;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Each JwtKeyConfig here stands for one start of the server. */
class JwtKeyConfigTest {

    @Test
    void aTokenFromBeforeARestartIsStillValid() throws Exception {
        String token = signedBy(serverStartedWith((byte) 1));

        assertThat(serverStartedWith((byte) 1).jwtDecoder().decode(token).getSubject()).isEqualTo("cook@test.com");
    }

    @Test
    void aTokenFromAServerWithAnotherKeyIsRefused() throws Exception {
        String token = signedBy(serverStartedWith((byte) 1));

        assertThatThrownBy(() -> serverStartedWith((byte) 2).jwtDecoder().decode(token))
                .isInstanceOf(JwtException.class);
    }

    private static JwtKeyConfig serverStartedWith(byte keyByte) throws GeneralSecurityException {
        byte[] encryptionKey = new byte[32];
        encryptionKey[0] = keyByte;
        return new JwtKeyConfig(Base64.getEncoder().encodeToString(encryptionKey));
    }

    private static String signedBy(JwtKeyConfig server) {
        JwsHeader header = JwsHeader.with(JwtKeyConfig.ALGORITHM).build();
        JwtClaimsSet claims = JwtClaimsSet.builder().subject("cook@test.com").build();
        return server.jwtEncoder().encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
