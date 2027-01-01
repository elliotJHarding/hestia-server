package com.harding.hestia.entity.review;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.harding.hestia.service.crypto.EncryptedTextConverter;
import com.harding.hestia.service.crypto.TokenCipher;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.List;

/** Stores the lines of a brief as JSON text, sealed like the other private words. */
@Converter
public class BriefLinesConverter implements AttributeConverter<List<BriefLine>, String> {

    private static final ObjectMapper JSON = new ObjectMapper().registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private final EncryptedTextConverter sealed;

    public BriefLinesConverter(TokenCipher cipher) {
        this.sealed = new EncryptedTextConverter(cipher);
    }

    @Override
    public String convertToDatabaseColumn(List<BriefLine> lines) {
        try {
            return sealed.convertToDatabaseColumn(JSON.writeValueAsString(lines));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write a brief as JSON", e);
        }
    }

    @Override
    public List<BriefLine> convertToEntityAttribute(String stored) {
        try {
            return stored == null ? List.of() : JSON.readValue(sealed.convertToEntityAttribute(stored), new TypeReference<>() { });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read a brief from JSON", e);
        }
    }
}
