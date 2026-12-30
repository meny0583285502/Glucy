package il.pumpreader;

import java.net.URLDecoder;
import java.util.Locale;

/** Accepts "https://host" or the xDrip+ form "https://SECRET@host/api/v1/". */
final class Address {
    final String url;
    /** Empty when the address held no secret. */
    final String secret;

    private Address(String u, String s) { url = u; secret = s; }

    /** @return null if the text is not a usable https address. */
    static Address parse(String text) {
        String s = text.replaceAll("[\\s\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069]", "");
        if (!s.toLowerCase(Locale.US).startsWith("https://")) return null;
        s = s.substring(8);
        int slash = s.indexOf('/');
        String host = slash < 0 ? s : s.substring(0, slash);
        String path = slash < 0 ? "" : s.substring(slash);
        String secret = "";
        int at = host.lastIndexOf('@');
        if (at >= 0) {
            secret = host.substring(0, at);
            host = host.substring(at + 1);
            try { secret = URLDecoder.decode(secret.replace("+", "%2B"), "UTF-8"); } catch (Exception e) { /* not encoded */ }
        }
        if (!host.matches("[A-Za-z0-9.-]+(:[0-9]+)?") || path.indexOf('?') >= 0 || path.indexOf('#') >= 0) return null;
        path = path.replaceAll("/+$", "").replaceAll("/api/v1$", "").replaceAll("/+$", "");
        return new Address("https://" + host + path, secret);
    }
}
