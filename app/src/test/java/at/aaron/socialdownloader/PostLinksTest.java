package at.aaron.socialdownloader;

import org.junit.Test;
import static org.junit.Assert.*;

public class PostLinksTest {
    @Test public void groupsInstagramPermalinksByCaseSensitiveShortcode() {
        assertEquals(PostLinks.key("https://www.instagram.com/p/ABC_123/?igsh=share"),
            PostLinks.key("https://instagram.com/reel/ABC_123#watch"));
        assertNotEquals(PostLinks.key("https://instagram.com/p/ABC_123"),
            PostLinks.key("https://instagram.com/p/abc_123"));
    }

    @Test public void groupsXAndTwitterByStatusId() {
        assertEquals(PostLinks.key("https://x.com/aaron/status/123456789/photo/2?s=20"),
            PostLinks.key("https://mobile.twitter.com/i/web/status/123456789"));
        assertNotEquals(PostLinks.key("https://x.com/aaron/status/123456789"),
            PostLinks.key("https://x.com/aaron/status/123456788"));
    }

    @Test public void groupsYouTubeVariantsByVideoButNotAmbiguousWatchUrls() {
        String watch = PostLinks.key("https://www.youtube.com/watch?list=abc&v=12345678abc&t=4");
        assertEquals(watch, PostLinks.key("https://youtu.be/12345678abc?si=share"));
        assertEquals(watch, PostLinks.key("https://m.youtube.com/shorts/12345678abc"));
        String ambiguous = "https://www.youtube.com/watch?v=12345678abc&v=12345678def";
        assertEquals(ambiguous, PostLinks.key(ambiguous));
        assertNotEquals(watch, PostLinks.key("https://youtu.be/12345678def"));
    }

    @Test public void groupsLongTikTokVariantsWithoutGuessingShortRedirects() {
        assertEquals(PostLinks.key("https://www.tiktok.com/@a/video/7123456789012345678?_r=1"),
            PostLinks.key("https://m.tiktok.com/@b/video/7123456789012345678/"));
        String shortLink = "https://vm.tiktok.com/Zabc/";
        assertEquals(shortLink, PostLinks.key(shortLink));
        assertNotEquals(PostLinks.key("https://vm.tiktok.com/Zdef/"), PostLinks.key(shortLink));
    }

    @Test public void preservesQueriesOnUnknownUrlsAndRejectsHostLookalikes() {
        String raw = "https://files.example/media.png?token=abc&version=one";
        assertEquals(raw, PostLinks.key(raw + "#fragment"));
        assertNotEquals(PostLinks.key(raw), PostLinks.key(raw.replace("version=one", "version=two")));
        String lookalike = "https://instagram.com.example/p/ABC/?igsh=abc";
        assertEquals(lookalike, PostLinks.key(lookalike));
        String nonstandardPort = "https://instagram.com:8443/p/ABC/?igsh=abc";
        assertEquals(nonstandardPort, PostLinks.key(nonstandardPort));
    }
}
