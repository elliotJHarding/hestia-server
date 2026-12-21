package com.harding.hestia.repository;

import com.harding.hestia.entity.shopping.ShoppingListItem;
import org.springframework.data.repository.CrudRepository;

public interface ShoppingListItemRepository extends CrudRepository<ShoppingListItem, Long> {
}
