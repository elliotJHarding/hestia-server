package com.harding.hestia.entity.area;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.List;

/** Stores an area's blocks as JSON text, so one column works on both Postgres and H2. */
@Converter
public class BlocksConverter implements AttributeConverter<List<Block>, String> {

    private static final TypeReference<List<Block>> BLOCKS = new TypeReference<>() {
    };
    private static final ObjectMapper JSON = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Override
    public String convertToDatabaseColumn(List<Block> blocks) {
        try {
            return JSON.writerFor(BLOCKS).writeValueAsString(blocks == null ? List.of() : blocks);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write area blocks as JSON", e);
        }
    }

    @Override
    public List<Block> convertToEntityAttribute(String json) {
        try {
            return json == null ? List.of() : JSON.readValue(json, BLOCKS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read area blocks from JSON", e);
        }
    }
}
