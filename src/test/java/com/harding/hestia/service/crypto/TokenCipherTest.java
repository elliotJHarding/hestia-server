package com.harding.hestia.service.crypto;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TokenCipherTest {

    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private final TokenCipher cipher = new TokenCipher(KEY);

    @Test
    void aSealedTokenOpensToTheSameText() {
        assertThat(cipher.open(cipher.seal("ya29.refresh-token"))).isEqualTo("ya29.refresh-token");
    }

    @Test
    void theSameTextSealsDifferentlyEachTime() {
        assertThat(cipher.seal("token")).isNotEqualTo(cipher.seal("token"));
    }

    @Test
    void aChangedSealedValueDoesNotOpen() {
        byte[] sealed = cipher.seal("token");
        sealed[sealed.length - 1] ^= 1;

        assertThatThrownBy(() -> cipher.open(sealed)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anotherKeyCannotOpenTheValue() {
        byte[] otherKey = new byte[32];
        otherKey[0] = 1;
        TokenCipher other = new TokenCipher(Base64.getEncoder().encodeToString(otherKey));

        assertThatThrownBy(() -> other.open(cipher.seal("token"))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aKeyThatIsNot32BytesStopsTheStart() {
        assertThatThrownBy(() -> new TokenCipher(Base64.getEncoder().encodeToString(new byte[16])))
                .isInstanceOf(IllegalStateException.class);
    }
}
