package com.harding.hestia.service.area;

import java.util.NoSuchElementException;

/** The household has no item with this id or key. Another household's item is also not found. */
public class ItemNotFoundException extends NoSuchElementException {

    public ItemNotFoundException(String message) {
        super(message);
    }
}
