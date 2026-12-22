package com.harding.hestia.service.push;

import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.AndroidNotification;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.MulticastMessage;
import com.google.firebase.messaging.Notification;
import com.google.firebase.messaging.SendResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

class FcmPushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(FcmPushSender.class);

    private final FirebaseMessaging messaging;

    FcmPushSender(FirebaseMessaging messaging) {
        this.messaging = messaging;
    }

    @Override
    public Set<String> send(Collection<String> tokens, PushMessage message) {
        List<String> to = List.copyOf(tokens);
        MulticastMessage multicast = MulticastMessage.builder()
                .addAllTokens(to)
                .setNotification(Notification.builder().setTitle(message.title()).setBody(message.body()).build())
                .putAllData(message.data())
                .setAndroidConfig(androidConfig(message))
                .build();
        try {
            return unknownTokens(to, messaging.sendEachForMulticast(multicast).getResponses());
        } catch (FirebaseMessagingException e) {
            log.warn("FCM did not take the notification: {}", e.getMessage());
            return Set.of();
        }
    }

    /** Private: a phone that hides sensitive content on its lock screen shows only that Hestia sent something. */
    private static AndroidConfig androidConfig(PushMessage message) {
        AndroidNotification.Builder notification = AndroidNotification.builder()
                .setVisibility(AndroidNotification.Visibility.PRIVATE);
        if (message.tag() != null) {
            notification.setTag(message.tag());
        }
        return AndroidConfig.builder()
                .setPriority(AndroidConfig.Priority.HIGH)
                .setNotification(notification.build())
                .build();
    }

    private static Set<String> unknownTokens(List<String> tokens, List<SendResponse> responses) {
        Set<String> unknown = new HashSet<>();
        for (int i = 0; i < responses.size(); i++) {
            FirebaseMessagingException error = responses.get(i).getException();
            if (error == null) {
                continue;
            }
            if (error.getMessagingErrorCode() == MessagingErrorCode.UNREGISTERED) {
                unknown.add(tokens.get(i));
            } else {
                log.warn("FCM could not send to a device: {}", error.getMessage());
            }
        }
        return unknown;
    }
}
