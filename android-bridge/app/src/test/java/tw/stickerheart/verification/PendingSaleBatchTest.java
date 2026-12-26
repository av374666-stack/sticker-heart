package tw.stickerheart.verification;
import org.junit.Test;
import static org.junit.Assert.*;
public class PendingSaleBatchTest {
    @Test public void allPendingSeries() throws Exception {
        assertEquals("LINE_2-Religion-16", PendingSaleBatch.label("LINE_2.zip",16));
        assertEquals("LINE_3-Daily-8", PendingSaleBatch.label("LINE_3.zip",8));
        assertEquals("LINE_4-Deity1-40", PendingSaleBatch.label("LINE_4.zip",40));
        assertEquals("LINE_5-Deity2-24", PendingSaleBatch.label("LINE_5.zip",24));
    }
    @Test public void rejectsTrafficAndUnmatchedFiles() {
        for(String name:new String[]{"LINE_1.zip","military.zip","LINE_5.zip","../LINE_2.zip",null}) {
            try { PendingSaleBatch.label(name,16); fail("Accepted wrong series"); }
            catch(java.io.IOException expected) {}
        }
        try { PendingSaleBatch.label("LINE_1.zip",24); fail("Accepted submitted traffic"); }
        catch(java.io.IOException expected) {}
    }
}
