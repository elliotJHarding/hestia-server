package com.harding.hestia.mapping;

import com.harding.meals.dto.RecipeDto;
import com.harding.hestia.entity.meal.Recipe;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

@Mapper(componentModel = "spring")
public interface RecipeMapper {
    RecipeMapper INSTANCE = Mappers.getMapper(RecipeMapper.class);

    @Mapping(target = "image", ignore = true)
    RecipeDto toDto(Recipe recipe);

    Recipe toEntity(RecipeDto dto);
}
