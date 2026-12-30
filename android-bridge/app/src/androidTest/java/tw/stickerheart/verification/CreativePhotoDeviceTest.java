package tw.stickerheart.verification;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.net.Uri;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.UUID;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class CreativePhotoDeviceTest {
    private Context context(){return InstrumentationRegistry.getInstrumentation().getTargetContext();}
    private static byte[] read(InputStream in)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[32768];int n;
        while((n=in.read(b))!=-1)out.write(b,0,n);return out.toByteArray();
    }
    private static Button find(View v,String text){
        if(v instanceof Button&&text.contentEquals(((Button)v).getText()))return (Button)v;
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++){Button b=find(g.getChildAt(i),text);if(b!=null)return b;}}return null;
    }
    @Test public void scopedFullSizeOutputAndOriginalCaseIntegration()throws Exception{
        Context ctx=context();
        assertEquals(PackageManager.PERMISSION_DENIED,ctx.checkSelfPermission("android.permission.CAMERA"));
        assertEquals(PackageManager.PERMISSION_DENIED,ctx.checkSelfPermission("android.permission.INTERNET"));
        String authority=ctx.getPackageName()+".creativecamera";
        android.content.pm.ProviderInfo info=ctx.getPackageManager().resolveContentProvider(authority,0);
        assertNotNull(info);assertFalse(info.exported);assertTrue(info.grantUriPermissions);
        File dir=new File(ctx.getFilesDir(),CreativePhotoCapture.DIRECTORY);
        CreativePhotoCapture camera=new CreativePhotoCapture(dir);
        assertNull("Disposable emulator must start with no pending photo",camera.pending());
        File root=new File(ctx.getCacheDir(),"photo-test-"+UUID.randomUUID());assertTrue(root.mkdirs());
        File unrelated=new File(ctx.getNoBackupFilesDir(),"unrelated-photo-test-"+UUID.randomUUID());assertTrue(unrelated.createNewFile());
        try{
            try{FileProvider.getUriForFile(ctx,authority,unrelated);fail("case/external path exposed");}catch(IllegalArgumentException expected){}
            String name=camera.create();assertEquals(name,camera.pending());
            assertEquals(0,camera.size(name));
            try{camera.create();fail("would overwrite staged photo");}catch(IOException expected){}
            try{camera.uri(ctx,"../unrelated");fail("path traversal");}catch(IOException expected){}
            Intent intent=camera.intent(ctx,name);
            assertEquals(MediaStore.ACTION_IMAGE_CAPTURE,intent.getAction());
            Uri uri=intent.getParcelableExtra(MediaStore.EXTRA_OUTPUT);assertNotNull(uri);
            assertEquals("content",uri.getScheme());assertEquals(authority,uri.getAuthority());
            assertEquals(uri,intent.getClipData().getItemAt(0).getUri());
            assertEquals(3,intent.getFlags()&3); // read/write grants for only the nominated output
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();Bitmap image=Bitmap.createBitmap(1600,900,Bitmap.Config.ARGB_8888);
            try{Canvas c=new Canvas(image);c.drawColor(Color.WHITE);Paint p=new Paint();p.setTextSize(80);p.setColor(Color.BLACK);c.drawText("Camera output original",30,200,p);assertTrue(image.compress(Bitmap.CompressFormat.JPEG,96,bytes));}finally{image.recycle();}
            byte[] original=bytes.toByteArray();
            // Real provider write of a full-size JPEG (synthetic camera fixture; not a claim of handset camera capture).
            try(OutputStream out=ctx.getContentResolver().openOutputStream(uri,"w")){assertNotNull(out);out.write(original);}
            camera.revoke(ctx,name);assertEquals(original.length,camera.size(name));
            try(InputStream in=ctx.getContentResolver().openInputStream(uri)){assertArrayEquals(original,read(in));}
            Bitmap bitmap=camera.preview(name);try{assertTrue(bitmap.getWidth()>1000);assertTrue(bitmap.getHeight()>500);}finally{bitmap.recycle();}
            CreativeAssetStore store=new CreativeAssetStore(new File(root,"case"));assertTrue(store.list().isEmpty());
            CreativeAssetStore.Asset asset=camera.save(store,name);assertEquals(CreativeAssetStore.Kind.IMAGE,asset.kind);
            try(FileInputStream in=store.openVerified(asset)){assertArrayEquals(original,read(in));}
            assertNull(camera.pending());assertEquals(1,store.list().size());assertTrue(unrelated.exists());
            String empty=camera.create();
            try{camera.save(store,empty);fail("empty camera output accepted");}catch(IOException expected){}
            assertEquals(empty,camera.pending());camera.discard(empty);assertNull(camera.pending());assertEquals(1,store.list().size());
        }finally{
            String pending=camera.pending();if(pending!=null){camera.revoke(ctx,pending);camera.discard(pending);}unrelated.delete();
        }
    }
    @Test public void nativeCameraControlsNoAutomaticLaunchWithoutExplicitEntry()throws Exception{
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Activity screen=inst.startActivitySync(new Intent(context(),CreativeCameraActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            java.util.concurrent.atomic.AtomicBoolean ready=new java.util.concurrent.atomic.AtomicBoolean(false);
            for(int i=0;i<100&&!ready.get();i++){
                inst.runOnMainSync(()->{Button b=find(screen.findViewById(android.R.id.content),"開啟相機");ready.set(b!=null&&b.isEnabled());});
                if(!ready.get())android.os.SystemClock.sleep(50);
            }
            assertTrue("Camera screen not ready",ready.get());
            inst.runOnMainSync(()->{View view=screen.findViewById(android.R.id.content);
                assertNotNull(find(view,"開啟相機"));assertNotNull(find(view,"預覽暫存照片"));
                assertNotNull(find(view,"保存至創作案件"));assertNotNull(find(view,"放棄暫存照片"));
                assertFalse(find(view,"保存至創作案件").isEnabled());
            });
        }finally{inst.runOnMainSync(screen::finish);}
    }
}
