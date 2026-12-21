package com.harding.hestia.mapping;

import com.harding.meals.dto.PlanDto;
import com.harding.hestia.entity.plan.Plan;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

@Mapper(componentModel = "spring", uses = {PlanMealMapper.class, ShoppingListItemMapper.class})
public interface PlanMapper {
    PlanMapper INSTANCE = Mappers.getMapper(PlanMapper.class);

    PlanDto toDto(Plan plan);

    @Mapping(target = "meals", ignore = true)
    @Mapping(target = "user", ignore = true)
    Plan toEntity(PlanDto dto);
}

