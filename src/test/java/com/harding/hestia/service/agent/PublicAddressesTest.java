package com.harding.hestia.service.agent;

import com.harding.hestia.properties.AgentProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A member's address must never lead the server into its own network. The addresses are literal: no test uses DNS. */
class PublicAddressesTest {

    private static final String OWN_ADDRESS = "https://9.9.9.10";

    private final PublicAddresses addresses = new PublicAddresses(new AgentProperties(), OWN_ADDRESS);

    @ParameterizedTest
    @ValueSource(strings = {"https://9.9.9.9:8443/a2a/v1", "https://[2620:fe::fe]/a2a/v1"})
    void aPublicAddressPasses(String url) {
        assertThat(addresses.require(url)).hasToString(url);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://127.0.0.1/a2a/v1", "https://10.0.0.1", "https://172.16.0.1", "https://192.168.1.10",
            "https://169.254.169.254/latest/meta-data", "https://100.64.0.10", "https://0.0.0.0",
            "https://[::1]", "https://[fd00::1]", "https://[fe80::1]", "https://[::ffff:10.0.0.1]",
            "https://[2002:0a00:0001::1]", "https://[64:ff9b::a00:1]", OWN_ADDRESS})
    void anAddressInsideANetworkDoesNot(String url) {
        assertThatThrownBy(() -> addresses.require(url)).hasMessageContaining("isn’t on the public internet");
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://9.9.9.9/a2a/v1", "ftp://9.9.9.9"})
    void onlyHttpsPasses(String url) {
        assertThatThrownBy(() -> addresses.require(url)).hasMessageContaining("https://");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "my-agent", "https://", "https://user:secret@9.9.9.9", "https://9.9.9.9/#x", "not an address"})
    void aBrokenAddressGetsAnExample(String url) {
        assertThatThrownBy(() -> addresses.require(url)).hasMessageContaining("It looks like https://");
    }

    @Test
    void aLocalServerMayCallAnAgentOnThisComputer() {
        AgentProperties local = new AgentProperties();
        local.setAllowPrivateAddresses(true);

        assertThat(new PublicAddresses(local, OWN_ADDRESS).require("http://localhost:18789/a2a/v1").getPort()).isEqualTo(18789);
    }
}
