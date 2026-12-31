package example.domain;

import java.util.Objects;

public record Note(long id, String topic) {
    public Note {
        Objects.requireNonNull(topic);
    }
}
