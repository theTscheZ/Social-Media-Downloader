package at.aaron.socialdownloader;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClipboardLinksTest {
    @Test public void newClipboardLinkReplacesOldInput() {
        assertTrue(ClipboardLinks.shouldPaste("https://instagram.com/p/new/","https://instagram.com/p/old/"));
        assertTrue(ClipboardLinks.shouldPaste("https://example.com/image.jpg",""));
    }
    @Test public void unchangedOrInvalidClipboardDoesNotReplaceManualInput() {
        assertFalse(ClipboardLinks.shouldPaste("https://example.com/image.jpg","https://example.com/image.jpg"));
        assertFalse(ClipboardLinks.shouldPaste("","https://example.com/image.jpg"));
    }
}
