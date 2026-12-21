package com.harding.hestia.mapping;

import com.harding.meals.dto.GroceryItemDto;
import com.harding.meals.dto.ReceiptDto;
import com.harding.hestia.entity.receipt.GroceryItem;
import com.harding.hestia.entity.receipt.Receipt;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ReceiptMapper {

    ReceiptDto toDto(Receipt receipt);

    GroceryItemDto toDto(GroceryItem groceryItem);
}
