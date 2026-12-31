package example.shared;

import java.util.Optional;

public interface TokenLookup {
    Optional<String> owner(String token);
}
