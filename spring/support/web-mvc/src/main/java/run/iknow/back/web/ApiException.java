package run.iknow.back.web;

import java.util.Objects;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * An expected failure that the client can act on. The message becomes the problem {@code detail},
 * so it must be safe to show to users and must not contain secrets or raw input.
 */
public class ApiException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,63}");

    private final int status;
    private final String code;

    public ApiException(int status, String code, String detail) {
        this(status, code, detail, null);
    }

    public ApiException(int status, String code, String detail, @Nullable Throwable cause) {
        super(Objects.requireNonNull(detail, "detail"), cause);
        if (status < 400 || status > 599) {
            throw new IllegalArgumentException(
                    "[API_STATUS] Expected an HTTP error status from 400 to 599 but got " + status + ".");
        }
        if (code == null || !CODE.matcher(code).matches()) {
            throw new IllegalArgumentException("[API_CODE] Expected an upper snake case code such as NOTE_NOT_FOUND.");
        }
        this.status = status;
        this.code = code;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }
}
