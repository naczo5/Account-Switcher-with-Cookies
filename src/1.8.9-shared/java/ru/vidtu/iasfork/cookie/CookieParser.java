package ru.vidtu.iasfork.cookie;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parser for Microsoft cookie alt files (Netscape export and Localts token format).
 */
public final class CookieParser {
    private static final String MSA_TOKEN_PREFIX = "M.C";
    private static final Pattern SPACE_NETSCAPE_LINE = Pattern.compile(
            "^(\\S+)\\s+(TRUE|FALSE)\\s+(\\S+)\\s+(TRUE|FALSE)\\s+(\\d+)\\s+(\\S+)(?:\\s+(.*))?$",
            Pattern.CASE_INSENSITIVE);

    private CookieParser() {
    }

    public static List<String> splitRecords(String text) {
        String trimmed = normalizeInput(text).trim();
        List<String> empty = new ArrayList<String>();
        if (trimmed.isEmpty()) {
            return empty;
        }
        List<String> bySource = splitLookahead(trimmed, "(?m)(?=^Source\\s*:)");
        if (bySource.size() > 1) {
            return bySource;
        }
        List<String> byNetscape = splitLookahead(trimmed, "(?m)(?=^# Netscape HTTP Cookie File)");
        if (byNetscape.size() > 1) {
            return byNetscape;
        }
        List<String> byDash = new ArrayList<String>();
        String[] dashParts = trimmed.split("(?m)^-{3,}\\s*$");
        for (String part : dashParts) {
            String blob = part.trim();
            if (!blob.isEmpty()) {
                byDash.add(blob);
            }
        }
        if (byDash.size() > 1) {
            return byDash;
        }
        List<String> single = new ArrayList<String>();
        single.add(trimmed);
        return single;
    }

    private static List<String> splitLookahead(String text, String regex) {
        String[] parts = text.split(regex);
        List<String> out = new ArrayList<String>(parts.length);
        for (String part : parts) {
            String blob = part.trim();
            if (!blob.isEmpty()) {
                out.add(blob);
            }
        }
        return out;
    }

    private static String visibleLine(String line) {
        line = line.trim();
        if (line.length() >= "#HttpOnly_".length()
                && line.regionMatches(true, 0, "#HttpOnly_", 0, "#HttpOnly_".length())) {
            return line.substring("#HttpOnly_".length()).trim();
        }
        return line;
    }

