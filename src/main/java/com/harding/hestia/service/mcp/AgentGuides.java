package com.harding.hestia.service.mcp;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Hestia's instructions for the household agent, from resources/agent-guides. core goes to every agent prompt
 * (as the MCP server instructions, and through the OpenClaw plugin). The topics are playbooks. A message to the
 * agent starts with the guides that it needs, because a read with the guide tool costs a model step of some
 * seconds. The agent reads any other topic with the tool.
 */
@Component
public class AgentGuides {

    public static final String CORE = "core";
    public static final List<String> TOPICS = List.of("cars", "insurance", "house", "bills", "holidays",
            "car-picture", "trip-picture", "house-picture", "house-look", "discovery", "mail-triage", "daily-review", "calendar", "web-job");

    /** The topics that a member can ask about in any chat. The others are for tasks that Hestia starts. */
    private static final List<String> CHAT_TOPICS = List.of("cars", "insurance", "house", "bills", "holidays", "calendar");

    private static final Pattern DISCOVERY_SECTION = Pattern.compile("\\n## Discovery\\n.*?(?=\\n## |\\z)", Pattern.DOTALL);

    private final Map<String, String> texts = new LinkedHashMap<>();

    public AgentGuides() {
        texts.put(CORE, read(CORE));
        TOPICS.forEach(topic -> texts.put(topic, read(topic)));
    }

    public record Guide(String topic, String text) {

        private Guide withoutDiscovery() {
            return new Guide(topic, DISCOVERY_SECTION.matcher(text).replaceFirst(""));
        }
    }

    /** The guide for a topic, or core. */
    public Guide guide(String topic) {
        String text = texts.get(topic);
        if (text == null) {
            throw new IllegalArgumentException("topic must be one of " + String.join(", ", TOPICS) + ".");
        }
        return new Guide(topic, text);
    }

    /** The message of a task, after the guides that the task follows. */
    public String forTask(String message, String... topics) {
        return withGuides(message, Stream.of(topics).map(this::guide));
    }

    /** A member's first message in a chat, after the guide of the chat's area, or after all the chat guides. */
    public String forChat(String message, String area) {
        List<String> topics = area != null && CHAT_TOPICS.contains(area) ? List.of(area) : CHAT_TOPICS;
        return withGuides(message, topics.stream().map(this::guide).map(Guide::withoutDiscovery));
    }

    private static String withGuides(String message, Stream<Guide> guides) {
        return guides.map(guide -> "[Hestia guide: %s]%n%s%n[End of guide]%n%n".formatted(guide.topic(), guide.text().strip()))
                .collect(Collectors.joining("", "", message));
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
