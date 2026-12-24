package com.healthtrack.api.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientIpResolverTest {

    private static String resolve(String trusted, String remote, String forwarded) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remote);
        if (forwarded != null) {
            request.addHeader("X-Forwarded-For", forwarded);
        }
        return new ClientIpResolver(trusted).resolve(request);
    }

    @Test
    void headerIsIgnoredWithoutTrustedProxy() {
        assertEquals("203.0.113.5", resolve("", "203.0.113.5", "1.2.3.4"));
    }

    @Test
    void addressSeenByTrustedProxyIsUsed() {
        assertEquals("203.0.113.5", resolve("10.0.0.2", "10.0.0.2", "203.0.113.5"));
    }

    @Test
    void valuePrependedByClientIsIgnored() {
        assertEquals("203.0.113.5", resolve("10.0.0.2", "10.0.0.2", "1.2.3.4, 203.0.113.5"));
    }

    @Test
    void invalidHeaderFallsBackToProxyAddress() {
        assertEquals("10.0.0.2", resolve("10.0.0.2", "10.0.0.2", "<script>"));
    }
}
