package example.shared;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class WorkflowMessagesTest {
    @Test
    void coversEveryDomainError() {
        var codes = new HashSet<String>();
        for (var type : DomainError.class.getPermittedSubclasses()) {
            if (type.isEnum()) {
                for (var error : type.getEnumConstants()) codes.add(((DomainError) error).code());
            } else {
                assertEquals(DomainError.RateLimited.class, type);
                codes.add(new DomainError.RateLimited(1).code());
            }
        }
        assertEquals(codes, new WorkflowMessages().english().stringPropertyNames());
    }

    @Test
    void rejectsMissingAndBlankTranslationsAtConstruction() {
        var en = new Properties();
        en.setProperty("NOTE_NOT_FOUND", "Note not found.");
        var ko = new Properties();
        assertThrows(IllegalStateException.class, () -> new WorkflowMessages(en, ko));
        ko.setProperty("NOTE_NOT_FOUND", " ");
        assertThrows(IllegalStateException.class, () -> new WorkflowMessages(en, ko));
    }
}
