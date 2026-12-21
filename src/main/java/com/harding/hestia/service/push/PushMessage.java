package com.harding.hestia.service.push;

import java.util.Map;

/** A notification for a phone. Data is for the app, for example the screen to open on a tap. */
public record PushMessage(String title, String body, Map<String, String> data) {
}
