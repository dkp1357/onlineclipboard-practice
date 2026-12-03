package com.example.onlineclipboard.helper;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ClientIpResolverTests {

    private final ClientIpResolver resolver = new ClientIpResolver();

    @Test
    void usesTheRightmostForwardedForEntry() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        request.addHeader("X-Forwarded-For", "1.2.3.4, 198.51.100.10, 203.0.113.9");

        assertThat(this.resolver.resolve(request)).isEqualTo("203.0.113.9");
    }

    @Test
    void fallsBackToRemoteAddressWithoutTheHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.0.2.44");

        assertThat(this.resolver.resolve(request)).isEqualTo("192.0.2.44");
    }

    @Test
    void groupsIpv6AddressesBySlash64() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("2001:db8:1:2:3:4:5:6");

        assertThat(this.resolver.resolve(request)).isEqualTo("2001:db8:1:2::/64");
    }

    @Test
    void ignoresBlankForwardedForEntries() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.0.2.45");
        request.addHeader("X-Forwarded-For", "  ");

        assertThat(this.resolver.resolve(request)).isEqualTo("192.0.2.45");
    }
}
