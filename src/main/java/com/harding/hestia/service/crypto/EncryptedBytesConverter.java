package com.harding.hestia.service.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Stores private bytes, such as a picture in a chat, sealed by {@link TokenCipher}. */
@Converter
public class EncryptedBytesConverter implements AttributeConverter<byte[], byte[]> {

    private final TokenCipher cipher;

    public EncryptedBytesConverter(TokenCipher cipher) {
        this.cipher = cipher;
    }

    @Override
    public byte[] convertToDatabaseColumn(byte[] plain) {
        return plain == null ? null : cipher.seal(plain);
    }

    @Override
    public byte[] convertToEntityAttribute(byte[] sealed) {
        return sealed == null ? null : cipher.openBytes(sealed);
    }
}
