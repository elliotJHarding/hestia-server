package com.harding.hestia.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.serializer.JdkSerializationRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.SerializationException;

/**
 * Sessions in Redis hold the signed-in member as a serialized Java object. A deploy that renames or changes a class
 * makes the old ones unreadable. Such a value then counts as absent, so the member signs in again. Without this, each
 * request with the old cookie fails, and the sign-in request too.
 */
@Configuration
public class SessionConfig {

    private static final Logger log = LoggerFactory.getLogger(SessionConfig.class);

    /** Spring Session looks for this bean name. */
    @Bean
    public RedisSerializer<Object> springSessionDefaultRedisSerializer() {
        return new JdkSerializationRedisSerializer(SessionConfig.class.getClassLoader()) {
            @Override
            public Object deserialize(byte[] bytes) {
                try {
                    return super.deserialize(bytes);
                } catch (SerializationException e) {
                    log.info("A session value is from another version of the server, so it is ignored: {}", e.getMostSpecificCause().toString());
                    return null;
                }
            }
        };
    }
}
