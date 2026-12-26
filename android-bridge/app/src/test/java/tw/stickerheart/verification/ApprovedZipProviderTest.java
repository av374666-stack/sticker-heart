package tw.stickerheart.verification;
import org.junit.Test;
import java.io.File;
import java.nio.file.Files;
import static org.junit.Assert.*;
public class ApprovedZipProviderTest {
    @Test public void onlyFreshApprovedNamesAreReadable() throws Exception {
        File dir=Files.createTempDirectory("approved-test").toFile();
        File valid=new File(dir,"0123456789abcdef0123456789abcdef-1-LINE_1-24.zip");
        File invalid=new File(dir,"unapproved.zip");
        try {
            assertTrue(valid.createNewFile()); assertTrue(invalid.createNewFile());
            long now=System.currentTimeMillis();
            assertTrue(valid.setLastModified(now));
            assertTrue(ApprovedZipProvider.active(valid,now));
            assertFalse(ApprovedZipProvider.active(valid,now+ApprovedZipProvider.TTL_MS));
            assertFalse(ApprovedZipProvider.active(valid,now-1));
            assertFalse(ApprovedZipProvider.active(invalid,now));
            assertFalse(ApprovedZipProvider.active(dir,now));
        } finally { valid.delete(); invalid.delete(); dir.delete(); }
    }
}
