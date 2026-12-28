package com.harding.hestia.config.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;

/**
 * Signs and checks the members' sign-in tokens.
 *
 * The key is derived from the deployment's token encryption key, so it is the same after each restart and members stay
 * signed in. The label keeps it separate from the encryption key itself. A new encryption key signs everyone out.
 */
@Configuration
public class JwtKeyConfig {

    public static final MacAlgorithm ALGORITHM = MacAlgorithm.HS256;
    private static final String HMAC = "HmacSHA256";
    private static final String KEY_LABEL = "hestia sign-in tokens v1";

    private final SecretKey signingKey;

    public JwtKeyConfig(@Value("${hestia.token-encryption-key}") String base64Key) throws GeneralSecurityException {
        this.signingKey = deriveSigningKey(Base64.getDecoder().decode(base64Key));
    }

    @Bean
    public JwtEncoder jwtEncoder() {
        return new NimbusJwtEncoder(new ImmutableSecret<>(signingKey));
    }

    @Bean
    public JwtDecoder jwtDecoder() {
        return NimbusJwtDecoder.withSecretKey(signingKey).macAlgorithm(ALGORITHM).build();
    }

    private static SecretKey deriveSigningKey(byte[] encryptionKey) throws GeneralSecurityException {
        Mac mac = Mac.getInstance(HMAC);
        mac.init(new SecretKeySpec(encryptionKey, HMAC));
        return new SecretKeySpec(mac.doFinal(KEY_LABEL.getBytes(StandardCharsets.UTF_8)), HMAC);
    }
}
