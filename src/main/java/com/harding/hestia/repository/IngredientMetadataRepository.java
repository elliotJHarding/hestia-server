package com.harding.hestia.repository;

import com.harding.hestia.entity.meal.ingredient.IngredientMetadata;
import org.springframework.data.repository.CrudRepository;

public interface IngredientMetadataRepository extends CrudRepository<IngredientMetadata, Long> {

    IngredientMetadata findByName(String name);

}
