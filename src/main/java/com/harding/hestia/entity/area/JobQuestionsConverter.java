package com.harding.hestia.entity.area;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.harding.hestia.service.crypto.EncryptedTextConverter;
import com.harding.hestia.service.crypto.TokenCipher;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.List;

/** Stores a job's questions as sealed JSON text: a suggested answer can come from the member's inbox. */
@Converter
public class JobQuestionsConverter implements AttributeConverter<List<JobQuestion>, String> {

    private static final TypeReference<List<JobQuestion>> QUESTIONS = new TypeReference<>() {
    };
    private static final ObjectMapper JSON = new ObjectMapper();

    private final EncryptedTextConverter text;

    public JobQuestionsConverter(TokenCipher cipher) {
        this.text = new EncryptedTextConverter(cipher);
    }

    @Override
    public String convertToDatabaseColumn(List<JobQuestion> questions) {
        try {
            return text.convertToDatabaseColumn(JSON.writeValueAsString(questions));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write a job's questions as JSON", e);
        }
    }

    @Override
    public List<JobQuestion> convertToEntityAttribute(String stored) {
        try {
            return stored == null ? List.of() : JSON.readValue(text.convertToEntityAttribute(stored), QUESTIONS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read a job's questions from JSON", e);
        }
    }
}