    /**
     * Decodes a cookie/token file's bytes, honouring UTF-16 BOMs, UTF-8 BOMs and
     * windows-1252 fallback. Public so the import screen decodes file dumps the
     * same way this parser does.
     */
    public static String decodeBytes(byte[] bytes) {
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
            return new String(bytes, StandardCharsets.UTF_16LE);
        }
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
            return new String(bytes, StandardCharsets.UTF_16BE);
        }
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
            return new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        }
        int nuls = 0;
        int probe = Math.min(bytes.length, 64);
        for (int i = 0; i < probe; i++) {
            if (bytes[i] == 0) {
                nuls++;
            }
        }
        if (nuls > 8) {
            return new String(bytes, StandardCharsets.UTF_16LE);
        }
        String utf8 = new String(bytes, StandardCharsets.UTF_8);
        if (utf8.indexOf('\uFFFD') >= 0) {
            try {
                return new String(bytes, "windows-1252");
            } catch (Exception ignored) {
            }
        }
        return utf8;
    }

    public static ParsedCookies fromPath(String path) throws CookieAuthException {
        String normalized = normalizePath(path);
        try {
            byte[] bytes = Files.readAllBytes(Paths.get(normalized));
            return fromText(decodeBytes(bytes));
        } catch (IOException e) {
            throw new CookieAuthException("Unable to read cookie file: " + normalized, "ias.error.cookie.file");
        }
    }

    private static String normalizePath(String path) {
        path = path.trim();
        if (path.length() >= 2 && path.charAt(0) == '"' && path.charAt(path.length() - 1) == '"') {
            return path.substring(1, path.length() - 1).trim();
        }
        return path;
    }

    public static ParsedCookies fromText(String text) throws CookieAuthException {
        String trimmed = normalizeInput(text).trim();
        if (trimmed.contains("\t") && looksLikeNetscape(trimmed)) {
            return fromNetscape(trimmed);
        }
        if (looksLikeLocalts(trimmed)) {
            return fromLocalts(trimmed);
        }
        if (looksLikeCookieHeader(trimmed)) {
            return fromCookieHeader(trimmed);
        }
        if (trimmed.contains("\t") || looksLikeSpaceSeparatedNetscape(trimmed)) {
            return fromNetscape(trimmed.contains("\t") ? trimmed : convertSpaceSeparatedNetscape(trimmed));
        }
        throw new CookieAuthException(
                "Unrecognized cookie format. Use a Netscape cookie file, semicolon-separated cookie header, or Localts token file.",
                "ias.error.cookie.invalid");
    }

    private static String normalizeInput(String text) {
        text = text.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n');
        if (text.contains("\t")) {
            return text;
        }
        if (!looksLikeSpaceSeparatedNetscape(text)) {
            return text;
        }
        return convertSpaceSeparatedNetscape(text);
    }

    private static boolean looksLikeSpaceSeparatedNetscape(String text) {
        for (String line : text.split("\n")) {
            line = visibleLine(line);
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            return SPACE_NETSCAPE_LINE.matcher(line).matches();
        }
        return false;
    }

    private static String convertSpaceSeparatedNetscape(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (String line : text.split("\n", -1)) {
            String stripped = visibleLine(line);
            if (stripped.isEmpty() || stripped.startsWith("#")) {
                out.append(line).append('\n');
                continue;
            }
            Matcher matcher = SPACE_NETSCAPE_LINE.matcher(stripped);
            if (!matcher.matches()) {
                out.append(line).append('\n');
                continue;
            }
            out.append(matcher.group(1)).append('\t')
                    .append(matcher.group(2)).append('\t')
                    .append(matcher.group(3)).append('\t')
                    .append(matcher.group(4)).append('\t')
                    .append(matcher.group(5)).append('\t')
                    .append(matcher.group(6));
            String value = matcher.group(7);
            if (value != null && !value.isEmpty()) {
                out.append('\t').append(value);
            }
            out.append('\n');
        }
        return out.toString();
    }

    private static boolean looksLikeNetscape(String text) {
        for (String line : text.split("\n")) {
            line = visibleLine(line);
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            return line.split("\t", -1).length >= 6;
        }
        return false;
    }

    private static boolean looksLikeCookieHeader(String text) {
        if (text.contains("\t") || !text.contains("=")) {
            return false;
        }
        if (text.contains(";")) {
            return true;
        }
        boolean hasValue = false;
        for (String line : text.split("\n")) {
            line = line.trim();
            if (!line.isEmpty() && !line.startsWith("#") && line.contains("=")) {
                hasValue = true;
            }
        }
        return hasValue;
    }

    private static ParsedCookies fromCookieHeader(String text) throws CookieAuthException {
        Map<String, CookieEntry> cookies = new LinkedHashMap<>();
        String domain = "login.live.com";
        for (String segment : text.split("[;\\n]")) {
            segment = segment.trim();
            if (segment.isEmpty()) {
                continue;
            }
            int eq = segment.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String name = segment.substring(0, eq).trim();
            String value = segment.substring(eq + 1).trim();
            if (name.isEmpty()) {
                continue;
            }
            cookies.put(domain + '\0' + name, new CookieEntry(domain, "/", true, name, value));
        }
        return validateAuthCookies(cookies);
    }

    private static ParsedCookies validateAuthCookies(Map<String, CookieEntry> cookies) throws CookieAuthException {
        if (cookies.isEmpty()) {
            throw new CookieAuthException("Cookie file is empty.", "ias.error.cookie.invalid");
        }
        boolean hasAuth = false;
        for (CookieEntry entry : cookies.values()) {
            if (isAuthCookie(entry.name())) {
                hasAuth = true;
                break;
            }
        }
        String embedded = extractEmbeddedRefresh(cookies);
        if (!hasAuth && (embedded == null || embedded.trim().isEmpty())) {
            throw new CookieAuthException("Cookie file is missing Microsoft session cookies (__Host-MSAAUTHP / __Host-MSAAUTH / MSPAuth).", "ias.error.cookie.invalid");
        }
        return embedded == null || embedded.trim().isEmpty()
                ? new ParsedCookies(cookies)
                : new ParsedCookies(cookies, embedded);
    }

    private static boolean isAuthCookie(String name) {
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        return "__host-msaauthp".equals(lower) || "__host-msaauth".equals(lower)
                || "msaauthp".equals(lower) || "msaauth".equals(lower)
                || "mspauth".equals(lower) || "mspprof".equals(lower) || "wlssid".equals(lower);
    }

    private static String extractEmbeddedRefresh(Map<String, CookieEntry> cookies) {
        for (CookieEntry entry : cookies.values()) {
            String value = entry.value();
            if (value == null || value.trim().isEmpty()) {
                continue;
            }
            int mc = indexOfTokenPrefix(value);
            if (mc < 0) {
                continue;
            }
            int end = mc;
            while (end < value.length()) {
                char c = value.charAt(end);
                if (c == '\n' || c == '\r' || c == ' ' || c == '\t') {
                    break;
                }
                end++;
            }
            String token = value.substring(mc, end);
            if (looksLikeRefreshToken(token)) {
                return token;
            }
        }
        return null;
    }

    private static int indexOfTokenPrefix(String value) {
        int mc = value.indexOf(MSA_TOKEN_PREFIX);
        if (mc >= 0) {
            return mc;
        }
        int m = value.indexOf("M.");
        if (m >= 0) {
            return m;
        }
        return value.indexOf("0.");
    }

    private static boolean looksLikeLocalts(String text) {
        for (String line : text.split("\n")) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.contains("Localts")) {
                return true;
            }
            if (looksLikeLocaltsRefreshToken(line)) {
                return true;
            }
            if (line.contains("\t")) {
                return false;
            }
            int sep = line.indexOf(':');
            if (sep > 0 && looksLikeLocaltsRefreshToken(line.substring(sep + 1).trim())) {
                return true;
            }
            if (line.contains("=")) {
                continue;
            }
        }
        return false;
    }

    private static ParsedCookies fromLocalts(String text) throws CookieAuthException {
        String token = extractLocaltsToken(text);
        if (token == null || token.trim().isEmpty()) {
            throw new CookieAuthException("Localts input is missing a valid MSA session token (M.C... or username:M.C...).", "ias.error.cookie.invalid");
        }
        return new ParsedCookies(Collections.<String, CookieEntry>emptyMap(), token);
    }

    private static String extractLocaltsToken(String text) {
        for (String line : text.split("\n")) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#") || line.contains("Localts")) {
                continue;
            }
            int sep = line.indexOf(':');
            if (sep > 0) {
                String value = line.substring(sep + 1).trim();
                if (looksLikeLocaltsRefreshToken(value)) {
                    return value;
                }
            }
            int eq = line.indexOf('=');
            if (eq > 0) {
                String value = line.substring(eq + 1).trim();
                if (looksLikeLocaltsRefreshToken(value)) {
                    return value;
                }
            }
        }
        int mc = text.indexOf(MSA_TOKEN_PREFIX);
        if (mc < 0) {
            return null;
        }
        int end = mc;
        while (end < text.length()) {
            char c = text.charAt(end);
            if (c == '\n' || c == '\r' || c == ' ' || c == '\t') {
                break;
            }
            end++;
        }
        return text.substring(mc, end);
    }

    private static boolean looksLikeLocaltsRefreshToken(String value) {
        return value.startsWith(MSA_TOKEN_PREFIX);
    }

    private static boolean looksLikeRefreshToken(String value) {
        if (value.startsWith(MSA_TOKEN_PREFIX) || value.startsWith("M.") || value.startsWith("0.")) {
            return value.length() > 40;
        }
        return value.length() >= 80 && value.matches("[A-Za-z0-9._\\-+=/*!$]+");
    }

    private static ParsedCookies fromNetscape(String text) throws CookieAuthException {
        Map<String, CookieEntry> cookies = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            line = visibleLine(line);
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\t", -1);
            if (parts.length < 6) {
                continue;
            }
            String domain = parts[0];
            String cookiePath = parts[2];
            boolean secure = "TRUE".equalsIgnoreCase(parts[3]);
            String name = parts[5];
            String value = parts.length == 6 ? "" : String.join("\t", Arrays.copyOfRange(parts, 6, parts.length));
            cookies.put(domain + '\0' + name, new CookieEntry(domain, cookiePath, secure, name, value));
        }
        return validateAuthCookies(cookies);
    }

    public static final class ParsedCookies {
        private final Map<String, CookieEntry> cookies;
        private final String refreshToken;

        public ParsedCookies(Map<String, CookieEntry> cookies) {
            this(cookies, "");
        }

        public ParsedCookies(Map<String, CookieEntry> cookies, String refreshToken) {
            this.cookies = cookies;
            this.refreshToken = refreshToken == null ? "" : refreshToken;
        }

        public Map<String, CookieEntry> cookies() {
            return cookies;
        }

        public String refreshToken() {
            return refreshToken;
        }

        public String toCookieHeader() {
            List<CookieEntry> ordered = new ArrayList<>(this.cookies.values());
            Collections.sort(ordered, new Comparator<CookieEntry>() {
                @Override
                public int compare(CookieEntry c1, CookieEntry c2) {
                    return Integer.compare(priority(c1.domain()), priority(c2.domain()));
                }

                private int priority(String domain) {
                    String lower = domain.toLowerCase();
                    if (lower.contains("login.live.com")) return 0;
                    if (lower.contains("live.com")) return 1;
                    return 2;
                }
            });

            StringBuilder header = new StringBuilder();
            for (CookieEntry entry : ordered) {
                if (header.length() > 0) {
                    header.append("; ");
                }
                header.append(entry.pair());
            }
            return header.toString();
        }

        public String toSisuCookieHeader() throws CookieAuthException {
            Map<String, CookieEntry> byName = new LinkedHashMap<>();
            for (CookieEntry entry : cookies.values()) {
                if (!appliesToSisuHost(entry.domain())) {
                    continue;
                }
                if (!byName.containsKey(entry.name())) {
                    byName.put(entry.name(), entry);
                }
            }
            if (byName.isEmpty()) {
                throw new CookieAuthException("Cookie file has no login.live.com cookies for SISU auth.", "ias.error.cookie.invalid");
            }
            StringBuilder header = new StringBuilder();
            for (CookieEntry entry : byName.values()) {
                if (header.length() > 0) {
                    header.append("; ");
                }
                header.append(entry.pair());
            }
            return header.toString();
        }

        private static boolean appliesToSisuHost(String cookieDomain) {
            if (cookieDomain == null) {
                return false;
            }
            String domain = cookieDomain.toLowerCase().trim();
            if (domain.startsWith(".")) {
                domain = domain.substring(1);
            }
            // Allow-list: exact host + its real parent. The old
            // host.endsWith("." + domain) also matched TLDs like "com".
            return "login.live.com".equals(domain) || "live.com".equals(domain);
        }
    }
}
