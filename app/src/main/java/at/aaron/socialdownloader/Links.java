package at.aaron.socialdownloader;

import java.net.URI;
import java.util.Locale;
import java.util.regex.*;

final class Links {
    private static final Pattern LINK = Pattern.compile("https://[^\\s<>\\\"\\u0000-\\u001f]+", Pattern.CASE_INSENSITIVE);
    static String fromText(CharSequence text) {
        if (text == null) return "";
        Matcher m = LINK.matcher(text);
        while (m.find()) {
            String s = m.group().replaceFirst("[)\\]>,.;]+$", "");
            if (isHttps(s)) return s;
        }
        return "";
    }
    static boolean isHttps(String value) {
        try {
            URI u = URI.create(value);
            String h = u.getHost();
            return "https".equalsIgnoreCase(u.getScheme()) && u.getRawUserInfo() == null &&
                h != null && !h.contains(":") && h.contains(".") &&
                !h.toLowerCase(Locale.ROOT).endsWith(".local") &&
                (u.getPort() == -1 || u.getPort() == 443);
        } catch (RuntimeException e) { return false; }
    }
    static String kind(String s) {
        String p = URI.create(s).getPath().toLowerCase(Locale.ROOT);
        if (p.matches(".*\\.(jpe?g|png|gif|webp|avif|heic|bmp)")) return "image";
        if (p.matches(".*\\.(mp3|m4a|aac|ogg|opus|wav|flac)")) return "audio";
        if (p.matches(".*\\.(mp4|m4v|webm|mov|mkv)")) return "video";
        return "";
    }
    static boolean acceptsAudio(String kind, boolean audio) { return !audio || !"image".equals(kind); }
}
