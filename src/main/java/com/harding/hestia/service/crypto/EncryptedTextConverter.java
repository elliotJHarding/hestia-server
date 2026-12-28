package com.harding.hestia.service.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.Base64;

/**
 * Stores private words in a text column, sealed by {@link TokenCipher}: chats, mail headers and mail summaries.
 * A value with no mark is from before the encryption, and {@link StoredTextSealer} seals it at the next start.
 */
@Converter
public class EncryptedTextConverter implements AttributeConverter<String, String> {

    static final String MARK = "enc:v1:";

    private final TokenCipher cipher;

    public EncryptedTextConverter(TokenCipher cipher) {
        this.cipher = cipher;
    }

    @Override
    public String convertToDatabaseColumn(String plainText) {
        return plainText == null ? null : MARK + Base64.getEncoder().encodeToString(cipher.seal(plainText));
    }

    @Override
    public String convertToEntityAttribute(String stored) {
        if (stored == null || !stored.startsWith(MARK)) {
            return stored;
        }
        return cipher.open(Base64.getDecoder().decode(stored.substring(MARK.length())));
    }
}
