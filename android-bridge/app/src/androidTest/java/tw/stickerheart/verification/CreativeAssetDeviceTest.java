package tw.stickerheart.verification;

import android.content.Context;
import android.graphics.*;
import android.media.MediaPlayer;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.nio.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class CreativeAssetDeviceTest {
    static byte[] wavFixture(){
        // A synthetic one-second PCM silence fixture, never a user recording.
        int rate=8000,bytes=rate*2;
        ByteBuffer b=ByteBuffer.allocate(44+bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.put(new byte[]{'R','I','F','F'}).putInt(36+bytes).put(new byte[]{'W','A','V','E'});
        b.put(new byte[]{'f','m','t',' '}).putInt(16).putShort((short)1).putShort((short)1)
            .putInt(rate).putInt(rate*2).putShort((short)2).putShort((short)16);
        b.put(new byte[]{'d','a','t','a'}).putInt(bytes);
        return b.array();
    }
    static byte[] read(CreativeAssetStore store,CreativeAssetStore.Asset asset) throws IOException {
        try(FileInputStream in=store.openVerified(asset);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toByteArray();
        }
    }
    private File fixtureDirectory() {
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        return new File(c.getNoBackupFilesDir(),"ci-creative-assets-"+UUID.randomUUID());
    }
    private void cleanup(File dir){File[] all=dir.listFiles();if(all!=null)for(File f:all)f.delete();dir.delete();}
    @Test public void originalImageAudioDedupReopenPreviewAndRemove() throws Exception {
        File dir=fixtureDirectory();CreativeAssetStore store=new CreativeAssetStore(dir);
        Bitmap bitmap=Bitmap.createBitmap(60,40,Bitmap.Config.ARGB_8888);bitmap.eraseColor(Color.RED);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,bytes));bitmap.recycle();
        byte[] png=bytes.toByteArray(),wav=wavFixture();
        try{
            CreativeAssetStore.Asset image=store.importOriginal(CreativeAssetStore.Kind.IMAGE,new ByteArrayInputStream(png),CreativeMedia::validateImage);
            CreativeAssetStore.Asset sound=store.importOriginal(CreativeAssetStore.Kind.AUDIO,new ByteArrayInputStream(wav),CreativeMedia::validateAudio);
            assertEquals(image.name(),store.importOriginal(CreativeAssetStore.Kind.IMAGE,new ByteArrayInputStream(png),CreativeMedia::validateImage).name());
            CreativeAssetStore reopened=new CreativeAssetStore(dir);assertEquals(2,reopened.list().size());
            assertArrayEquals(png,read(reopened,image));assertArrayEquals(wav,read(reopened,sound));
            try(FileInputStream in=reopened.openVerified(image)){Bitmap preview=LocalCreativeOcr.decode(in);assertEquals(60,preview.getWidth());assertEquals(Color.RED,preview.getPixel(10,10));preview.recycle();}
            try(FileInputStream in=reopened.openVerified(sound)){
                MediaPlayer player=CreativeMedia.prepareAudio(in);
                try{assertTrue(player.getDuration()>=900);player.start();assertTrue(player.isPlaying());player.stop();}
                finally{player.release();}
            }
            reopened.remove(image);assertEquals(1,reopened.list().size());assertArrayEquals(wav,read(reopened,sound));
            assertFalse(new File(dir,image.name()).exists());
            assertEquals(0,dir.listFiles((d,name)->name.endsWith(".tmp")).length);
        }finally{cleanup(dir);}
    }
    @Test public void failedCopyInvalidMediaLimitAndTamperNeverReplaceOthers() throws Exception {
        File dir=fixtureDirectory();CreativeAssetStore store=new CreativeAssetStore(dir);
        byte[] wav=wavFixture();
        try{
            CreativeAssetStore.Asset sound=store.importOriginal(CreativeAssetStore.Kind.AUDIO,new ByteArrayInputStream(wav),CreativeMedia::validateAudio);
            try{store.importOriginal(CreativeAssetStore.Kind.IMAGE,new ByteArrayInputStream(new byte[]{1,2,3}),CreativeMedia::validateImage);fail("invalid picture");}catch(IOException expected){}
            try{store.importOriginal(CreativeAssetStore.Kind.AUDIO,new ByteArrayInputStream(new byte[]{1,2,3}),CreativeMedia::validateAudio);fail("invalid audio");}catch(IOException expected){}
            InputStream broken=new InputStream(){int calls=0;@Override public int read() throws IOException{if(calls++==0)return 42;throw new IOException("interrupted");}};
            try{store.importOriginal(CreativeAssetStore.Kind.IMAGE,broken,CreativeMedia::validateImage);fail("interrupted source");}catch(IOException expected){}
            InputStream huge=new InputStream(){long left=CreativeAssetStore.IMAGE_LIMIT+1L;public int read(){if(left--<=0)return -1;return 42;}@Override public int read(byte[] b,int off,int len){if(left<=0)return -1;int n=(int)Math.min(left,len);Arrays.fill(b,off,off+n,(byte)42);left-=n;return n;}};
            try{store.importOriginal(CreativeAssetStore.Kind.IMAGE,huge,CreativeMedia::validateImage);fail("oversize file");}catch(IOException expected){}
            assertEquals(1,store.list().size());assertArrayEquals(wav,read(store,sound));assertEquals(0,dir.listFiles((d,n)->n.endsWith(".tmp")).length);
            // An on-disk corruption must not be silently overwritten by a repeated import.
            try(RandomAccessFile damaged=new RandomAccessFile(new File(dir,sound.name()),"rw")){damaged.seek(50);damaged.write(9);}
            try{read(store,sound);fail("tampered source");}catch(IOException expected){}
            try{store.importOriginal(CreativeAssetStore.Kind.AUDIO,new ByteArrayInputStream(wav),CreativeMedia::validateAudio);fail("overwritten damaged copy");}catch(IOException expected){}
            assertEquals(1,store.list().size());assertEquals(0,dir.listFiles((d,n)->n.endsWith(".tmp")).length);
        }finally{cleanup(dir);}
    }
}
