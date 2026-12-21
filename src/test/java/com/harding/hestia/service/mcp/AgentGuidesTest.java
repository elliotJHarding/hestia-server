package com.harding.hestia.service.mcp;

import com.harding.hestia.service.mcp.AgentGuides.DiscoveryArea;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AgentGuidesTest {

    private final AgentGuides guides = new AgentGuides();

    @Test
    void discoveryFillsEachAreaWhoseGuideHasADiscoverySectionWithTheGuidesTitleAsItsName() {
        assertThat(guides.discoveryAreas()).containsExactly(
                new DiscoveryArea("cars", "Cars"),
                new DiscoveryArea("insurance", "Insurance"),
                new DiscoveryArea("house", "House"),
                new DiscoveryArea("bills", "Bills"));
    }
}
