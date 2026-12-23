package at.aaron.socialdownloader;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PreviewMetadataTest {
    @Test public void keepsThumbnailAcrossPersistedHistory() throws Exception {
        var item=new Engine.Item("Titel","https://youtu.be/AbC123deF45","","video",2,"1080p")
            .withPreview("https://i.ytimg.com/vi/AbC123deF45/hqdefault.jpg");
        assertEquals(item,Engine.Item.from(item.json()));
        assertEquals(item.preview(),item.usingInstagramSession().preview());
    }
    @Test public void readsHistoryFromBeforeThePreviewUpdate() throws Exception {
        var legacy=new JSONObject().put("title","Bild").put("source","https://example.com/post")
            .put("direct","https://example.com/image.jpg").put("kind","image");
        assertEquals("https://example.com/image.jpg",Engine.Item.from(legacy).preview());
        assertEquals("",Engine.Item.from(new JSONObject().put("kind","video")).preview());
    }
    @Test public void choosesModerateHttpsThumbnail() throws Exception {
        var media=new JSONObject().put("thumbnail","https://example.com/fallback.jpg")
            .put("thumbnails",new JSONArray()
                .put(new JSONObject().put("url","https://example.com/small.jpg").put("width",240))
                .put(new JSONObject().put("url","https://example.com/big.jpg").put("width",1920))
                .put(new JSONObject().put("url","http://example.com/unsafe.jpg").put("width",640))
                .put(new JSONObject().put("url","https://example.com/best.jpg").put("width",600)));
        assertEquals("https://example.com/best.jpg",Engine.previewUrl(media));
    }
}
