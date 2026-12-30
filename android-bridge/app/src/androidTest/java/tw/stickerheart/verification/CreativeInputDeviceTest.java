package tw.stickerheart.verification;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.widget.*;
import android.view.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.gms.tasks.Tasks;
import java.io.*;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class CreativeInputDeviceTest {
    @Test public void localPhotoPipelineAndOverflowPreservation() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals(PackageManager.PERMISSION_DENIED,context.checkSelfPermission("android.permission.INTERNET"));
        assertEquals(PackageManager.PERMISSION_DENIED,context.checkSelfPermission("android.permission.ACCESS_NETWORK_STATE"));
        Bitmap source=Bitmap.createBitmap(1400,500,Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try{
            Canvas canvas=new Canvas(source);canvas.drawColor(Color.WHITE);
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(Color.BLACK);p.setTextSize(80);
            p.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));p.setTextLocale(Locale.TAIWAN);
            canvas.drawText("項目管理",60,115,p);
            p.setTextLocale(Locale.ENGLISH);canvas.drawText("Sticker Heart - Traffic Life",60,350,p);
            assertTrue(source.compress(Bitmap.CompressFormat.PNG,100,bytes));
        }finally{source.recycle();}
        Bitmap decoded=LocalCreativeOcr.decode(new ByteArrayInputStream(bytes.toByteArray()));
        String result=Tasks.await(LocalCreativeOcr.recognize(decoded),60,TimeUnit.SECONDS);
        assertTrue("Synthetic Chinese recognition failed",result.replaceAll("\\s","").contains("項目管理"));
        boolean latin=false;for(String line:result.split("\\n"))latin|=VisualManagerProof.trafficTitle(line);
        assertTrue("Synthetic Latin recognition failed",latin);
        String original="原作構想！";
        assertEquals(original+"\n"+result,CreativeTextDraft.merge(original,result));
        assertEquals(original,CreativeTextDraft.read(new ByteArrayInputStream(CreativeTextDraft.encode(original))));
        String full=new String(new char[CreativeTextDraft.LIMIT]).replace('\0','文');
        try{CreativeTextDraft.merge(full,result);fail("must refuse overflow");}catch(IllegalArgumentException expected){}
        try{LocalCreativeOcr.decode(new ByteArrayInputStream(new byte[]{1,2,3}));fail("invalid image accepted");}catch(IOException expected){}
    }

    @Test public void nativeCreativeScreenKeepsOriginalTextAndRequiresExplicitMerge() throws Exception {
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Context context=inst.getTargetContext();
        Intent intent=new Intent(context,CreativeInputActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity activity=inst.startActivitySync(intent);
        try{
            java.util.concurrent.atomic.AtomicBoolean ready=new java.util.concurrent.atomic.AtomicBoolean(false);
            for(int i=0;i<100&&!ready.get();i++){
                inst.runOnMainSync(()->{Button b=findButton(activity.findViewById(android.R.id.content),"加入原音檔");ready.set(b!=null&&b.isEnabled());});
                if(!ready.get())android.os.SystemClock.sleep(50);
            }
            assertTrue("Native case not ready",ready.get());
            inst.runOnMainSync(()->{
                View root=activity.findViewById(android.R.id.content);
                EditText draft=findEditor(root,"創作草稿"),ocr=findEditor(root,"辨識結果（可修正）");
                Button merge=findButton(root,"加入創作草稿");
                assertNotNull(draft);assertNotNull(ocr);assertNotNull(merge);
                assertNotNull(findButton(root,"照片／筆跡圖片辨識"));
                assertNotNull(findButton(root,"加入原音檔"));
                assertNotNull(findButton(root,"直接錄音"));
                assertNotNull(findButton(root,"本機語音聽寫"));
                assertNotNull(findButton(root,"製作靜態貼圖草稿"));
                assertNotNull(findButton(root,"直接拍照／辨識"));
                assertNotNull(findButton(root,"直接手寫／畫圖"));
                assertNotNull(findButton(root,"再編輯選取筆跡"));
                assertNotNull(findButton(root,"預覽選取素材"));
                assertNotNull(findButton(root,"辨識選取圖片／筆跡"));
                assertNotNull(findButton(root,"移除選取副本"));
                assertNotNull(findButton(root,"保存本機創作文字"));
                draft.setText("保留原文");ocr.setText("新辨識結果");
                assertEquals("保留原文",draft.getText().toString());
                merge.performClick();
                assertEquals("保留原文\n新辨識結果",draft.getText().toString());
                assertEquals("",ocr.getText().toString());
                // No save button click, no original ZIP or existing personal draft is changed.
            });
        }finally{inst.runOnMainSync(activity::finish);}
    }
    private static EditText findEditor(View v,String hint){
        if(v instanceof EditText&&hint.contentEquals(((EditText)v).getHint()))return (EditText)v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){EditText found=findEditor(g.getChildAt(i),hint);if(found!=null)return found;}}
        return null;
    }
    private static Button findButton(View v,String text){
        if(v instanceof Button&&text.contentEquals(((Button)v).getText()))return (Button)v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){Button found=findButton(g.getChildAt(i),text);if(found!=null)return found;}}
        return null;
    }
}
