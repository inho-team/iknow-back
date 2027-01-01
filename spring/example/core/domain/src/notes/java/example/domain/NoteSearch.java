package example.domain;

import java.util.Objects;
import java.util.Optional;
import run.iknow.back.search.SortOrder;
import run.iknow.back.search.TimeRange;

public record NoteSearch(Optional<String> topic, TimeRange created, SortOrder<Field> order) {
    public enum Field {
        ID,
        TOPIC
    }

    public NoteSearch {
        Objects.requireNonNull(topic);
        Objects.requireNonNull(created);
        Objects.requireNonNull(order);
    }

    public boolean byTopic() {
        return order.field() == Field.TOPIC;
    }
}
