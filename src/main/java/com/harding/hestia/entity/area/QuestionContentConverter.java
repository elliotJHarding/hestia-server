package com.harding.hestia.entity.area;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Stores a question's facts and quick answers as JSON text, so one column works on both Postgres and H2. */
@Converter
public class QuestionContentConverter implements AttributeConverter<QuestionContent, String> {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String convertToDatabaseColumn(QuestionContent content) {
        try {
            return JSON.writeValueAsString(content);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write question content as JSON", e);
        }
    }

    @Override
    public QuestionContent convertToEntityAttribute(String json) {
        try {
            return json == null ? null : JSON.readValue(json, QuestionContent.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read question content from JSON", e);
        }
    }
}
