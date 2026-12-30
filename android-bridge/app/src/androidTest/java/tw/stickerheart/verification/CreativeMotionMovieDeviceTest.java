package tw.stickerheart.verification;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
@RunWith(AndroidJUnit4.class)
public final class CreativeMotionMovieDeviceTest {
    @Test public void actualTwoTrackMovieFromPrivateVoiceAndFrames()throws Exception{
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        File folder=new File(context.getCacheDir(),"motion-movie-test-"+UUID.randomUUID());assertTrue(folder.mkdirs());
        File wav=new File(folder,"original.wav");List<Bitmap> frames=new ArrayList<>();
        try{
            try(CreativeVoiceWav writer=new CreativeVoiceWav(wav)){short[] samples=new short[CreativeVoiceWav.RATE];for(int i=0;i<samples.length;i++)samples[i]=(short)(i%20<10?1000:-1000);writer.write(samples,samples.length);writer.finish();}
            String original=CreativeStaticPack.digest(wav);byte[] pcm;try(FileInputStream in=new FileInputStream(wav)){pcm=CreativeMotionMovie.voice(in,wav.length());}
            assertEquals(64000,pcm.length);assertEquals(0,pcm[pcm.length-1]);
            for(int i=0;i<5;i++){Bitmap b=Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888);b.eraseColor(Color.rgb(i*40,100,180));frames.add(b);}
            File movie=CreativeMotionMovie.build(frames,pcm,folder);assertTrue(movie.length()>0);assertEquals(movie,CreativeMotionMovie.exact(folder,movie.getName()));assertEquals(original,CreativeStaticPack.digest(wav));
            MediaMetadataRetriever reader=new MediaMetadataRetriever();
            try{reader.setDataSource(movie.getAbsolutePath());Bitmap first=reader.getFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST);assertNotNull(first);try{assertEquals(320,first.getWidth());}finally{first.recycle();}}finally{reader.release();}
            try{CreativeMotionMovie.voice(new ByteArrayInputStream(new byte[44]),44);fail("invalid WAV accepted");}catch(IOException expected){}
        }finally{for(Bitmap b:frames)b.recycle();File[] list=folder.listFiles();if(list!=null)for(File f:list)f.delete();folder.delete();}
    }
}
