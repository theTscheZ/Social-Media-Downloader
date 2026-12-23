package at.aaron.socialdownloader;

import org.junit.Test;
import static org.junit.Assert.*;

public class LinksTest {
    @Test public void extractsUrlFromSharedPost() {
        assertEquals("https://x.com/a/status/123",Links.fromText("Cool! <https://x.com/a/status/123>"));
    }
    @Test public void rejectsCredentialedAndCleartextLinks() {
        assertEquals("",Links.fromText("https://me:password@x.com/post"));
        assertEquals("",Links.fromText("http://x.com/post"));
        assertEquals("",Links.fromText("https://localhost/post"));
    }
    @Test public void usesOriginalMediaSuffixDespiteCdnQuery() {
        assertEquals("image",Links.kind("https://example.net/sample.GIF?v=42"));
        assertEquals("audio",Links.kind("https://example.net/sample.opus"));
        assertEquals("video",Links.kind("https://example.net/sample.webm"));
        assertEquals("",Links.kind("https://youtube.com/watch?v=42"));
    }
    @Test public void imageAudioIsError() {
        assertFalse(Links.acceptsAudio("image",true));
        assertTrue(Links.acceptsAudio("image",false));
        assertTrue(Links.acceptsAudio("video",true));
    }
}
