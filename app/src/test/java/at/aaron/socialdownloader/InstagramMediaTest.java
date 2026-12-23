package at.aaron.socialdownloader;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class InstagramMediaTest {
    @Test public void selectsLargestInstagramImageOnPhotoPost() throws Exception {
        var media=new JSONObject().put("thumbnails",new JSONArray()
            .put(new JSONObject().put("url","https://s1.cdninstagram.com/small.jpg").put("width",150).put("height",150))
            .put(new JSONObject().put("url","https://s1.cdninstagram.com/photo.jpg?token=example").put("width",1080).put("height",1080))
            .put(new JSONObject().put("url","https://s1.cdninstagram.com.example.org/fake.jpg").put("width",4096).put("height",4096)));
        assertEquals("https://s1.cdninstagram.com/photo.jpg?token=example",
            Engine.instagramPhoto(media,"https://www.instagram.com/p/ABC/"));
        assertEquals("",Engine.instagramPhoto(media,"https://www.instagram.com/reel/ABC/"));
        media.put("duration",2.0);
        assertEquals("",Engine.instagramPhoto(media,"https://www.instagram.com/p/ABC/"));
    }
}
