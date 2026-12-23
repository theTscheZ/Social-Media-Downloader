package at.aaron.socialdownloader;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class PostLinks {
    private static final Pattern INSTAGRAM = Pattern.compile("^/(?:p|reels?|tv)/([A-Za-z0-9_-]+)/?$");
    private static final Pattern X = Pattern.compile("^/(?:[A-Za-z0-9_]+/status|i/(?:web/)?status)/([0-9]+)(?:/(?:photo|video)/[0-9]+)?/?$");
    private static final Pattern TIKTOK = Pattern.compile("^/@[A-Za-z0-9_.-]+/(?:video|photo)/([0-9]+)/?$");
    private static final Pattern YOUTUBE_PATH = Pattern.compile("^/(?:shorts|live|embed)/([A-Za-z0-9_-]{11})/?$");
    private static final Pattern YOUTUBE_SHORT_LINK = Pattern.compile("^/([A-Za-z0-9_-]{11})/?$");
    private static final Pattern YOUTUBE_VIDEO = Pattern.compile("^[A-Za-z0-9_-]{11}$");

    private PostLinks() {}

    static String key(String source) {
        if (source == null) return "";
        String raw = source.trim();
        URI uri;
        try {
            uri = URI.create(raw);
        } catch (IllegalArgumentException ex) {
            return raw;
        }
        String host = uri.getHost(), path = uri.getRawPath();
        if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null || path == null)
            return raw;
        // Exact links not recognized as posts retain their path and complete query.
        int fragment = raw.indexOf('#');
        String exact = fragment < 0 ? raw : raw.substring(0, fragment);
        if (uri.getRawUserInfo() != null || (uri.getPort() != -1 && uri.getPort() != 443))
            return exact;
        switch (host.toLowerCase(Locale.ROOT)) {
            case "instagram.com", "www.instagram.com", "m.instagram.com":
                return matchOrExact("ig:", INSTAGRAM, path, exact);
            case "x.com", "www.x.com", "m.x.com", "mobile.x.com",
                 "twitter.com", "www.twitter.com", "m.twitter.com", "mobile.twitter.com":
                return matchOrExact("x:", X, path, exact);
            case "tiktok.com", "www.tiktok.com", "m.tiktok.com":
                return matchOrExact("tiktok:", TIKTOK, path, exact);
            case "youtu.be", "www.youtu.be":
                return matchOrExact("yt:", YOUTUBE_SHORT_LINK, path, exact);
            case "youtube.com", "www.youtube.com", "m.youtube.com":
                if (path.equals("/watch") || path.equals("/watch/")) {
                    String id = watchId(uri.getRawQuery());
                    return id == null ? exact : "yt:" + id;
                }
                if (path.startsWith("/shorts/") || path.startsWith("/live/") || path.startsWith("/embed/"))
                    return matchOrExact("yt:", YOUTUBE_PATH, path, exact);
                return exact;
            default:
                return exact;
        }
    }

    private static String matchOrExact(String prefix, Pattern pattern, String path, String exact) {
        Matcher match = pattern.matcher(path);
        return match.matches() ? prefix + match.group(1) : exact;
    }

    private static String watchId(String query) {
        if (query == null) return null;
        String id = null;
        for (String part : query.split("&", -1)) {
            if (part.equals("v")) return null;
            if (!part.startsWith("v=")) continue;
            String value = part.substring(2);
            if (!YOUTUBE_VIDEO.matcher(value).matches() || (id != null && !id.equals(value))) return null;
            id = value;
        }
        return id;
    }
}
