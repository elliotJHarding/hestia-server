package com.harding.hestia.service.logo;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebsiteDomainTest {

    @ParameterizedTest
    @CsvSource({
            "octopus.energy, octopus.energy",
            "https://www.Aviva.co.uk/login?member=1, aviva.co.uk",
            "leeds.gov.uk, leeds.gov.uk",
            // Nothing that an email could hide in a subdomain or a path leaves Hestia, on a shared host too.
            "household-secret.attacker.com/more-secrets, attacker.com",
            "household-secret.github.io, github.io",
    })
    void keepsOnlyTheRegisteredDomain(String website, String domain) {
        assertThat(WebsiteDomain.of(website).value()).isEqualTo(domain);
    }

    @ParameterizedTest
    @ValueSource(strings = {"localhost", "192.168.1.242", "http://10.0.0.1/admin", "co.uk", "Octopus Energy", "https://"})
    void refusesWhatIsNotAPublicWebsite(String website) {
        assertThatThrownBy(() -> WebsiteDomain.of(website))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("website must be the organisation's own website");
    }
}
