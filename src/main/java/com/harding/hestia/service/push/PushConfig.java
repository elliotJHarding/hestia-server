package com.harding.hestia.service.push;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Set;

/**
 * Push goes through FCM when the server has a Firebase service account key.
 * Without one, the server sends no notifications, and the app still polls for replies.
 */
@Configuration
class PushConfig {

    private static final Logger log = LoggerFactory.getLogger(PushConfig.class);

    @Bean
    PushSender pushSender(@Value("${hestia.push.fcm-credentials-file:}") String credentialsFile) throws IOException {
        if (credentialsFile.isBlank()) {
            log.info("Push notifications are off: hestia.push.fcm-credentials-file is not set");
            return (tokens, message) -> Set.of();
        }
        try (InputStream key = new FileInputStream(credentialsFile)) {
            FirebaseOptions options = FirebaseOptions.builder().setCredentials(GoogleCredentials.fromStream(key)).build();
            return new FcmPushSender(FirebaseMessaging.getInstance(FirebaseApp.initializeApp(options, "hestia-push")));
        }
    }
}
