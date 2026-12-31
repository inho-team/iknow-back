package example.account;

import static org.springframework.security.crypto.password.Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256;

import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;

final class PasswordHashes {
    private static final int LEGACY = 310_000;
    private static final int MAX = 2_000_000;
    private static final String PREFIX = "pbkdf2-sha256$";
    private static final Pattern FORMAT = Pattern.compile("(?:pbkdf2-sha256\\$([1-9][0-9]{5,6})\\$)?([0-9a-fA-F]{96})");
    private final int target;
    private final String dummy;

    PasswordHashes(int target) {
        if (target < 600_000 || target > MAX)
            throw new IllegalArgumentException("PBKDF2 iterations outside 600000..2000000");
        this.target = target;
        dummy = Objects.requireNonNull(encoder(target).encode(UUID.randomUUID().toString()));
    }

    private static Pbkdf2PasswordEncoder encoder(int rounds) {
        return new Pbkdf2PasswordEncoder("", 16, rounds, PBKDF2WithHmacSHA256);
    }

    String encode(Password password) {
        return PREFIX + target + "$" + Objects.requireNonNull(encoder(target).encode(password.value()));
    }

    enum Result {
        INVALID,
        CURRENT,
        UPGRADE
    }

    Result verify(Password password, String stored) {
        var match = FORMAT.matcher(stored);
        if (match.matches()) {
            int rounds = match.group(1) == null ? LEGACY : Integer.parseInt(match.group(1));
            if (rounds >= LEGACY && rounds <= MAX) {
                boolean ok = encoder(rounds).matches(password.value(), match.group(2));
                // Match the current work budget even for wrong passwords on older accounts.
                if (rounds < target) encoder(target - rounds).matches(password.value(), dummy);
                if (!ok) return Result.INVALID;
                return rounds < target ? Result.UPGRADE : Result.CURRENT;
            }
        }
        // Missing or malformed accounts take the same two derivations as a legacy failure.
        encoder(LEGACY).matches(password.value(), dummy);
        encoder(target - LEGACY).matches(password.value(), dummy);
        return Result.INVALID;
    }
}
