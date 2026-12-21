package com.harding.hestia.service.mcp;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Hestia's instructions for the household agent, from resources/agent-guides. core goes to every agent prompt
 * (as the MCP server instructions, and through the OpenClaw plugin). The topics are playbooks that the agent
 * reads with the guide tool before it works on that topic.
 */
@Component
public class AgentGuides {

    public static final String CORE = "core";
    public static final List<String> TOPICS = List.of("cars", "insurance", "house", "bills", "car-picture",
            "house-picture", "discovery", "mail-triage", "calendar");

    private final Map<String, String> texts = new LinkedHashMap<>();

    public AgentGuides() {
        texts.put(CORE, read(CORE));
        TOPICS.forEach(topic -> texts.put(topic, read(topic)));
    }

    public record Guide(String topic, String text) {
    }

    /** The guide for a topic, or core. */
    public Guide guide(String topic) {
        String text = texts.get(topic);
        if (text == null) {
            throw new IllegalArgumentException("topic must be one of " + String.join(", ", TOPICS) + ".");
        }
        return new Guide(topic, text);
    }

    /** An area that discovery fills: its guide has a "## Discovery" section. */
    public record DiscoveryArea(String key, String name) {
    }

    /**
     * The areas that discovery fills, in guide order. A new area joins discovery when its guide gets a
     * "## Discovery" section, with no change to the code. The name is the guide's "# " title.
     */
    public List<DiscoveryArea> discoveryAreas() {
        return TOPICS.stream()
                .filter(topic -> texts.get(topic).contains("\n## Discovery\n"))
                .map(topic -> new DiscoveryArea(topic, titleOf(texts.get(topic))))
                .toList();
    }

    public String core() {
        return texts.get(CORE);
    }

    private static String titleOf(String text) {
        return text.lines().filter(line -> line.startsWith("# ")).findFirst().orElseThrow().substring(2).strip();
    }

    private static String read(String topic) {
        try {
            return new ClassPathResource("agent-guides/" + topic + ".md").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("The agent guide " + topic + " is missing", e);
        }
    }
}
