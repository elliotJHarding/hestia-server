package com.harding.hestia.service.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Stores a string column sealed by {@link TokenCipher}. Hibernate gets this converter from Spring. */
@Converter
public class EncryptedStringConverter implements AttributeConverter<String, byte[]> {

    private final TokenCipher cipher;

    public EncryptedStringConverter(TokenCipher cipher) {
        this.cipher = cipher;
    }

    @Override
    public byte[] convertToDatabaseColumn(String plainText) {
        return plainText == null ? null : cipher.seal(plainText);
    }

    @Override
    public String convertToEntityAttribute(byte[] sealed) {
        return sealed == null ? null : cipher.open(sealed);
    }
}
