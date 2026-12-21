package com.harding.hestia.service.push;

import java.util.Collection;
import java.util.Set;

/** Sends notifications through a push service, for example FCM. */
public interface PushSender {

    /** @return the tokens that the push service no longer knows, so that the caller can forget them */
    Set<String> send(Collection<String> tokens, PushMessage message);
}
