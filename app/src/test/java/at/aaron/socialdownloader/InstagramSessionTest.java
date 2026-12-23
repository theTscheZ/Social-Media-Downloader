package at.aaron.socialdownloader;

import org.junit.Test;
import static org.junit.Assert.*;

public class InstagramSessionTest {
    @Test public void acceptsOnlyRecognizedPermalinkPaths() {
        assertEquals("https://www.instagram.com/reel/abcd_123/",
            InstagramSession.post("https://instagram.com/reel/abcd_123/?igsh=share-token#ignored"));
        assertEquals("https://www.instagram.com/p/ABC-123",
            InstagramSession.post("https://www.instagram.com/p/ABC-123"));
        assertEquals("",InstagramSession.post("https://www.instagram.com/accounts/login/"));
        assertEquals("",InstagramSession.post("https://www.instagram.com/p/abc/other"));
    }
    @Test public void rejectsHostLookalikesAndNonHttps() {
        assertFalse(InstagramSession.webPage("https://www.instagram.com.example.org/p/abc"));
        assertFalse(InstagramSession.webPage("https://www.instagram.com@other.example/p/abc"));
        assertFalse(InstagramSession.webPage("https://other.example@www.instagram.com/p/abc"));
        assertFalse(InstagramSession.webPage("http://www.instagram.com/p/abc"));
        assertFalse(InstagramSession.webPage("https://i.instagram.com/p/abc"));
        assertFalse(InstagramSession.webPage("https://www.instagram.com:9999/p/abc"));
    }
    @Test public void retriesLoginAndEmptyMediaButNotActualBlocks() {
        assertTrue(InstagramSession.loginRequired(new Exception("Login required")));
        assertTrue(InstagramSession.loginRequired(new Exception("HTTP Error 401")));
        assertFalse(InstagramSession.loginRequired(new Exception("HTTP Error 403")));
        assertFalse(InstagramSession.loginRequired(new Exception("HTTP Error 429: Login required")));
        assertTrue(InstagramSession.loginRequired(new Exception("Only available for registered users")));
        assertTrue(InstagramSession.retryWithAccount(new Exception("Instagram sent an empty media response")));
        assertTrue(InstagramSession.retryWithAccount(new Exception("Keine herunterladbaren Medien gefunden.")));
        assertFalse(InstagramSession.retryWithAccount(new Exception("HTTP Error 429: empty media response")));
        assertFalse(InstagramSession.retryWithAccount(new Exception("HTTP Error 403")));
        assertFalse(InstagramSession.loginRequired(new Exception("Login required; CAPTCHA")));
    }
}
