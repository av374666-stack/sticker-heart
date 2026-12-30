package tw.stickerheart.verification;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.SystemClock;
import android.view.*;
import android.widget.Button;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class CreativeInkDeviceTest {
    static byte[] fixture() throws IOException {
        return CreativeInkDocument.empty().append(new int[]{2000,5000,8000,5000}).append(new int[]{5000,2000,5000,8000}).encode();
    }
    @Test public void immutablePrivateInkReopenRasterAndBounds() throws Exception {
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        File dir=new File(c.getNoBackupFilesDir(),"ci-ink-"+UUID.randomUUID());
        CreativeAssetStore store=new CreativeAssetStore(dir);
        try{
            byte[] first=fixture();
            CreativeAssetStore.Asset a=store.importOriginal(CreativeAssetStore.Kind.INK,new ByteArrayInputStream(first),CreativeInkDocument::validateFile);
            CreativeInkDocument restored;
            try(FileInputStream in=new CreativeAssetStore(dir).openVerified(a)){restored=CreativeInkDocument.decode(in);}
            assertArrayEquals(first,restored.encode());assertEquals(2,restored.strokeCount());
            Bitmap image=CreativeInkRenderer.bitmap(restored);
            try{assertEquals(Color.WHITE,image.getPixel(100,100));assertEquals(Color.BLACK,image.getPixel(600,600));}
            finally{image.recycle();}
            CreativeInkDocument changed=restored.undo().append(new int[]{6000,6000});
            CreativeAssetStore.Asset b=store.importOriginal(CreativeAssetStore.Kind.INK,new ByteArrayInputStream(changed.encode()),CreativeInkDocument::validateFile);
            assertNotEquals(a.name(),b.name());assertEquals(2,store.list().size());assertArrayEquals(first,CreativeAssetDeviceTest.read(store,a));
            assertArrayEquals(changed.encode(),CreativeAssetDeviceTest.read(store,b));
            assertEquals(a.name(),store.importOriginal(CreativeAssetStore.Kind.INK,new ByteArrayInputStream(first),CreativeInkDocument::validateFile).name());
            byte[] truncated=Arrays.copyOf(first,first.length-1);
            try{store.importOriginal(CreativeAssetStore.Kind.INK,new ByteArrayInputStream(truncated),CreativeInkDocument::validateFile);fail("truncation accepted");}catch(IOException expected){}
            try{store.importOriginal(CreativeAssetStore.Kind.INK,new ByteArrayInputStream(CreativeInkDocument.empty().encode()),CreativeInkDocument::validateFile);fail("empty accepted");}catch(IOException expected){}
            try{restored.append(new int[]{-1,20});fail("coordinate accepted");}catch(IllegalArgumentException expected){}
            try{restored.append(new int[CreativeInkDocument.MAX_POINTS*2]);fail("overflow accepted");}catch(IllegalArgumentException expected){}
            assertEquals(2,restored.strokeCount());assertEquals(2,store.list().size());assertArrayEquals(first,CreativeAssetDeviceTest.read(store,a));
        }finally{File[] files=dir.listFiles();if(files!=null)for(File file:files)file.delete();dir.delete();}
    }
    @Test public void actualNativeTouchUndoCancelAndRestore() throws Exception {
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();Context c=inst.getTargetContext();
        Activity activity=inst.startActivitySync(new Intent(c,CreativeInkActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            inst.waitForIdleSync();
            inst.runOnMainSync(()->{
                View root=activity.findViewById(android.R.id.content);
                CreativeInkPad pad=pad(root);assertNotNull(pad);assertTrue(pad.isEnabled());assertTrue(pad.getWidth()>0&&pad.getHeight()>0);
                float side=Math.min(pad.getWidth(),pad.getHeight()),x=pad.getWidth()/2f,y=pad.getHeight()/2f;
                long t=SystemClock.uptimeMillis();
                touch(pad,t,t,MotionEvent.ACTION_DOWN,x-side/4,y);
                touch(pad,t,t+2,MotionEvent.ACTION_MOVE,x,y);
                touch(pad,t,t+4,MotionEvent.ACTION_UP,x+side/4,y);
                assertEquals(1,pad.snapshot().strokeCount());assertTrue(pad.snapshot().pointCount()>=3);
                assertTrue(button(root,"保存可編輯筆跡").isEnabled());
                CreativeInkDocument before=pad.snapshot();byte[] saved;
                try{saved=before.encode();}catch(IOException e){throw new AssertionError(e);}
                long u=t+10;touch(pad,u,u,MotionEvent.ACTION_DOWN,x,y);
                touch(pad,u,u+2,MotionEvent.ACTION_MOVE,x,y+side/4);
                touch(pad,u,u+4,MotionEvent.ACTION_CANCEL,x,y+side/4);
                try{assertArrayEquals(saved,pad.snapshot().encode());}catch(IOException e){throw new AssertionError(e);}
                assertTrue(button(root,"復原一筆").performClick());assertEquals(0,pad.snapshot().strokeCount());
                try{pad.load(CreativeInkDocument.decode(new ByteArrayInputStream(saved)));assertArrayEquals(saved,pad.snapshot().encode());}
                catch(IOException e){throw new AssertionError(e);}
                // Synthetic UI interaction only. No production asset or LINE draft is changed.
            });
        }finally{inst.runOnMainSync(activity::finish);}
    }
    private static void touch(CreativeInkPad pad,long down,long time,int action,float x,float y){
        MotionEvent e=MotionEvent.obtain(down,time,action,x,y,0);try{assertTrue(pad.dispatchTouchEvent(e));}finally{e.recycle();}
    }
    private static CreativeInkPad pad(View v){if(v instanceof CreativeInkPad)return (CreativeInkPad)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){CreativeInkPad r=pad(g.getChildAt(i));if(r!=null)return r;}}return null;}
    private static Button button(View v,String label){if(v instanceof Button&&label.contentEquals(((Button)v).getText()))return (Button)v;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){Button r=button(g.getChildAt(i),label);if(r!=null)return r;}}return null;}
}
