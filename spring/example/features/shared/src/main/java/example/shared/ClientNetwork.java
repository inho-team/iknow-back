package example.shared;

import java.util.Arrays;
import java.util.HexFormat;
import org.jspecify.annotations.Nullable;

/** Literal addresses only. No resolver or interface lookups on the request path. */
public final class ClientNetwork {
    private ClientNetwork() {}

    public static String bucket(String peer, String trusted, @Nullable String forwarded) {
        var address = parse(peer);
        if (address == null) return "unknown";
        // Trust a single host, never the whole rate-limit prefix.
        if (Arrays.equals(address, parse(trusted))) {
            var client = parse(forwarded);
            if (client != null) address = client;
        }
        if (address.length == 4) {
            return (address[0] & 255) + "." + (address[1] & 255) + "." + (address[2] & 255) + "." + (address[3] & 255);
        }
        return HexFormat.of().formatHex(address, 0, 8) + "/64";
    }

    private static byte @Nullable [] parse(@Nullable String input) {
        if (input == null || input.length() > 45 || !input.matches("[0-9A-Fa-f:.]+")) return null;
        if (!input.contains(":")) return ipv4(input);
        if (input.contains(".")) {
            int start = input.lastIndexOf(':') + 1;
            var tail = ipv4(input.substring(start));
            if (tail == null) return null;
            var hex = HexFormat.of().formatHex(tail);
            input = input.substring(0, start) + hex.substring(0, 4) + ":" + hex.substring(4);
        }
        return ipv6(input);
    }

    private static byte @Nullable [] ipv6(String input) {
        var halves = input.split("::", -1);
        if (halves.length > 2) return null;
        var result = new byte[16];
        int used = 0;
        for (int i = 0; i < halves.length; i++) {
            if (halves[i].isEmpty()) continue;
            var words = halves[i].split(":", -1);
            used += words.length;
            if (used > 8) return null;
            int pos = i == 0 ? 0 : 16 - words.length * 2;
            for (String word : words) {
                if (word.isEmpty() || word.length() > 4) return null;
                int n = Integer.parseInt(word, 16);
                result[pos++] = (byte) (n >>> 8);
                result[pos++] = (byte) n;
            }
        }
        if (halves.length == 1 ? used != 8 : used >= 8) return null;
        if (HexFormat.of().formatHex(result, 0, 12).equals("00000000000000000000ffff")) {
            return Arrays.copyOfRange(result, 12, 16);
        }
        return result;
    }

    private static byte @Nullable [] ipv4(String input) {
        var parts = input.split("\\.", -1);
        if (parts.length != 4) return null;
        var result = new byte[4];
        for (int i = 0; i < 4; i++) {
            if (!parts[i].matches("0|[1-9][0-9]{0,2}")) return null;
            int value = Integer.parseInt(parts[i]);
            if (value > 255) return null;
            result[i] = (byte) value;
        }
        return result;
    }
}
