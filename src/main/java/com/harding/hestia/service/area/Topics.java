package com.harding.hestia.service.area;

import java.util.regex.Pattern;

/** The name of what a question or a follow-up settles, like "meals.shop-day". The agent words the same need differently each time. */
final class Topics {

    private static final int MAX_LENGTH = 60;
    private static final Pattern TOPIC = Pattern.compile("[a-z0-9]+([.-][a-z0-9]+)*");

    private Topics() {
    }

    static String required(String value) {
        String topic = Fields.required("topic", value);
        if (topic.length() > MAX_LENGTH || !TOPIC.matcher(topic).matches()) {
            throw new IllegalArgumentException(
                    "topic must be lower-case words with dots or hyphens, like meals.shop-day, at most 60 characters.");
        }
        return topic;
    }
}
