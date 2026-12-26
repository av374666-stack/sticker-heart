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
        // Test the new durable source snapshot without depending on external
        // URI grants or retaining the short-lived exported approved cache.
        java.util.List<File> inputs=new java.util.ArrayList<>();
        java.util.List<String> names=new java.util.ArrayList<>(), hashes=new java.util.ArrayList<>();
        for(int i=2;i<=5;i++){
            File f=new File(c.getCacheDir(),"ci-vault-"+i);byte[] bytes=(FIXTURE+i).getBytes(StandardCharsets.UTF_8);
            try(FileOutputStream out=new FileOutputStream(f)){out.write(bytes);}
            StringBuilder hex=new StringBuilder();
            for(byte b:java.security.MessageDigest.getInstance("SHA-256").digest(bytes))hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
            inputs.add(f);names.add("LINE_"+i+".zip");hashes.add(hex.toString());
        }
        LocalSourceVault vault=new LocalSourceVault(new File(c.getNoBackupFilesDir(),"ci-source-vault"));
        assertTrue(vault.save(inputs,names,hashes));assertEquals(4,vault.ready().size());
        for(File f:inputs)assertTrue(f.delete());
        // Full-count screen evidence must preserve the upload ambiguity bit,
        // survive the same-signature update, and never act as a review receipt.
        SaleCheckpoint checkpoint=new SaleCheckpoint(c);
        assertFalse(checkpoint.observeFullUploadScreen(0));
        assertTrue(checkpoint.beforeFileRequest(0));
        assertTrue(checkpoint.observeFullUploadScreen(0));
        assertTrue(checkpoint.uploadedScreen(0));
        assertTrue(checkpoint.uncertain(0));
        assertFalse(checkpoint.observed(0));
        assertFalse(checkpoint.beforeFileRequest(0));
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
        LocalSourceVault vault=new LocalSourceVault(new File(c.getNoBackupFilesDir(),"ci-source-vault"));
        assertTrue(vault.hasRecord());assertEquals(4,vault.ready().size());
        for(int i=0;i<4;i++){
            LocalSourceVault.Entry e=vault.ready().get(i);
            assertEquals("LINE_"+(i+2)+".zip",e.name);
            byte[] expectedBytes=(FIXTURE+(i+2)).getBytes(StandardCharsets.UTF_8);
            byte[] got=new byte[expectedBytes.length];
            try(FileInputStream in=new FileInputStream(e.file)){
                int n=0;while(n<got.length){int read=in.read(got,n,got.length-n);assertTrue(read>0);n+=read;}assertEquals(-1,in.read());
            }
            assertArrayEquals(expectedBytes,got);
        }
        SaleCheckpoint checkpoint=new SaleCheckpoint(c);
        assertTrue(checkpoint.uploadedScreen(0));
        assertTrue(checkpoint.uncertain(0));
        assertFalse(checkpoint.observed(0));
        assertFalse(checkpoint.beforeFileRequest(0));
        assertTrue(checkpoint.ownerVerifiedNoUpload(0));
        assertFalse(checkpoint.uploadedScreen(0));
        assertFalse(checkpoint.uncertain(0));
        vault.clear();assertTrue(vault.ready().isEmpty());
        assertTrue(new PendingSourceStore(c).ready().isEmpty());
    }
}
