package com.harding.hestia.service.agent;

import com.harding.hestia.properties.AgentProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;

/**
 * Keeps the server from calling into its own network. A member chooses their agent's address, and the server calls it
 * from inside the cluster: without this, an address such as 10.0.0.1 would reach systems that no member may see.
 */
@Component
public class PublicAddresses {

    private final boolean allowPrivate;
    private final String ownHost;

    public PublicAddresses(AgentProperties properties, @Value("${hestia.web-url}") String webUrl) {
        this.allowPrivate = properties.isAllowPrivateAddresses();
        this.ownHost = URI.create(webUrl).getHost();
    }

    /**
     * Call it before each request, not only when the address is saved: the name can point somewhere else later. The JVM
     * keeps the answer for a short time, so the request that follows goes to the address that was checked here.
     *
     * @throws IllegalArgumentException with words for the member
     */
    public URI require(String url) {
        URI uri = parse(url);
        if (allowPrivate) {
            return uri;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalArgumentException("The address has to start with https://.");
        }
        List<InetAddress> addresses = resolve(uri.getHost());
        if (!addresses.stream().allMatch(PublicAddresses::isPublic) || addresses.stream().anyMatch(resolve(ownHost)::contains)) {
            throw new IllegalArgumentException("Hestia can’t reach that address, because it isn’t on the public internet.");
        }
        return uri;
    }

    private static URI parse(String url) {
        try {
            URI uri = URI.create(url.strip());
            if (uri.getHost() != null && uri.getUserInfo() == null && uri.getFragment() == null) {
                return uri;
            }
        } catch (IllegalArgumentException e) {
            // The answer is the same as for an address with no host.
        }
        throw new IllegalArgumentException("That isn’t a complete address. It looks like https://my-agent.example.com/a2a/v1.");
    }

    private static List<InetAddress> resolve(String host) {
        try {
            return Arrays.asList(InetAddress.getAllByName(host));
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("There’s nothing called " + host + " on the internet.");
        }
    }

    static boolean isPublic(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        int first = bytes[0] & 0xff;
        int second = bytes[1] & 0xff;
        return switch (address) {
            case Inet4Address ignored -> !(first == 0 || first >= 240
                    // Carrier and Tailscale networks, protocol assignments, and test networks.
                    || (first == 100 && second >= 64 && second <= 127)
                    || (first == 192 && second == 0 && bytes[2] == 0)
                    || (first == 198 && (second == 18 || second == 19)));
            // Only 2000::/3 is public. 2002::/16 (6to4) and 2001::/32 (Teredo) hide an IPv4 address.
            case Inet6Address ignored -> (first & 0xe0) == 0x20
                    && !(first == 0x20 && second == 0x02)
                    && !(first == 0x20 && second == 0x01 && bytes[2] == 0 && bytes[3] == 0);
            default -> false;
        };
    }
}
