package example.shared;

import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

final class WorkflowIds {
    private static final Pattern UUID_FORMAT = Pattern.compile("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

    private WorkflowIds() {}

    static boolean valid(@Nullable String value) {
        return value != null && UUID_FORMAT.matcher(value).matches();
    }
}
