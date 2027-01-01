package at.aaron.socialdownloader;

import org.json.*;
import org.jsoup.nodes.*;
import java.math.BigInteger;
import java.net.URI;
import java.util.*;

/** Only reads media belonging to the requested post, never unrelated page images. */
final class InstagramMedia {
    private static final String ALPHABET="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
    static String shortcode(String source) {
        String post=InstagramSession.post(source);
        if(post.isEmpty())return "";
        return URI.create(post).getPath().split("/")[2];
    }
    static String numericId(String source) {
        BigInteger number=BigInteger.ZERO;
        for(char ch:shortcode(source).toCharArray())number=number.shiftLeft(6).add(BigInteger.valueOf(ALPHABET.indexOf(ch)));
        return number.toString();
    }
    static boolean cdn(String url,String kind) {
        if(!Links.isHttps(url)||!kind.equals(Links.kind(url)))return false;
        String host=URI.create(url).getHost().toLowerCase(Locale.ROOT);
        return host.endsWith(".cdninstagram.com")||host.endsWith(".fbcdn.net");
    }
    static boolean cropped(String url) {
        String s=url.toLowerCase(Locale.ROOT);
        return s.matches(".*(?:[/_-]c[0-9]+\\.[0-9]+\\.[0-9]+\\.[0-9]+(?:[./_?&-]|$)|[?&](?:crop|cropping)=|[/_-]crop(?:[/_?&.-]|$)|[/_-]square(?:[/_?&.-]|$)).*");
    }
    private record Candidate(String url,int width,int height,int priority) {}
    private static void candidates(List<Candidate> all,JSONArray list,int priority,String kind) {
        if(list==null)return;
        for(int i=0;i<list.length();i++) {
            JSONObject v=list.optJSONObject(i);
            if(v==null)continue;
            String url=v.optString("url",v.optString("src"));
            if(cdn(url,kind))all.add(new Candidate(url,v.optInt("width",v.optInt("config_width")),v.optInt("height",v.optInt("config_height")),priority));
        }
    }
    private static void candidate(List<Candidate> all,String url,int w,int h,int priority,String kind) {
        if(cdn(url,kind))all.add(new Candidate(url,w,h,priority));
    }
    private static String best(List<Candidate> all,int w,int h) {
        boolean ratio=w>0&&h>0;
        Candidate winner=null;
        double best=-Double.MAX_VALUE;
        for(Candidate v:all) {
            if(cropped(v.url))continue; // a known crop is not an original image
            if(ratio && v.width>0 && v.height>0 && Math.abs(Math.log((double)v.width/v.height/((double)w/h)))>0.065)continue;
            long pixels=(long)Math.max(1,v.width)*Math.max(1,v.height);
            double score=Math.log(pixels)+v.priority*0.0001;
            if(score>best){best=score;winner=v;}
        }
        return winner==null?"":winner.url;
    }
    static String image(JSONObject media) {
        JSONObject dimensions=media.optJSONObject("dimensions");
        int w=media.optInt("original_width",media.optInt("width",dimensions==null?0:dimensions.optInt("width")));
        int h=media.optInt("original_height",media.optInt("height",dimensions==null?0:dimensions.optInt("height")));
        List<Candidate> all=new ArrayList<>();
        JSONObject versions=media.optJSONObject("image_versions2");
        if(versions!=null)candidates(all,versions.optJSONArray("candidates"),3,"image");
        candidates(all,media.optJSONArray("display_resources"),2,"image");
        candidate(all,media.optString("display_url"),w,h,3,"image");
        candidate(all,media.optString("display_src"),w,h,2,"image");
        candidate(all,media.optString("url"),w,h,2,"image");
        String bestOriginal=best(all,w,h);
        if(!bestOriginal.isEmpty())return bestOriginal;
        // Some authenticated extractor entries expose full-size media under thumbnails.
        // Do not download tiny or unmeasured thumbnails when that is all we found.
        candidates(all,media.optJSONArray("thumbnails"),1,"image");
        all.removeIf(v->v.priority!=1||v.width<=0||v.height<=0||Math.max(v.width,v.height)<720);
        return best(all,w,h);
    }
    static boolean video(JSONObject media) {
        return media.optBoolean("is_video")||media.optInt("media_type")==2||
            media.optString("__typename").endsWith("Video")||media.optDouble("duration",0)>0||
            media.optJSONArray("video_versions")!=null||!media.optString("video_url").isEmpty();
    }
    private static String videoUrl(JSONObject media) {
        var all=new ArrayList<Candidate>();
        candidates(all,media.optJSONArray("video_versions"),2,"video");
        JSONObject d=media.optJSONObject("dimensions");
        candidate(all,media.optString("video_url"),media.optInt("original_width",d==null?0:d.optInt("width")),media.optInt("original_height",d==null?0:d.optInt("height")),1,"video");
        return best(all,0,0);
    }
    private static boolean belongs(JSONObject media,String code,String pk) {
        return code.equals(media.optString("code"))||code.equals(media.optString("shortcode"))||
            pk.equals(media.optString("pk").split("_")[0])||pk.equals(media.optString("id").split("_")[0]);
    }
    static List<Engine.Item> structured(Object raw,String source,String title,boolean session) {
        String code=shortcode(source);
        if(code.isEmpty())return Collections.emptyList();
        return find(raw,source,title,session,code,numericId(source),0);
    }
    private static List<Engine.Item> find(Object raw,String source,String title,boolean session,String code,String pk,int depth) {
        if(depth>100)return Collections.emptyList();
        List<Engine.Item> best=Collections.emptyList();
        if(raw instanceof JSONObject obj) {
            if(belongs(obj,code,pk))best=fromPost(obj,source,title,session);
            for(Iterator<String> it=obj.keys();it.hasNext();) {
                var found=find(obj.opt(it.next()),source,title,session,code,pk,depth+1);
                if(found.size()>best.size())best=found;
            }
        } else if(raw instanceof JSONArray array) {
            for(int i=0;i<array.length();i++) {
                var found=find(array.opt(i),source,title,session,code,pk,depth+1);
                if(found.size()>best.size())best=found;
            }
        }
        return best;
    }
    private static List<Engine.Item> fromPost(JSONObject obj,String source,String title,boolean session) {
        JSONArray carousel=obj.optJSONArray("carousel_media");
        boolean edge=false;
        JSONObject sidecar=obj.optJSONObject("edge_sidecar_to_children");
        if(carousel==null && sidecar!=null){carousel=sidecar.optJSONArray("edges");edge=true;}
        boolean isCarousel=obj.optInt("media_type")==8||obj.optString("__typename").endsWith("Sidecar")||sidecar!=null||carousel!=null;
        if(isCarousel && (carousel==null||carousel.length()==0||obj.optInt("carousel_media_count",carousel.length())!=carousel.length()))return Collections.emptyList();
        if(carousel==null)carousel=new JSONArray().put(obj);
        ArrayList<Engine.Item> out=new ArrayList<>();
        for(int i=0;i<carousel.length();i++) {
            JSONObject v=carousel.optJSONObject(i);
            if(edge && v!=null)v=v.optJSONObject("node");
            if(v==null||v.optBoolean("has_drm"))return Collections.emptyList();
            boolean video=video(v);
            String url=video?videoUrl(v):image(v);
            if(url.isEmpty() && !(session && video))return Collections.emptyList(); // authenticated videos use yt-dlp, including DASH-only video
            Engine.Item item=new Engine.Item(title,source,video && session?"":url,video?"video":"image",i+1,video?"Beste verfügbare Qualität":"Originaldatei",session,video?image(v):url);
            out.add(item);
        }
        return out;
    }
    static List<Engine.Item> html(Document doc,String source,boolean session) {
        String title=doc.select("meta[property=og:title]").attr("content");
        if(title.isEmpty())title="Instagram";
        List<Engine.Item> best=Collections.emptyList();
        for(Element script:doc.select("script[data-sjs],script[type=application/json],script[type=application/ld+json]")) {
            String data=script.data().trim();
            if(data.isEmpty())continue;
            try {
                List<Engine.Item> found=structured(new JSONTokener(data).nextValue(),source,title,session);
                if(found.size()>best.size())best=found;
            } catch(JSONException ignored){}
        }
        return best;
    }
}
