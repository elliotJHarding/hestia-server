package com.harding.hestia.service.mcp;

import com.harding.hestia.service.mcp.AgentGuides.DiscoveryArea;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class AgentGuidesTest {

    private final AgentGuides guides = new AgentGuides();

    @Test
    void discoveryFillsEachAreaWhoseGuideHasADiscoverySectionWithTheGuidesTitleAsItsName() {
        assertThat(guides.discoveryAreas()).containsExactly(
                new DiscoveryArea("cars", "Cars"),
                new DiscoveryArea("insurance", "Insurance"),
                new DiscoveryArea("house", "House"),
                new DiscoveryArea("bills", "Bills"),
                new DiscoveryArea("holidays", "Holidays"));
    }

    @Test
    void aChatInAnAreaStartsWithTheGuideOfThatArea() {
        assertThat(topicsIn(guides.forChat("When does it renew?", "insurance"))).containsExactly("insurance");
    }

    @Test
    void aChatWithNoAreaOrAnAreaWithNoGuideStartsWithEveryChatGuide() {
        assertThat(topicsIn(guides.forChat("Hello", null)))
                .containsExactly("cars", "insurance", "house", "bills", "holidays", "calendar")
                .isEqualTo(topicsIn(guides.forChat("Hello", "pets")));
    }

    @Test
    void onlyADiscoveryTaskGetsTheDiscoverySectionOfAGuide() {
        assertThat(guides.forTask("Fill it.", "discovery", "cars")).contains("## Discovery", "## Saving");
        assertThat(guides.forChat("Hello", "cars")).doesNotContain("## Discovery").contains("## Dates", "## Saving");
    }

    @Test
    void theMessageComesUnchangedAfterTheGuides() {
        assertThat(guides.forTask("100% of “it”", "calendar"))
                .startsWith("[Hestia guide: calendar]%n# Calendar".formatted())
                .endsWith("[End of guide]%n%n100%% of “it”".formatted());
    }

    private static List<String> topicsIn(String message) {
        return Pattern.compile("\\[Hestia guide: ([a-z-]+)]").matcher(message).results().map(found -> found.group(1)).toList();
    }
}
