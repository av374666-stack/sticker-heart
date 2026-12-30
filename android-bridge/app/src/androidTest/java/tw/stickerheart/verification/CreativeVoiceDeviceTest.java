package tw.stickerheart.verification;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class CreativeVoiceDeviceTest {
    private Context context(){return InstrumentationRegistry.getInstrumentation().getTargetContext();}
    private File root(){return new File(context().getCacheDir(),"voice-test-"+UUID.randomUUID());}
    private static byte[] bytes(File file)throws IOException{try(FileInputStream in=new FileInputStream(file)){return read(in);}}
    private static byte[] read(InputStream in)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toByteArray();}
    private static Button find(View v,String text){
        if(v instanceof Button&&text.contentEquals(((Button)v).getText()))return (Button)v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){Button b=find(g.getChildAt(i),text);if(b!=null)return b;}}return null;
    }
    @Test public void denialAndLosslessWav()throws Exception{
        File root=root();assertTrue(root.mkdirs());
        CreativeVoiceCapture capture=new CreativeVoiceCapture(new File(root,"pending"));
        assertEquals(PackageManager.PERMISSION_DENIED,context().checkSelfPermission(Manifest.permission.RECORD_AUDIO));
        try{capture.capture(context(),new CreativeVoiceCapture.Session());fail("permission bypass");}catch(IOException expected){}
        assertFalse(capture.hasPending());
        File wav=new File(root,"sample.wav");short[] samples=new short[CreativeVoiceWav.MIN_SAMPLES];
        samples[0]=(short)0x8123;samples[1]=(short)0x5678;
        try(CreativeVoiceWav writer=new CreativeVoiceWav(wav)){
            writer.write(samples,samples.length);assertEquals(CreativeVoiceWav.MAX_SAMPLES-samples.length,writer.remaining());
            try{writer.write(samples,samples.length+1);fail("invalid count");}catch(IOException expected){}
            writer.finish();
        }
        byte[] data=bytes(wav);assertEquals(44+samples.length*2,data.length);
        assertEquals("RIFF",new String(data,0,4,"US-ASCII"));assertEquals("WAVE",new String(data,8,4,"US-ASCII"));
        assertEquals(0x23,data[44]&255);assertEquals(0x81,data[45]&255);assertEquals(0x78,data[46]&255);assertEquals(0x56,data[47]&255);
        CreativeMedia.validateAudio(wav);
        try(CreativeVoiceWav writer=new CreativeVoiceWav(new File(root,"short.wav"))){try{writer.finish();fail("empty");}catch(IOException expected){}}
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Activity screen=inst.startActivitySync(new Intent(context(),CreativeRecordActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{inst.runOnMainSync(()->{View view=screen.findViewById(android.R.id.content);
            assertNotNull(find(view,"開始錄音"));assertNotNull(find(view,"停止錄音"));assertNotNull(find(view,"預聽原音"));assertNotNull(find(view,"保存至創作案件"));
            assertFalse(find(view,"停止錄音").isEnabled());
        });}finally{inst.runOnMainSync(screen::finish);}
    }
    @Test public void realMicCaptureAndExplicitCaseSave()throws Exception{
        assertEquals(PackageManager.PERMISSION_GRANTED,context().checkSelfPermission(Manifest.permission.RECORD_AUDIO));
        File root=root();assertTrue(root.mkdirs());File dir=new File(root,"pending");
        CreativeVoiceCapture capture=new CreativeVoiceCapture(dir);
        CreativeAssetStore store=new CreativeAssetStore(new File(root,"case"));
        CreativeVoiceCapture.Session cancelled=new CreativeVoiceCapture.Session();cancelled.requestStop();
        try{capture.capture(context(),cancelled);fail("cancelled capture");}catch(IOException expected){}
        assertFalse(capture.hasPending());
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Activity screen=inst.startActivitySync(new Intent(context(),CreativeRecordActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        CreativeVoiceCapture.Session session=new CreativeVoiceCapture.Session();
        ExecutorService worker=Executors.newSingleThreadExecutor();
        try{
            Future<?> result=worker.submit(()->{capture.capture(context(),session);return null;});
            for(int i=0;i<120&&!session.started()&&!result.isDone();i++)SystemClock.sleep(50);
            assertTrue("AudioRecord must actually start",session.started());
            SystemClock.sleep(1500);session.requestStop();result.get(15,TimeUnit.SECONDS);
            assertTrue(capture.hasPending());assertTrue(store.list().isEmpty());
            byte[] original=bytes(new File(dir,"pending.wav"));assertTrue(original.length>=44+CreativeVoiceWav.MIN_SAMPLES*2);
            assertFalse(new File(dir,"recording.part").exists());
            try{capture.capture(context(),new CreativeVoiceCapture.Session());fail("must not overwrite pending");}catch(IOException expected){}
            assertArrayEquals(original,bytes(new File(dir,"pending.wav")));
            MediaPlayer player=capture.preview();try{assertTrue(player.getDuration()>0);}finally{player.release();}
            CreativeAssetStore.Asset asset=capture.save(store);assertEquals(CreativeAssetStore.Kind.AUDIO,asset.kind);
            try(FileInputStream in=store.openVerified(asset)){assertArrayEquals(original,read(in));}
            assertFalse(capture.hasPending());assertEquals(1,store.list().size());
        }finally{session.requestStop();worker.shutdown();inst.runOnMainSync(screen::finish);}
    }
}
