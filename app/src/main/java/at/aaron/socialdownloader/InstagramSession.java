package at.aaron.socialdownloader;

import android.content.Context;
import android.webkit.CookieManager;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

final class InstagramSession implements Closeable {
    static final String LOGIN = "https://www.instagram.com/accounts/login/";
    private static final String WEB = "www.instagram.com";
    private static final String API = "i.instagram.com";
    private static final List<String> AUTH = Arrays.asList("sessionid", "csrftoken", "ds_user_id");
    final File cookieFile;

    private InstagramSession(File cookieFile) { this.cookieFile=cookieFile; }

    static boolean webPage(String url) {
        if (url==null || !Links.isHttps(url)) return false;
        String host=URI.create(url).getHost();
        return WEB.equalsIgnoreCase(host) || "instagram.com".equalsIgnoreCase(host);
    }
    static String post(String url) {
        if (!webPage(url)) return "";
        String path=URI.create(url).getRawPath();
        if (!path.matches("/(?:p|reels?|tv)/[A-Za-z0-9_-]+/?")) return "";
        return "https://"+WEB+path;
    }
    private static String jarRows(String host,String cookies) {
        if(cookies==null) return "";
        StringBuilder rows=new StringBuilder();
        for(String cookie:cookies.split(";")) {
            int p=cookie.indexOf('=');
            if(p<0)continue;
            String name=cookie.substring(0,p).trim(),value=cookie.substring(p+1).trim();
            if(AUTH.contains(name) && value.matches("[A-Za-z0-9._:%=+/-]+"))
                rows.append(host).append("\tFALSE\t/\tTRUE\t0\t").append(name).append('\t').append(value).append('\n');
        }
        return rows.toString();
    }
    static boolean loginRequired(Exception error) {
        String m=String.valueOf(error.getMessage()).toLowerCase(java.util.Locale.ROOT);
        if(m.contains("429") || m.contains("rate-limit") || m.contains("captcha") || m.contains("drm") || m.contains("private"))
            return false;
        return m.contains("login required") || m.contains("you need to log in") || m.contains("log in to") ||
            m.contains("login is required") || m.contains("authentication required") || m.contains("http error 401");
    }
    static boolean usable() {
        return jarRows(WEB,CookieManager.getInstance().getCookie("https://"+WEB+"/")).contains("\tsessionid\t");
    }
    static InstagramSession open(Context c,String url,boolean authenticated) throws IOException {
        if(!authenticated)return new InstagramSession(null);
        if(post(url).isEmpty())throw new IOException("Keine gültige Instagram-Anmeldung für diesen Beitrag.");
        CookieManager cm=CookieManager.getInstance();
        String web=jarRows(WEB,cm.getCookie("https://"+WEB+"/"));
        if(!web.contains("\tsessionid\t"))throw new IOException("Bei Instagram anmelden und erneut versuchen.");
        String api=jarRows(API,cm.getCookie("https://"+API+"/"));
        File f=File.createTempFile("ig-session-",".txt",c.getCacheDir());
        try {
            try(var out=new FileOutputStream(f)) {
                out.write(("# Netscape HTTP Cookie File\n"+web+api).getBytes(StandardCharsets.UTF_8));
            }
            return new InstagramSession(f);
        } catch(IOException | RuntimeException e) {
            f.delete();
            throw e;
        }
    }
    static void cleanStale(Context c) {
        File[] files=c.getCacheDir().listFiles((dir,name)->name.startsWith("ig-session-") && name.endsWith(".txt"));
        if(files!=null)for(File file:files)file.delete();
    }
    @Override public void close() {
        if(cookieFile!=null)cookieFile.delete();
    }
}
