package tw.stickerheart.verification;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class CreativeStaticPackDeviceTest {
    private static final String CAPTIONS="早安\n你好\n謝謝\n晚安\n加油\n辛苦了\n收到\n再見";
    private Context context(){return InstrumentationRegistry.getInstrumentation().getTargetContext();}
    private static Button find(View v,String text){
        if(v instanceof Button&&text.contentEquals(((Button)v).getText()))return (Button)v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){Button b=find(g.getChildAt(i),text);if(b!=null)return b;}}return null;
    }
    private static byte[] read(InputStream in)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return out.toByteArray();}
    @Test public void actualRasterPackDpiAlphaAndVerifiedExport()throws Exception{
        List<String> labels=CreativeStaticPack.captions(CAPTIONS);assertEquals(8,labels.size());
        try{CreativeStaticPack.captions(CAPTIONS+"\n早安");fail("duplicate");}catch(IllegalArgumentException expected){}
        try{CreativeStaticPack.captions("不足");fail("count");}catch(IllegalArgumentException expected){}
        File dir=new File(context().getCacheDir(),"pack-test-"+UUID.randomUUID());assertTrue(dir.mkdirs());
        Bitmap source=Bitmap.createBitmap(200,100,Bitmap.Config.ARGB_8888);
        Paint p=new Paint();p.setColor(Color.RED);new Canvas(source).drawCircle(100,50,40,p);
        File pack;
        try{pack=CreativeStaticPack.build(dir,source,labels);assertEquals(Color.RED,source.getPixel(100,50));}
        finally{source.recycle();}
        CreativeStaticPack.verify(pack,8);assertTrue(tw.stickerheart.StaticZipValidator.INSTANCE.validate(pack,8));
        try(ZipFile zip=new ZipFile(pack)){
            assertEquals(10,zip.size());Set<Integer> hashes=new HashSet<>();
            for(int i=1;i<=10;i++){
                String name=i<=8?String.format(Locale.ROOT,"%02d.png",i):i==9?"main.png":"tab.png";
                byte[] bytes;try(InputStream in=zip.getInputStream(zip.getEntry(name))){bytes=read(in);}
                Bitmap bmp=BitmapFactory.decodeByteArray(bytes,0,bytes.length);assertNotNull(bmp);
                try{assertEquals(i<=8?370:i==9?240:96,bmp.getWidth());assertEquals(i<=8?320:i==9?240:74,bmp.getHeight());
                    assertEquals(0,Color.alpha(bmp.getPixel(0,0)));assertEquals(0,Color.alpha(bmp.getPixel(bmp.getWidth()-1,bmp.getHeight()-1)));
                    boolean ink=false;for(int y=0;y<bmp.getHeight();y+=3)for(int x=0;x<bmp.getWidth();x+=3)ink|=Color.alpha(bmp.getPixel(x,y))>0;assertTrue("not blank",ink);
                }finally{bmp.recycle();}
                DataInputStream data=new DataInputStream(new ByteArrayInputStream(bytes,8,bytes.length-8));int density=0;
                while(data.available()>0){
                    int len=data.readInt();byte[] type=new byte[4],body=new byte[len];data.readFully(type);data.readFully(body);int crc=data.readInt();
                    if("pHYs".equals(new String(type,"US-ASCII"))){density++;DataInputStream d=new DataInputStream(new ByteArrayInputStream(body));assertEquals(3780,d.readInt());assertEquals(3780,d.readInt());assertEquals(1,d.readUnsignedByte());CRC32 c=new CRC32();c.update(type);c.update(body);assertEquals((int)c.getValue(),crc);}
                }
                assertEquals(1,density);if(i<=8)assertTrue("unique rendered caption PNG",hashes.add(Arrays.hashCode(bytes)));
            }
        }
        List<Bitmap> images=CreativeStaticPack.previews(pack,8);assertEquals(10,images.size());for(Bitmap b:images)b.recycle();
        ByteArrayOutputStream exported=new ByteArrayOutputStream();CreativeStaticPack.copyVerified(pack,8,exported);
        assertEquals(CreativeStaticPack.digest(pack),CreativeStaticPack.digest(new ByteArrayInputStream(exported.toByteArray())));
        try(FileOutputStream append=new FileOutputStream(pack,true)){append.write(1);}
        try{CreativeStaticPack.copyVerified(pack,8,new ByteArrayOutputStream());fail("tampered pack exported");}catch(IOException expected){}
    }
    private static byte[] withoutDensity(byte[] bytes)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();out.write(bytes,0,8);
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes,8,bytes.length-8));DataOutputStream data=new DataOutputStream(out)){
            while(in.available()>0){int count=in.readInt();byte[] type=new byte[4],body=new byte[count];in.readFully(type);in.readFully(body);int crc=in.readInt();
                if("pHYs".equals(new String(type,"US-ASCII")))continue;
                data.writeInt(count);data.write(type);data.write(body);data.writeInt(crc);
            }
        }return out.toByteArray();
    }
    @Test public void independentSourcePlanAndStrictPngPreflight()throws Exception{
        List<String> labels=CreativeStaticPack.captions(CAPTIONS);
        String redId="image-"+String.format(Locale.ROOT,"%064d",1)+".asset",blueId="image-"+String.format(Locale.ROOT,"%064d",2)+".asset";
        Map<String,String> sources=new HashMap<>();sources.put(labels.get(1),blueId);sources.put(labels.get(2),"");
        List<String> plan=CreativeStaticPackPlan.resolve(labels,redId,sources);
        assertEquals(redId,plan.get(0));assertEquals(blueId,plan.get(1));assertEquals("",plan.get(2));assertEquals(redId,plan.get(3));
        String key=CreativeStaticPackPlan.identity(labels,plan);
        sources.put(labels.get(1),redId);assertNotEquals(key,CreativeStaticPackPlan.identity(labels,CreativeStaticPackPlan.resolve(labels,redId,sources)));
        try{CreativeStaticPackPlan.resolve(labels,"../../foreign",Collections.emptyMap());fail("invalid source accepted");}catch(IllegalArgumentException expected){}
        Bitmap red=Bitmap.createBitmap(200,100,Bitmap.Config.ARGB_8888),blue=Bitmap.createBitmap(200,100,Bitmap.Config.ARGB_8888);red.eraseColor(Color.RED);blue.eraseColor(Color.BLUE);
        File folder=new File(context().getCacheDir(),"mixed-pack-"+UUID.randomUUID());assertTrue(folder.mkdirs());
        File pack;
        try{pack=CreativeStaticPack.buildWithSources(folder,labels,index->plan.get(index).equals(redId)?red:plan.get(index).equals(blueId)?blue:null);}
        finally{red.recycle();blue.recycle();}
        CreativeStaticPack.verify(pack,8);
        try(ZipFile zip=new ZipFile(pack)){
            byte[] first,second;try(InputStream in=zip.getInputStream(zip.getEntry("01.png"))){first=read(in);}
            try(InputStream in=zip.getInputStream(zip.getEntry("02.png"))){second=read(in);}
            Bitmap a=BitmapFactory.decodeByteArray(first,0,first.length),b=BitmapFactory.decodeByteArray(second,0,second.length);
            try{assertEquals(Color.RED,a.getPixel(185,110));assertEquals(Color.BLUE,b.getPixel(185,110));}finally{a.recycle();b.recycle();}
            CreativeStaticPack.verifyPng(first,10);
            try{CreativeStaticPack.verifyPng(withoutDensity(first),10);fail("missing physical resolution passed");}catch(IOException expected){}
            Bitmap opaque=Bitmap.createBitmap(370,320,Bitmap.Config.ARGB_8888);opaque.eraseColor(Color.WHITE);
            try{try{CreativeStaticPack.verifyPng(CreativeStaticPack.png(opaque),10);fail("opaque edges passed");}catch(IOException expected){}}finally{opaque.recycle();}
            Bitmap blank=Bitmap.createBitmap(370,320,Bitmap.Config.ARGB_8888);
            try{try{CreativeStaticPack.verifyPng(CreativeStaticPack.png(blank),10);fail("blank image passed");}catch(IOException expected){}}finally{blank.recycle();}
            File stage=new File(folder,"modified.zip");
            try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(stage))){
                Enumeration<? extends ZipEntry> entries=zip.entries();while(entries.hasMoreElements()){
                    ZipEntry entry=entries.nextElement();byte[] data;try(InputStream in=zip.getInputStream(entry)){data=read(in);}
                    if("01.png".equals(entry.getName()))data=withoutDensity(data);
                    out.putNextEntry(new ZipEntry(entry.getName()));out.write(data);out.closeEntry();
                }
            }
            assertTrue("basic structural validator accepts this otherwise valid PNG archive",tw.stickerheart.StaticZipValidator.INSTANCE.validate(stage,8));
            File renamed=new File(folder,"pack-"+CreativeStaticPack.digest(stage)+".zip");assertTrue(stage.renameTo(renamed));
            try{CreativeStaticPack.verify(renamed,8);fail("strict preflight accepted self-consistent archive lacking DPI");}catch(IOException expected){}
        }
    }
    @Test public void actualNativeTextOnlyPreviewEnablesExportAfterRender(){
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Activity screen=inst.startActivitySync(new Intent(context(),CreativeStaticPackActivity.class)
            .putExtra(CreativeStaticPackActivity.DRAFT,CAPTIONS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            inst.runOnMainSync(()->{
                View root=screen.findViewById(android.R.id.content);
                Button render=find(root,"產生貼圖並預覽"),export=find(root,"另存已檢查 ZIP");
                assertNotNull(render);assertNotNull(export);assertFalse(export.isEnabled());render.performClick();
            });
            java.util.concurrent.atomic.AtomicBoolean ready=new java.util.concurrent.atomic.AtomicBoolean(false);
            for(int i=0;i<240&&!ready.get();i++){inst.runOnMainSync(()->ready.set(find(screen.findViewById(android.R.id.content),"另存已檢查 ZIP").isEnabled()));if(!ready.get())android.os.SystemClock.sleep(100);}
            assertTrue("real composed/resized PNG ZIP preview not ready",ready.get());
            inst.runOnMainSync(()->assertNotNull(find(screen.findViewById(android.R.id.content),"編輯本張")));
        }finally{inst.runOnMainSync(screen::finish);}
    }
}
