package com.harding.hestia.service.agent;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** The public instructions with which an agent connects itself to Hestia. They hold no secret. */
@Component
public class AgentSetupGuide {

    private final String text;

    public AgentSetupGuide(@Value("classpath:agent-setup.md") Resource guide, @Value("${hestia.web-url}") String webUrl,
                           @Value("${server.servlet.context-path:}") String contextPath) throws IOException {
        this.text = guide.getContentAsString(StandardCharsets.UTF_8).replace("{{api}}", webUrl + contextPath);
    }

    public String text() {
        return text;
    }
}
