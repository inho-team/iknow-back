package example.account;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;

class PasswordHashesTest {
    @Test
    void boundedWorkAndTiming() {
        assertThrows(IllegalArgumentException.class, () -> new PasswordHashes(599999));
        var hashes = new PasswordHashes(600000);
        var password = new Password("random-test-value");
        var current = hashes.encode(password);
        var legacy = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8().encode(password.value());
        assertEquals(PasswordHashes.Result.CURRENT, hashes.verify(password, current));
        assertEquals(PasswordHashes.Result.UPGRADE, hashes.verify(password, Objects.requireNonNull(legacy)));
        for (String cost : new String[] {"309999", "2000001", "99999999999"}) {
            assertEquals(PasswordHashes.Result.INVALID, hashes.verify(password, current.replace("600000", cost)));
        }
        var wrong = new Password("different-test-value");
        String[] samples = {current, legacy, ""};
        long[][] times = new long[3][7];
        for (int i = 0; i < 7; i++) {
            for (int j = 0; j < samples.length; j++) {
                long start = System.nanoTime();
                assertEquals(PasswordHashes.Result.INVALID, hashes.verify(wrong, samples[j]));
                times[j][i] = (System.nanoTime() - start) / 1_000_000;
            }
        }
        for (var series : times) Arrays.sort(series);
        System.out.printf("PBKDF2 median ms current=%d legacy=%d missing=%d%n", times[0][3], times[1][3], times[2][3]);
    }
}
