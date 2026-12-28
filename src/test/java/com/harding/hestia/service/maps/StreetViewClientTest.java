package com.harding.hestia.service.maps;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.harding.hestia.properties.MapsProperties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StreetViewClientTest {

    @Test
    void withNoKeyStreetViewIsUnavailableAndGoogleIsNotCalled() {
        StreetViewClient client = new StreetViewClient(new MapsProperties(), new ObjectMapper());

        assertThatThrownBy(() -> client.panoramaAt("12 Example Street, Exampletown"))
                .isInstanceOf(StreetViewUnavailableException.class)
                .hasMessage("Street View is not set up on this server: hestia.maps.api-key (GOOGLE_MAPS_API_KEY) is not set.");
        assertThatThrownBy(() -> client.photoAt("12 Example Street, Exampletown"))
                .isInstanceOf(StreetViewUnavailableException.class);
    }
}
