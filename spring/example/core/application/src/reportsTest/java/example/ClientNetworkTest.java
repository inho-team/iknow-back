package example;

import static example.shared.ClientNetwork.bucket;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ClientNetworkTest {
    @Test
    void sharedNetworks() {
        assertEquals(bucket("2001:db8::1", "", null), bucket("::1", "::1", "2001:0db8::abcd"));
        assertNotEquals(bucket("2001:db8::1", "", null), bucket("2001:db8:0:1::2", "", null));
        assertEquals("192.0.2.1", bucket("::ffff:c000:201", "", null));
        assertEquals("192.0.2.1", bucket("::1", "0:0:0:0:0:0:0:1", "::ffff:192.0.2.1"));
        assertEquals(bucket("::1", "", null), bucket("::2", "::1", "192.0.2.1"));
    }

    @Test
    void invalidForwardingUsesPeer() {
        for (var bad : new String[] {
            "example.org",
            "fe80::1%3",
            "1::2::3",
            ":::",
            "1:2",
            "1.1.1.256",
            "1.1.1.01",
            "1.2.3.4,5.6.7.8",
            "1:2:3:4:5:6:7:8::",
            "dead",
            "[::1]"
        }) {
            assertEquals("127.0.0.1", bucket("127.0.0.1", "127.0.0.1", bad), bad);
        }
    }
}
