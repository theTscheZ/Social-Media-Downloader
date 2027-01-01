package at.aaron.socialdownloader;

import org.json.*;
import org.jsoup.Jsoup;
import org.junit.Test;
import static org.junit.Assert.*;

public class InstagramCarouselTest {
    private static final String SOURCE="https://www.instagram.com/p/ABC/";
    private static String img(String filename) { return "https://s1.cdninstagram.com/"+filename; }
    private static JSONObject c(String name,int w,int h) throws JSONException {
        return new JSONObject().put("url",img(name)).put("width",w).put("height",h);
    }
    private static JSONObject photo(String id,String name) throws JSONException {
        return new JSONObject().put("id",id).put("media_type",1)
            .put("original_width",1080).put("original_height",1350)
            .put("image_versions2",new JSONObject().put("candidates",new JSONArray()
                .put(c(name+"-small.jpg",320,400)).put(c(name+"-square.jpg",1080,1080))
                .put(c("c0.128.1080.1080/"+name+".jpg",1080,1080))
                .put(c(name+".jpg?token=verified",1080,1350))));
    }
    @Test public void fullAlbumWithMixedMediaAndNoPostThumbnailLeak() throws Exception {
        JSONObject video=new JSONObject().put("id","2").put("media_type",2)
            .put("video_versions",new JSONArray().put(c("clip.mp4",1080,1350)));
        JSONObject root=new JSONObject().put("code","ABC").put("media_type",8).put("carousel_media_count",3)
            .put("carousel_media",new JSONArray().put(photo("1","first")).put(video).put(photo("3","last")));
        JSONObject payload=new JSONObject().put("items",new JSONArray().put(photo("unrelated","wrong")).put(root));
        var list=InstagramMedia.structured(payload,SOURCE,"Post",true);
        assertEquals(3,list.size());
        assertEquals(img("first.jpg?token=verified"),list.get(0).direct());
        assertEquals("video",list.get(1).kind());
        assertEquals("",list.get(1).direct()); // authenticated yt-dlp picks best video format
        assertEquals(2,list.get(1).index());
        assertEquals(img("last.jpg?token=verified"),list.get(2).direct());
        assertEquals(3,list.get(2).index());
        assertTrue(list.get(2).instagramSession());
        root.put("carousel_media_count",4);
        assertTrue(InstagramMedia.structured(payload,SOURCE,"Post",true).isEmpty());
    }
    @Test public void authenticatesMixedAlbumWithDashOnlyVideoWithoutPoster() throws Exception {
        JSONObject root=new JSONObject().put("code","ABC").put("media_type",8)
            .put("carousel_media",new JSONArray().put(photo("1","first"))
                .put(new JSONObject().put("id","2").put("media_type",2)));
        var list=InstagramMedia.structured(root,SOURCE,"Post",true);
        assertEquals(2,list.size());
        assertEquals("video",list.get(1).kind());
        assertEquals("",list.get(1).preview());
        assertEquals("",list.get(1).direct());
        assertEquals(2,list.get(1).index());
        assertTrue(InstagramMedia.structured(root,SOURCE,"Post",false).isEmpty());
    }
    @Test public void parsesGraphSidecarAndIgnoresUnrelatedPosts() throws Exception {
        JSONObject p1=new JSONObject().put("shortcode","child1").put("display_url",img("a.jpg"))
            .put("dimensions",new JSONObject().put("width",1200).put("height",900));
        JSONObject p2=new JSONObject().put("shortcode","child2").put("display_url",img("b.jpg"));
        JSONObject root=new JSONObject().put("shortcode","ABC").put("__typename","GraphSidecar")
            .put("edge_sidecar_to_children",new JSONObject().put("edges",new JSONArray()
                .put(new JSONObject().put("node",p1)).put(new JSONObject().put("node",p2))));
        var document=Jsoup.parse("<meta property='og:image' content='"+img("preview.jpg")+"'>"
            +"<script type='application/json' data-sjs>"+new JSONObject().put("data",root)+"</script>");
        var list=InstagramMedia.html(document,SOURCE,false);
        assertEquals(2,list.size());
        assertEquals(img("a.jpg"),list.get(0).direct());
        assertEquals(img("b.jpg"),list.get(1).direct());
        assertTrue(InstagramMedia.html(document,"https://www.instagram.com/p/WRONG/",false).isEmpty());
        assertTrue(InstagramMedia.html(Jsoup.parse("<meta property='og:image' content='"+img("preview.jpg")+"'>"),SOURCE,false).isEmpty());
    }
    @Test public void repeatedMediaInTwoSlidesKeepsBothPositions() throws Exception {
        JSONObject repeated=photo("1","same");
        JSONObject root=new JSONObject().put("code","ABC").put("media_type",8)
            .put("carousel_media_count",2).put("carousel_media",new JSONArray().put(repeated).put(repeated));
        var list=InstagramMedia.structured(root,SOURCE,"Post",true);
        assertEquals(2,list.size());
        assertEquals(1,list.get(0).index());assertEquals(2,list.get(1).index());
    }
    @Test public void rejectsCroppedOnlyAndUsesBestUncroppedCandidate() throws Exception {
        JSONObject p=photo("1","portrait");
        assertEquals(img("portrait.jpg?token=verified"),InstagramMedia.image(p));
        p.put("image_versions2",new JSONObject().put("candidates",new JSONArray().put(c("c0.128.1080.1080/photo.jpg",1080,1080))));
        assertEquals("",InstagramMedia.image(p));
        assertEquals("",InstagramMedia.image(new JSONObject().put("thumbnail",img("preview.jpg"))));
        assertEquals("",InstagramMedia.image(new JSONObject().put("thumbnails",new JSONArray().put(c("tiny.jpg",320,400)))));
    }
}
