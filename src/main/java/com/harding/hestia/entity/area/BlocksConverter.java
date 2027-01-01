package com.harding.hestia.entity.area;

import com.fasterxml.jackson.core.type.TypeReference;
import jakarta.persistence.Converter;

import java.util.List;

/** An area's blocks as JSON text. */
@Converter
public class BlocksConverter extends JsonListConverter<Block> {

    public BlocksConverter() {
        super(new TypeReference<List<Block>>() {
        });
    }
}
