package at.aaron.socialdownloader;

import android.content.Context;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.ffmpeg.FFmpeg;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.function.*;

final class Engine {
    static boolean initialized;
    // The pinned FFmpeg AAR still contains 4 KiB-aligned inner codec libraries.
    static boolean canMux() {
        return android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE) <= 4096;
    }
    record Item(String title, String source, String direct, String kind, int index, String detail,
                boolean instagramSession, String preview) {
        Item(String title,String source,String direct,String kind,int index,String detail) {
            this(title,source,direct,kind,index,detail,false,"image".equals(kind)?direct:"");
        }
        Item usingInstagramSession() { return new Item(title,source,direct,kind,index,detail,true,preview); }
        Item withPreview(String url) {
            return new Item(title,source,direct,kind,index,detail,instagramSession,url);
        }
        JSONObject json() throws JSONException {
            return new JSONObject().put("title",title).put("source",source).put("direct",direct)
                .put("kind",kind).put("index",index).put("detail",detail).put("instagramSession",instagramSession)
                .put("preview",preview);
        }
        static Item from(JSONObject o) {
            String direct=o.optString("direct"),kind=o.optString("kind");
            return new Item(o.optString("title"),o.optString("source"),direct,kind,o.optInt("index"),
                o.optString("detail"),o.optBoolean("instagramSession"),o.optString("preview","image".equals(kind)?direct:""));
        }
    }

    static synchronized void init(Context c) throws Exception {
        if (initialized) return;
        InstagramSession.cleanStale(c);
        YoutubeDL.getInstance().init(c);
        if(canMux()) FFmpeg.getInstance().init(c);
        initialized = true;
    }

    static YoutubeDLRequest request(String url) {
        return new YoutubeDLRequest(url).addOption("--ignore-config").addOption("--no-playlist")
            .addOption("--socket-timeout","15").addOption("--no-colors")
            .addOption("--abort-on-unavailable-fragments").addOption("--retries","2").addOption("--fragment-retries","2");
    }

    static List<Item> inspect(Context c, String url,boolean authenticated) throws Exception {
        if(authenticated) {
            url=InstagramSession.post(url);
            if(url.isEmpty())throw new IOException("Kein gültiger Instagram-Beitrag.");
        }
        String kind = Links.kind(url);
        if (!kind.isEmpty()) return Collections.singletonList(new Item(label(url),url,url,kind,0,"Originaldatei"));
        List<Item> structured = Collections.emptyList();
        String host = URI.create(url).getHost().toLowerCase(Locale.ROOT);
        boolean instagram=!InstagramSession.post(url).isEmpty();
        if(instagram) {
            url=InstagramSession.post(url);
            // Authenticated product metadata includes photos that the public video extractor can omit.
            try {
                structured=authenticated?instagramProduct(url):photos(url,false);
                if(structured.stream().anyMatch(x->"image".equals(x.kind())))return structured;
                structured=Collections.emptyList(); // video-only posts retain the best-format extractor
            } catch(Exception e) {
                if(InstagramSession.blocked(e)||InstagramSession.loginRequired(e))throw e;
            }
            if(!authenticated && URI.create(url).getPath().startsWith("/p/") && InstagramSession.usable())
                return inspect(c,url,true);
        }
        if (!authenticated && !instagram && (host.equals("tiktok.com") || host.endsWith(".tiktok.com") || host.equals("x.com") || host.equals("twitter.com") || host.endsWith(".twitter.com"))) {
            try { structured = photos(url); } catch (Exception ignored) {}
            if (structured.size() > 1 || (!structured.isEmpty() && host.endsWith("tiktok.com"))) return structured;
        }
        Exception extractionError = null;
        try {
            init(c);
            var q = request(url).addOption("--dump-single-json").addOption("--skip-download")
                .addOption("--playlist-end","50");
            if(instagram)q.addOption("--ignore-no-formats-error");
            JSONObject o;
            try(InstagramSession session=InstagramSession.open(c,url,authenticated)) {
                if(session.cookieFile!=null)q.addOption("--cookies",session.cookieFile.getAbsolutePath());
                o=new JSONObject(YoutubeDL.getInstance().execute(q,null,null).getOut());
            }
            ArrayList<Item> choices = new ArrayList<>();
            String postPreview=previewUrl(o);
            JSONArray entries = o.optJSONArray("entries");
            if (entries == null) addMedia(choices,o,url,0,instagram);
            else for (int i=0;i<entries.length();i++) {
                JSONObject entry = entries.optJSONObject(i);
                if (entry != null) addMedia(choices, entry, url, entry.optInt("playlist_index", i+1),instagram);
            }
            for(int i=0;i<choices.size();i++) {
                Item item=choices.get(i);
                if(item.preview().isEmpty() && !postPreview.isEmpty())item=item.withPreview(postPreview);
                if(authenticated)item=item.usingInstagramSession();
                choices.set(i,item);
            }
            if (!choices.isEmpty()) {
                // Incomplete yt-dlp playlist: retry the authorized post metadata, never silently keep just a subset.
                if(instagram && entries!=null && (!authenticated || choices.size()!=entries.length()))
                    throw new IOException("Keine herunterladbaren Medien: Instagram-Alben unvollständig.");
                return choices;
            }
        } catch (Exception e) { extractionError = e; }
        if (structured.isEmpty() && (!authenticated || (extractionError==null ||
            InstagramSession.retryWithAccount(extractionError) && !InstagramSession.loginRequired(extractionError)))) {
            try { structured = photos(url,authenticated); } catch (Exception ignored) {}
        }
        if (!structured.isEmpty() && (!instagram || structured.stream().anyMatch(x->"image".equals(x.kind())))) return structured;
        if (extractionError != null) throw extractionError;
        throw new IOException("Keine herunterladbaren Medien gefunden.");
    }

    private static void addMedia(List<Item> list, JSONObject o, String source, int index,boolean instagram) {
        if (o.optBoolean("has_drm") || o.optString("availability").equals("private")) return;
        String link = o.optString("url");
        String kind = "video";
        if (Links.isHttps(link)) {
            String t = Links.kind(link);
            if ("image".equals(t) && !instagram) {
                list.add(new Item(o.optString("title","Bild"),source,link,t,0,"Originaldatei"));
                return;
            }
        }
        JSONArray formats = o.optJSONArray("formats");
        if(instagram && (formats==null || formats.length()==0) &&
            (!Links.isHttps(link) || !Arrays.asList("video","audio").contains(Links.kind(link)))) {
            String image=instagramPhoto(o,source);
            if(!image.isEmpty())list.add(new Item(o.optString("title","Bild"),source,image,"image",index,"Originaldatei"));
            return;
        }
        int height = 0;
        if (formats != null) for(int i=0;i<formats.length();i++) {
            JSONObject f = formats.optJSONObject(i);
            if(f!=null) height = Math.max(height,f.optInt("height"));
        }
        if("audio".equals(Links.isHttps(link)?Links.kind(link):"") || "none".equals(o.optString("vcodec")))
            kind="audio";
        list.add(new Item(o.optString("title","Medium"),source,"",kind,index,
            height > 0 ? "Bis " + height + "p verfügbar" : "Beste verfügbare Qualität").withPreview(previewUrl(o)));
    }

    static String previewUrl(JSONObject media) {
        String fallback=media.optString("thumbnail");
        JSONArray thumbnails=media.optJSONArray("thumbnails");
        String best=Links.isHttps(fallback)?fallback:"";
        if(thumbnails==null)return best;
        long bestScore=Long.MAX_VALUE;
        for(int i=0;i<thumbnails.length();i++) {
            JSONObject t=thumbnails.optJSONObject(i);
            if(t==null)continue;
            String candidate=t.optString("url");
            if(!Links.isHttps(candidate))continue;
            int w=t.optInt("width",0);
            if(w<=0)continue;
            // Prefer a thumbnail around 640 pixels, without downloading a full-size poster.
            long score=Math.abs((long)w-640)+(w<320?1000:0);
            if(score<bestScore){bestScore=score;best=candidate;}
        }
        return best;
    }

    static String instagramPhoto(JSONObject media,String source) {
        String post=InstagramSession.post(source);
        if(post.isEmpty() || !URI.create(post).getPath().startsWith("/p/") ||
            media.optDouble("duration",0)>0 || media.optBoolean("has_drm"))return "";
        if(InstagramMedia.video(media))return "";
        return InstagramMedia.image(media);
    }

    private static boolean instagramImageUrl(String url) {
        return InstagramMedia.cdn(url,"image");
    }

    private static List<Item> instagramProduct(String source) throws Exception {
        String cookies=InstagramSession.webCookieHeader(source);
        if(cookies.isEmpty())return Collections.emptyList();
        String api="https://www.instagram.com/api/v1/media/"+InstagramMedia.numericId(source)+"/info/";
        var r=Jsoup.connect(api).ignoreContentType(true).ignoreHttpErrors(true).followRedirects(false)
            .timeout(12000).maxBodySize(8_000_000)
            .userAgent("Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/130.0.0.0 Mobile Safari/537.36")
            .header("Cookie",cookies).header("Referer",source)
            .header("Origin","https://www.instagram.com").header("X-IG-App-ID","936619743392459")
            .header("X-ASBD-ID","359341").header("X-IG-WWW-Claim","0").execute();
        if(r.statusCode()==429)throw new IOException("HTTP error 429");
        if(r.statusCode()!=200)return Collections.emptyList();
        JSONObject body=new JSONObject(r.body());
        String message=body.optString("message");
        if(message.equals("challenge_required")||message.equals("checkpoint_required")||message.contains("rate limit"))
            throw new IOException(message);
        return InstagramMedia.structured(body,source,"Instagram",true);
    }

    static String label(String url) {
        String p = URI.create(url).getPath();
        String name = p.substring(p.lastIndexOf('/')+1);
        return name.trim().isEmpty() ? "Medium" : name;
    }

    private static List<Item> photos(String source) throws Exception {return photos(source,false);}
    private static List<Item> photos(String source, boolean authenticated) throws Exception {
        var request=Jsoup.connect(source).timeout(8500).maxBodySize(8_000_000)
            .followRedirects(false).ignoreHttpErrors(true).userAgent("MediaDownloader/0.1");
        if(authenticated) {
            String cookies=InstagramSession.webCookieHeader(source);
            if(cookies.isEmpty())return Collections.emptyList();
            request.header("Cookie",cookies);
        }
        var response=request.execute();
        if(!InstagramSession.post(source).isEmpty() && response.statusCode()==429)throw new IOException("HTTP error 429");
        if(response.statusCode()!=200)return Collections.emptyList();
        Document d=response.parse();
        if(authenticated) {
            String page=InstagramSession.post(d.select("link[rel=canonical]").attr("href"));
            if(page.isEmpty())page=InstagramSession.post(d.select("meta[property=og:url]").attr("content"));
            if(!source.replaceFirst("/$","").equals(page.replaceFirst("/$","")))return Collections.emptyList();
        }
        if(!InstagramSession.post(source).isEmpty())
            return InstagramMedia.html(d,source,authenticated);
        Element tiktok=d.getElementById("__UNIVERSAL_DATA_FOR_REHYDRATION__");
        if(tiktok!=null && URI.create(source).getHost().endsWith("tiktok.com")) {
            try {
                JSONObject raw=new JSONObject(tiktok.data());
                JSONObject item=walk(raw,"__DEFAULT_SCOPE__","webapp.video-detail","itemInfo","itemStruct");
                JSONObject photo=walk(item,"imagePost");
                JSONArray images=photo==null?null:photo.optJSONArray("images");
                if(images!=null) {
                    var slides=new LinkedHashMap<String,Item>();
                    for(int i=0;i<images.length();i++){
                        JSONObject image=walk(images.optJSONObject(i),"imageURL");
                        JSONArray urls=image==null?null:image.optJSONArray("urlList");
                        if(urls==null) continue;
                        for(int k=0;k<urls.length();k++) {
                            String url=urls.optString(k);
                            if(Links.isHttps(url)){
                                addPhoto(slides,item.optString("desc","TikTok-Fotos"),source,url);
                                break;
                            }
                        }
                    }
                    if(!slides.isEmpty())return new ArrayList<>(slides.values());
                }
            } catch(JSONException ignored) {}
        }
        if (!d.select("meta[property=og:video],meta[property=og:video:url]").isEmpty()) return Collections.emptyList();
        String path=URI.create(source).getPath();
        if(path.contains("/reel/") || path.contains("/video/") || path.equals("/watch") ||
            URI.create(source).getHost().endsWith("youtu.be"))return Collections.emptyList();
        String title = d.select("meta[property=og:title]").attr("content");
        if (title.trim().isEmpty()) title = "Bild";
        LinkedHashMap<String,Item> items = new LinkedHashMap<>();
        for (Element script : d.select("script[type=application/ld+json]")) {
            String value = script.data().trim();
            if (!value.startsWith("{")) continue;
            try {
                JSONObject root = new JSONObject(value);
                if ("ImageObject".equals(root.optString("@type"))) addPhoto(items,title,source,root.optString("contentUrl"));
                Object obj = root.opt("image");
                if (obj instanceof JSONArray a) {
                    for(int i=0;i<a.length();i++) {
                        Object entry = a.opt(i);
                        if (entry instanceof String s) addPhoto(items,title,source,s);
                        else if(entry instanceof JSONObject image) addPhoto(items,title,source,image.optString("contentUrl",image.optString("url")));
                    }
                } else if(obj instanceof String s) addPhoto(items,title,source,s);
            } catch(JSONException ignored) {}
        }
        if (items.isEmpty() && !authenticated) {
            for(Element e:d.select("meta[property=og:image:secure_url],meta[property=og:image]"))
                addPhoto(items,title,source,e.attr("content"));
        }
        if(authenticated)items.entrySet().removeIf(x->!instagramImageUrl(x.getKey()));
        return new ArrayList<>(items.values());
    }
    private static JSONObject walk(JSONObject root,String... keys) {
        for(String k:keys) {
            if(root==null)return null;
            root=root.optJSONObject(k);
        }
        return root;
    }

    private static void addPhoto(Map<String,Item> items,String title,String source,String url) {
        if (Links.isHttps(url) && items.size()<50)
            items.putIfAbsent(url,new Item(title,source,url,"image",0,"Bild aus dem Beitrag"));
    }

    static File download(Context c, Item item, boolean audio, File dir, String id,
                         BooleanSupplier stop, IntConsumer progress) throws Exception {
        if (!Links.acceptsAudio(item.kind,audio))
            throw new IOException("Bilder und GIFs haben keine Tonspur.");
        if (!item.direct.isEmpty() && (!audio || "audio".equals(item.kind))) {
            return direct(item,dir,stop,progress);
        }
        init(c);
        if(stop.getAsBoolean()) throw new InterruptedIOException();
        String url = item.direct.isEmpty() ? item.source : item.direct;
        var q = request(url).addOption("--continue")
            .addOption("-o",new File(dir,"%(title).110B.%(ext)s").getAbsolutePath())
            .addOption("--no-mtime").addOption("--no-write-thumbnail");
        if (item.index>0)
            q.addOption("--yes-playlist").addOption("--playlist-items",String.valueOf(item.index));
        if (audio) {
            if(canMux()) q.addOption("-f","bestaudio/best").addOption("-x");
            else q.addOption("-f","bestaudio");
        } else q.addOption("-f",canMux()?"bv*+ba/b":"best");
        try(InstagramSession session=InstagramSession.open(c,url,item.instagramSession && item.direct.isEmpty())) {
            if(session.cookieFile!=null)q.addOption("--cookies",session.cookieFile.getAbsolutePath());
            YoutubeDL.getInstance().execute(q,id,(p,eta,line) -> {
                if(p>=0) progress.accept(Math.min(99,Math.round(p)));
                return kotlin.Unit.INSTANCE;
            });
        }
        if(stop.getAsBoolean()) throw new InterruptedIOException();
        File[] files=dir.listFiles(f -> f.isFile() && f.length()>0 && !f.getName().endsWith(".part") && !f.getName().endsWith(".ytdl"));
        if(files==null || files.length!=1) throw new IOException("Kein eindeutiges fertiges Medium gefunden.");
        return files[0];
    }

    private static File direct(Item item,File dir,BooleanSupplier stop,IntConsumer progress) throws Exception {
        String name=label(item.direct).replaceAll("[^\\p{L}\\p{N}._ -]", "_");
        if(name.length()>130) name=name.substring(0,100)+name.substring(name.length()-24);
        if(name.trim().isEmpty() || name.equals(".") || name.equals("..")) name="Bild";
        File done=new File(dir,name);
        if(done.isFile() && done.length()>0) return done;
        File temp=new File(dir,name+".part");
        long old=temp.length();
        HttpURLConnection conn=null;
        String url=item.direct;
        try {
            for(int i=0;i<5;i++) {
                if(!Links.isHttps(url)) throw new IOException("Ungültiges Weiterleitungsziel.");
                conn=(HttpURLConnection)new URL(url).openConnection();
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(9000);
                conn.setInstanceFollowRedirects(false);
                conn.setRequestProperty("Accept-Encoding","identity");
                if(!InstagramSession.post(item.source).isEmpty() && InstagramMedia.cdn(url,item.kind))
                    conn.setRequestProperty("Referer","https://www.instagram.com/");
                if(old>0) conn.setRequestProperty("Range","bytes="+old+"-");
                int http=conn.getResponseCode();
                if(http==200 || http==206) break;
                String next=conn.getHeaderField("Location");
                conn.disconnect();
                conn=null;
                if(http<300 || http>=400 || next==null) throw new IOException("Quelle antwortet mit HTTP "+http+".");
                url=URI.create(url).resolve(next).toString();
            }
            if(conn==null) throw new IOException("Zu viele Weiterleitungen.");
            boolean append=conn.getResponseCode()==206;
            if(append && !String.valueOf(conn.getHeaderField("Content-Range")).startsWith("bytes "+old+"-"))
                throw new IOException("Quelle lieferte einen falschen Dateibereich.");
            String mime=String.valueOf(conn.getContentType()).toLowerCase(Locale.ROOT);
            if(mime.startsWith("text/") || mime.contains("json") || mime.contains("xml"))
                throw new IOException("Die Quelle hat keine Mediendatei geliefert.");
            long current=append?old:0, length=conn.getContentLengthLong(), total=length>=0?current+length:-1;
            try(InputStream in=conn.getInputStream(); OutputStream out=new FileOutputStream(temp,append)) {
                byte[] buf=new byte[65536];
                while(!stop.getAsBoolean()) {
                    int n=in.read(buf);
                    if(n<0) break;
                    out.write(buf,0,n);
                    current+=n;
                    if(total>0) progress.accept((int)Math.min(99,current*100.0/total));
                }
            }
            if(stop.getAsBoolean()) throw new InterruptedIOException();
            if(current==0 || (total>=0 && total!=current)) throw new IOException("Download unvollständig.");
            if(!temp.renameTo(done)) throw new IOException("Datei konnte nicht gespeichert werden.");
            return done;
        } finally { if(conn!=null) conn.disconnect(); }
    }
}
