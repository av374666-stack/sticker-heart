package tw.stickerheart.verification;

import java.io.IOException;

/** Known pending series only. Name and validated count bind a selection, not an official receipt. */
final class PendingSaleBatch {
    private PendingSaleBatch() {}
    static String label(String name, int count) throws IOException {
        if ("LINE_2.zip".equals(name) && count == 16) return "LINE_2-Religion-16";
        if ("LINE_3.zip".equals(name) && count == 8) return "LINE_3-Daily-8";
        if ("LINE_4.zip".equals(name) && count == 40) return "LINE_4-Deity1-40";
        if ("LINE_5.zip".equals(name) && count == 24) return "LINE_5-Deity2-24";
        throw new IOException("Not a pending series or count mismatch");
    }
}
