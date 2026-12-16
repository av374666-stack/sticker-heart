package tw.stickerheart.verification;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** External instrumentation only: not included in the distributable APK. */
@RunWith(AndroidJUnit4.class)
public class StableUpgradeTest {
    private Context target(){
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals(FormAssistPolicy.STABLE_PACKAGE,c.getPackageName());
        return c;
    }
    private static final String FIXTURE="synthetic upgrade fixture";
    @Test public void writeBeforeUpdate() throws Exception {
        Context c=target();
        try(FileOutputStream out=c.openFileOutput("ci-upgrade-marker",Context.MODE_PRIVATE)){
            out.write(FIXTURE.getBytes(StandardCharsets.UTF_8));
        }
        assertTrue(c.getSharedPreferences(PendingSourceStore.PREFS,Context.MODE_PRIVATE)
            .edit().putString("ci-upgrade-marker",FIXTURE).commit());
        // A valid-shaped reference without a real OS grant is not reusable.
        assertTrue(new PendingSourceStore(c).ready().isEmpty());
        try {new PendingSourceStore.Ref(Uri.parse("file:///unsafe"),"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");fail("file URI accepted");}
        catch(IllegalArgumentException expected){}
    }
    @Test public void readAfterUpdate() throws Exception {
        Context c=target();
        assertEquals(FIXTURE,c.getSharedPreferences(PendingSourceStore.PREFS,Context.MODE_PRIVATE)
            .getString("ci-upgrade-marker",null));
        byte[] expected=FIXTURE.getBytes(StandardCharsets.UTF_8);
        byte[] actual=new byte[expected.length];
        try(FileInputStream in=c.openFileInput("ci-upgrade-marker")){
            int n=0;while(n<actual.length){int read=in.read(actual,n,actual.length-n);assertTrue(read>0);n+=read;}
            assertEquals(-1,in.read());
        }
        assertArrayEquals(expected,actual);
        assertTrue(new PendingSourceStore(c).ready().isEmpty());
    }
}
