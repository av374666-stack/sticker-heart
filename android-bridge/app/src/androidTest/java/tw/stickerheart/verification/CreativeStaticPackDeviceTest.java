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
        }finally{inst.runOnMainSync(screen::finish);}
    }
}
