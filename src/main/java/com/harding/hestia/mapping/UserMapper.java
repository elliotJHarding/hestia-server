package com.harding.hestia.mapping;

import com.harding.meals.dto.AppUserDto;
import com.harding.hestia.entity.user.PublicDetails;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

@Mapper(componentModel = "spring")
public interface UserMapper {
    UserMapper INSTANCE = Mappers.getMapper(UserMapper.class);

    AppUserDto toDto(PublicDetails userDetails);

}