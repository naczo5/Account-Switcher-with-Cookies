package ru.vidtu.iasfork.cookie;

/**
 * A single Netscape-format HTTP cookie entry.
 */
public final class CookieEntry {
    private final String domain;
    private final String path;
    private final boolean secure;
    private final String name;
    private final String value;

    public CookieEntry(String domain, String path, boolean secure, String name, String value) {
        this.domain = domain;
        this.path = path;
        this.secure = secure;
        this.name = stripControlChars(name);
        this.value = stripControlChars(value);
    }

    /**
     * A cookie value cannot carry control characters. Stripping them here keeps a malformed
     * dump from producing a header value that HTTP rejects with a message containing the cookie.
     */
    private static String stripControlChars(String raw) {
        if (raw == null) {
            return null;
        }
        StringBuilder clean = null;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= 0x20 && c != 0x7F) {
                if (clean != null) {
                    clean.append(c);
                }
            } else if (clean == null) {
                clean = new StringBuilder(raw.length());
                clean.append(raw, 0, i);
            }
        }
        return clean == null ? raw : clean.toString();
    }

    public String domain() {
        return domain;
    }

    public String path() {
        return path;
    }

    public boolean secure() {
        return secure;
    }

    public String name() {
        return name;
    }

    public String value() {
        return value;
    }

    public String pair() {
        return name + '=' + value;
    }
}
