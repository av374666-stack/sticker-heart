package tw.stickerheart.verification;

import android.app.Activity;
import android.content.Context;
import android.content.ClipData;
import android.net.Uri;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.widget.*;
import android.view.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.google.android.gms.tasks.Tasks;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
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
                assertNotNull(findButton(root,"一次加入多張圖片"));
                assertNotNull(findButton(root,"匯入文字檔"));
                assertNotNull(findButton(root,"AI 創作 8 句貼圖"));
                assertNotNull(findButton(root,"AI 自主繪圖"));
                assertNotNull(findButton(root,"AI 圖片再創作"));
                assertNotNull(findButton(root,"AI 多圖構圖"));
                assertNotNull(findButton(root,"AI 主體去背"));
                assertNotNull(findButton(root,"AI 一鍵創作8張貼圖"));
                assertNotNull(findButton(root,"加入影片素材"));assertNotNull(findButton(root,"擷取影片畫格"));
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
    @Test public void boundedBatchDocumentsAndStrictTextImport() throws Exception {
        Uri one=Uri.parse("content://test.documents/document/one");
        Uri bad=Uri.parse("content://test.documents/document/bad");
        Uri two=Uri.parse("content://test.documents/document/two");
        ClipData clip=ClipData.newRawUri("images",one);clip.addItem(new ClipData.Item(bad));clip.addItem(new ClipData.Item(two));
        Intent result=new Intent().setData(one);result.setClipData(clip);
        List<Uri> selected=CreativeSourceSelection.fromResult(result,12);
        assertEquals(Arrays.asList(one,bad,two),selected);
        assertEquals(selected,CreativeSourceSelection.restore(Arrays.asList(one.toString(),bad.toString(),two.toString())));
        try{CreativeSourceSelection.fromResult(result,1);fail("multiple accepted for single");}catch(IllegalArgumentException expected){}
        try{CreativeSourceSelection.fromResult(new Intent().setData(Uri.parse("file:///tmp/x")),12);fail("file URL accepted");}catch(IllegalArgumentException expected){}
        ClipData malformed=ClipData.newRawUri("images",one);malformed.addItem(new ClipData.Item("not a document"));
        Intent malformedResult=new Intent();malformedResult.setClipData(malformed);
        try{CreativeSourceSelection.fromResult(malformedResult,12);fail("text clip accepted");}catch(IllegalArgumentException expected){}
        ClipData excess=ClipData.newRawUri("images",one);
        for(int i=0;i<12;i++)excess.addItem(new ClipData.Item(Uri.parse("content://test.documents/document/"+i)));
        Intent excessResult=new Intent();excessResult.setClipData(excess);
        try{CreativeSourceSelection.fromResult(excessResult,12);fail("over-limit selection accepted");}catch(IllegalArgumentException expected){}
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        File sandbox=new File(context.getCacheDir(),"batch-test-"+UUID.randomUUID());
        assertTrue(sandbox.mkdirs());
        try{
            byte[] a=png(Color.RED),b=png(Color.BLUE);
            CreativeAssetStore assets=new CreativeAssetStore(sandbox);
            CreativeSourceSelection.Batch batch=CreativeSourceSelection.importImages(selected,assets,uri->new ByteArrayInputStream(uri.equals(one)?a:uri.equals(two)?b:new byte[]{1,2,3}));
            assertEquals(2,batch.accepted);assertEquals(1,batch.failed);
            assertEquals(2,assets.list().size());
            assertNotNull(batch.last);
            try(FileInputStream in=assets.openVerified(batch.last)){ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buf=new byte[128];int n;while((n=in.read(buf))>=0)bytes.write(buf,0,n);assertArrayEquals(b,bytes.toByteArray());}
            CreativeSourceSelection.Batch again=CreativeSourceSelection.importImages(Arrays.asList(one,two),assets,uri->new ByteArrayInputStream(uri.equals(one)?a:b));
            assertEquals(2,again.accepted);assertEquals(0,again.failed);assertEquals(2,assets.list().size());
        }finally{File[] items=sandbox.listFiles();if(items!=null)for(File item:items)item.delete();sandbox.delete();}
        String imported=CreativeTextDraft.readImported(new ByteArrayInputStream("\uFEFF祝福\r\n平安\r喜樂".getBytes(StandardCharsets.UTF_8)));
        assertEquals("祝福\n平安\n喜樂",imported);
        assertEquals("原草稿\n"+imported,CreativeTextDraft.merge("原草稿",imported));
        for(byte[] invalid:new byte[][]{new byte[]{(byte)0xc3,0x28},new byte[]{'a',0,'b'},new byte[0]}){
            try{CreativeTextDraft.readImported(new ByteArrayInputStream(invalid));fail("invalid imported text");}catch(IOException expected){}
        }
        byte[] tooLong=new byte[CreativeTextDraft.LIMIT+1];Arrays.fill(tooLong,(byte)'a');
        try{CreativeTextDraft.readImported(new ByteArrayInputStream(tooLong));fail("oversize text");}catch(IOException expected){}
    }
    @Test public void subjectMaskCreatesActualAlphaAndKeepsSource()throws Exception{
        Bitmap source=Bitmap.createBitmap(20,20,Bitmap.Config.ARGB_8888);
        try{
            source.eraseColor(Color.RED);source.setPixel(10,10,0);source.setPixel(5,5,Color.argb(128,255,0,0));
            float[] confidence=new float[400];
            for(int y=4;y<16;y++)for(int x=4;x<16;x++)confidence[y*20+x]=1f;
            confidence[4*20+4]=.5f;confidence[5*20+5]=.5f;
            byte[] original=CreativeAiDrawingRenderer.png(source);
            java.nio.FloatBuffer mask=java.nio.FloatBuffer.wrap(confidence);
            Bitmap result=CreativeSubjectCutout.apply(source,mask);
            assertEquals(0,mask.position());
            try{
                assertEquals(Color.RED,result.getPixel(8,8));assertEquals(0,Color.alpha(result.getPixel(1,1)));
                assertEquals(128,Color.alpha(result.getPixel(4,4)));assertEquals(64,Color.alpha(result.getPixel(5,5)));assertEquals(0,result.getPixel(10,10));
                assertArrayEquals(original,CreativeAiDrawingRenderer.png(source));
                byte[] png=CreativeAiDrawingRenderer.png(result);Bitmap reopen=BitmapFactory.decodeByteArray(png,0,png.length);
                assertNotNull(reopen);try{assertEquals(Color.RED,reopen.getPixel(8,8));assertEquals(0,reopen.getPixel(0,0));}finally{reopen.recycle();}
            }finally{result.recycle();}
            float[] whole=new float[400];Arrays.fill(whole,1f);
            float[] invalid=confidence.clone();invalid[0]=Float.NaN;float[] negative=confidence.clone();negative[0]=-.01f;float[] above=confidence.clone();above[0]=1.01f;
            for(java.nio.FloatBuffer bad:new java.nio.FloatBuffer[]{null,java.nio.FloatBuffer.wrap(new float[399]),java.nio.FloatBuffer.wrap(new float[400]),java.nio.FloatBuffer.wrap(whole),java.nio.FloatBuffer.wrap(invalid),java.nio.FloatBuffer.wrap(negative),java.nio.FloatBuffer.wrap(above)}){
                try{Bitmap unexpected=CreativeSubjectCutout.apply(source,bad);unexpected.recycle();fail("invalid subject mask accepted");}catch(IOException expected){}
            }
        }finally{source.recycle();}
    }
    @Test public void actualAiIntegrationPolicyNeverFabricates() {
        String result="早安\n晚安\n謝謝\n辛苦了\n加油\n平安\n真棒\n祝福你";
        assertEquals(result,CreativeAiCaptionPolicy.verify(result));
        assertTrue(CreativeAiCaptionPolicy.prompt("生活祝福",false).contains("生活祝福"));
        assertTrue(CreativeAiCaptionPolicy.prompt("",true).contains("圖片"));
        try{CreativeAiCaptionPolicy.prompt("",false);fail("empty prompt accepted");}catch(IllegalArgumentException expected){}
        assertTrue(CreativeAiCaptionPolicy.multiPrompt("",2).contains("2 個編號分區"));
        assertTrue(CreativeAiCaptionPolicy.multiPrompt("生活",4).contains("4 個編號分區"));
        for(int invalid:new int[]{0,1,5}){
            try{CreativeAiCaptionPolicy.multiPrompt("生活",invalid);fail("invalid reference count accepted");}catch(IllegalArgumentException expected){}
        }
        try{CreativeAiCaptionPolicy.multiPrompt(new String(new char[1201]),2);fail("oversize brief accepted");}catch(IllegalArgumentException expected){}

        for(String invalid:new String[]{"",result+"\n多一行",result.replace("晚安","早安"),result.replace("晚安","2. 晚安"),result.replace("晚安","https://example.invalid")}){
            try{CreativeAiCaptionPolicy.verify(invalid);fail("invalid model output accepted");}catch(IllegalArgumentException expected){}
        }
        assertEquals(CreativeAiNano.State.READY,CreativeAiNano.classify(com.google.mlkit.genai.common.FeatureStatus.AVAILABLE));
        assertEquals(CreativeAiNano.State.DOWNLOADABLE,CreativeAiNano.classify(com.google.mlkit.genai.common.FeatureStatus.DOWNLOADABLE));
        assertEquals(CreativeAiNano.State.UNAVAILABLE,CreativeAiNano.classify(-1));
        assertTrue(CreativeInputActivity.aiStateText(CreativeAiNano.State.UNAVAILABLE).contains("不支援"));
        // This emulator policy test deliberately does not claim an AICore model generated anything.
    }
    @Test public void drawingRasterAndAiOriginAreBound() throws Exception {
        String fixture="E #FFAA00 200 200 800 800\nT #000000 280 300 420 100 500 300\nR #FFCCAA 350 500 650 650\nL #112233 300 720 700 720 25";
        java.util.List<CreativeAiDrawingPlan.Shape> parsed=CreativeAiDrawingPlan.parse(fixture);
        assertEquals(4,parsed.size());
        for(String invalid:new String[]{fixture.replace("800 800","1001 800"),fixture.replace("#FFAA00","url"),fixture+"\n<script>",fixture.replace("25","0")}){
            try{CreativeAiDrawingPlan.parse(invalid);fail("invalid drawing accepted");}catch(IllegalArgumentException expected){}
        }
        Bitmap drawn=CreativeAiDrawingRenderer.render(parsed);
        try{assertEquals(512,drawn.getWidth());assertEquals(0,android.graphics.Color.alpha(drawn.getPixel(0,0)));assertTrue(android.graphics.Color.alpha(drawn.getPixel(256,256))>128);
            byte[] bytes=CreativeAiDrawingRenderer.png(drawn);Bitmap decoded=BitmapFactory.decodeByteArray(bytes,0,bytes.length);assertNotNull(decoded);
            try{assertEquals(0,Color.alpha(decoded.getPixel(0,0)));assertTrue(Color.alpha(decoded.getPixel(256,256))>128);}finally{decoded.recycle();}
        }finally{drawn.recycle();}
        String rich="Q #FFAA00 100 100 350 350 50\nP #008899 600 100 850 100 850 350 600 350\nC #663399 100 600 200 500 250 700 350 600 30\nE #224466 600 600 850 850";
        for(String invalid:new String[]{rich.replace("350 350 50","350 350 200"),rich.replace("850 100 850 350 600 350","600 100 850 350 600 350"),rich.replace("600 30","600 0")}){
            try{CreativeAiDrawingPlan.parse(invalid);fail("bad curved drawing accepted");}catch(IllegalArgumentException expected){}
        }
        Bitmap detailed=CreativeAiDrawingRenderer.render(CreativeAiDrawingPlan.parse(rich));
        try{assertEquals(Color.rgb(255,170,0),detailed.getPixel(115,115));assertEquals(Color.rgb(0,136,153),detailed.getPixel(370,115));
            assertTrue(Color.alpha(detailed.getPixel(51,307))>128);assertEquals(0,Color.alpha(detailed.getPixel(0,0)));}
        finally{detailed.recycle();}
        // Actual crop, right-angle rotation, saturation and alpha preservation on private source pixels.
        for(String invalid:new String[]{"0,0,1000,1000,0,100,100","0,0,199,1000,90,100,100","0,0,1000,1000,45,100,100","0,0,1000,1000,0,151,100","0,0,1000,1000,0,100,121","0,0,1001,1000,90,100,100"}){
            try{CreativeAiImageEdit.parse(invalid);fail("bad edit data accepted");}catch(IllegalArgumentException expected){}
        }
        Bitmap original=Bitmap.createBitmap(80,60,Bitmap.Config.ARGB_8888);
        try{
            Canvas cv=new Canvas(original);Paint paint=new Paint();paint.setColor(Color.RED);cv.drawRect(0,0,40,30,paint);
            paint.setColor(Color.GREEN);cv.drawRect(40,0,80,60,paint);
            byte[] raw=CreativeAiDrawingRenderer.png(original);
            Bitmap rotated=CreativeAiImageEdit.parse("0,0,500,1000,90,100,100").render(original);
            try{assertEquals(60,rotated.getWidth());assertEquals(40,rotated.getHeight());assertEquals(0,Color.alpha(rotated.getPixel(10,20)));assertEquals(Color.RED,rotated.getPixel(50,20));}
            finally{rotated.recycle();}
            Bitmap gray=CreativeAiImageEdit.parse("0,0,1000,1000,0,0,100").render(original);
            try{int pixel=gray.getPixel(10,10);assertEquals(Color.red(pixel),Color.green(pixel));assertEquals(Color.green(pixel),Color.blue(pixel));assertEquals(0,Color.alpha(gray.getPixel(10,50)));}
            finally{gray.recycle();}
            assertArrayEquals(raw,CreativeAiDrawingRenderer.png(original));
        }finally{original.recycle();}
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        File directory=new File(context.getCacheDir(),"ai-origin-"+UUID.randomUUID());String id=UUID.randomUUID().toString();
        String digest="image-"+String.format(Locale.ROOT,"%064d",7)+".asset";
        try{
            CreativeAiProvenance origin=new CreativeAiProvenance(directory);
            assertFalse(origin.any(id,digest,Collections.emptyMap()));
            origin.markAsset(digest);assertTrue(new CreativeAiProvenance(directory).asset(digest));
            assertTrue(origin.any(id,"",Collections.singletonMap("a",digest)));
            origin.markDraft(id);assertTrue(new CreativeAiProvenance(directory).any(id,"",Collections.emptyMap()));
            assertFalse(origin.draft(UUID.randomUUID().toString()));
        }finally{File[] list=directory.listFiles();if(list!=null)for(File item:list)item.delete();directory.delete();}
        // Real private source hashes, exact ordered board pixels, and damage/selection rejection.
        File references=new File(context.getCacheDir(),"ai-references-"+UUID.randomUUID());
        CreativeAssetStore referenceStore=new CreativeAssetStore(references);
        byte[] red=png(Color.RED),blue=png(Color.BLUE),green=png(Color.GREEN);
        CreativeAssetStore.Asset r=referenceStore.importOriginal(CreativeAssetStore.Kind.IMAGE,new ByteArrayInputStream(red),CreativeMedia::validateImage);
        CreativeAssetStore.Asset b=referenceStore.importOriginal(CreativeAssetStore.Kind.IMAGE,new ByteArrayInputStream(blue),CreativeMedia::validateImage);
        CreativeAssetStore.Asset g=referenceStore.importOriginal(CreativeAssetStore.Kind.IMAGE,new ByteArrayInputStream(green),CreativeMedia::validateImage);
        try{
            List<CreativeAssetStore.Asset> chosen=Arrays.asList(r,b);
            Bitmap board=CreativeAiReferenceBoard.build(referenceStore,chosen);
            try{
                assertEquals(768,board.getWidth());assertEquals(384,board.getHeight());
                assertEquals(Color.RED,board.getPixel(192,208));assertEquals(Color.BLUE,board.getPixel(576,208));
                assertTrue(CreativeAiDrawingPlan.multiPrompt("賀年",2).contains("2 個編號分區"));
                CreativeAiNano.requireMultiBoard(board,2);
                try{CreativeAiNano.requireMultiBoard(board,3);fail("mismatched reference board accepted");}catch(IllegalArgumentException expected){}

            }finally{board.recycle();}
            Bitmap three=CreativeAiReferenceBoard.build(referenceStore,Arrays.asList(b,g,r));
            try{assertEquals(768,three.getHeight());assertEquals(Color.BLUE,three.getPixel(192,208));assertEquals(Color.GREEN,three.getPixel(576,208));
                assertEquals(Color.RED,three.getPixel(192,592));assertEquals(0xffe9e9e9,three.getPixel(576,592));CreativeAiNano.requireMultiBoard(three,3);}finally{three.recycle();}
            for(List<CreativeAssetStore.Asset> invalid:Arrays.asList(Collections.singletonList(r),Arrays.asList(r,r),
                Arrays.asList(r,b,g,r,b),Arrays.asList(r,new CreativeAssetStore.Asset(CreativeAssetStore.Kind.VIDEO,b.digest,1)))){
                try{CreativeAiReferenceBoard.checked(invalid);fail("bad reference selection accepted");}catch(IllegalArgumentException expected){}
            }
            try(FileInputStream in=referenceStore.openVerified(r)){ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] block=new byte[1024];int n;
                while((n=in.read(block))!=-1)bytes.write(block,0,n);assertArrayEquals(red,bytes.toByteArray());}
            try(FileOutputStream out=new FileOutputStream(new File(references,b.name()),true)){out.write(1);}
            try{CreativeAiReferenceBoard.build(referenceStore,chosen);fail("damaged reference accepted");}catch(IOException expected){}
        }finally{File[] list=references.listFiles();if(list!=null)for(File item:list)item.delete();references.delete();}
        // Synthetic plan checks real pixels and provenance, not actual AICore inference.
    }
    private static byte[] png(int color){
        Bitmap image=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);
        try{image.eraseColor(color);ByteArrayOutputStream bytes=new ByteArrayOutputStream();assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,bytes));return bytes.toByteArray();}
        finally{image.recycle();}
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


