package at.aaron.socialdownloader;

final class ClipboardLinks {
    private ClipboardLinks(){}
    static boolean shouldPaste(String latest,String last) {
        return !latest.isEmpty()&&!latest.equals(last);
    }
}
