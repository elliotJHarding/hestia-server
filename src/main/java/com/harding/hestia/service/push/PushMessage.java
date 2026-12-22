package com.harding.hestia.service.push;

import java.util.Map;

/**
 * A notification for a phone. Data is for the app, for example the screen to open on a tap.
 *
 * @param tag a new notification takes the place of an older one with the same tag. Null when each one must stay.
 */
public record PushMessage(String title, String body, Map<String, String> data, String tag) {

    public PushMessage(String title, String body, Map<String, String> data) {
        this(title, body, data, null);
    }
}
