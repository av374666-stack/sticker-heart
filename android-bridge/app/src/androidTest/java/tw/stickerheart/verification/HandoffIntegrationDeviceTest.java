package tw.stickerheart.verification;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

/** Disposable emulator integration, synthetic PNGs only. No real owner ZIP,
 * authentication, Chrome/LINE network, save, review or sale is performed. */
@RunWith(AndroidJUnit4.class)
public final class HandoffIntegrationDeviceTest {
    private static byte[] png(int w,int h,int color)throws IOException{
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        try(ByteArrayOutputStream out=new ByteArrayOutputStream()){
            b.eraseColor(color);if(!b.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG");
            return out.toByteArray();
        }finally{b.recycle();}
    }
    private static void add(ZipOutputStream z,String name,byte[] b)throws IOException{
        z.putNextEntry(new ZipEntry(name));z.write(b);z.closeEntry();
    }
    private static String hash(InputStream i)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");byte[] buf=new byte[8192];int n;
        try(InputStream in=i){while((n=in.read(buf))!=-1)md.update(buf,0,n);}
        StringBuilder s=new StringBuilder();for(byte b:md.digest())s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();
    }
    private static Map<String,String> documents(Context c){
        Uri uri=DocumentsContract.buildChildDocumentsUri(c.getPackageName()+".approved",ApprovedZipProvider.ROOT);
        Map<String,String> result=new HashMap<>();
        String[] columns={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME};
        try(Cursor cursor=c.getContentResolver().query(uri,columns,null,null,null)){
            assertNotNull(cursor);
            while(cursor.moveToNext())assertNull(result.put(cursor.getString(1),cursor.getString(0)));
        }
        return result;
    }
    @Test public void fourValidatedPrivateZipsAtomicProviderAndCheckpoint()throws Exception{
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        assertEquals(FormAssistPolicy.STABLE_PACKAGE,c.getPackageName());
        // Never clean an existing owner handoff: this test is for the isolated CI fixture.
        assertEquals(0,ApprovedZipProvider.activeFiles(c,System.currentTimeMillis()).length);
        File input=new File(c.getCacheDir(),"ci-integration-"+UUID.randomUUID());
        assertTrue(input.mkdir());
        LocalSourceVault vault=new LocalSourceVault(new File(input,"vault"));
        List<File> files=new ArrayList<>();List<String> names=new ArrayList<>(),labels=new ArrayList<>(),hashes=new ArrayList<>();
        String pref="ci-handoff-checkpoint-"+UUID.randomUUID();
        Context isolated=new ContextWrapper(c){
            @Override public SharedPreferences getSharedPreferences(String name,int mode){
                return super.getSharedPreferences(pref,mode);
            }
        };
        boolean published=false;
        try{
            int total=0;
            for(int p=0;p<4;p++){
                int count=FormAssistPolicy.COUNTS[p];total+=count;
                int color=Color.rgb(20+p*30,40+p*30,90+p*20);
                String name="LINE_"+(p+2)+".zip";File f=new File(input,name);files.add(f);names.add(name);
                try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(f))){
                    add(z,"main.png",png(240,240,color));add(z,"tab.png",png(96,74,color));
                    byte[] sticker=png(4,4,color);
                    for(int n=1;n<=count;n++)add(z,String.format(Locale.ROOT,"%02d.png",n),sticker);
                }
                try(InputStream i=new FileInputStream(f)){ZipPolicy.validate(i);}
                assertTrue(tw.stickerheart.StaticZipValidator.INSTANCE.validate(f,count));
                labels.add(PendingSaleBatch.label(name,count));
                hashes.add(hash(new FileInputStream(f)));
            }
            assertEquals(88,total);assertTrue(vault.save(files,names,hashes));
            List<LocalSourceVault.Entry> originals=vault.ready();assertEquals(4,originals.size());
            List<File> restored=new ArrayList<>();
            for(int p=0;p<4;p++){
                assertTrue(files.get(p).delete()); // a retained vault is sufficient, no external reselection
                assertEquals(hashes.get(p),hash(new FileInputStream(originals.get(p).file)));
                restored.add(originals.get(p).file);
            }
            assertTrue(ApprovedZipProvider.publish(c,restored,labels,hashes));published=true;
            Map<String,String> first=documents(c);assertEquals(4,first.size());
            List<String> wrongHashes=new ArrayList<>(hashes);
            wrongHashes.set(2,"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
            assertFalse(ApprovedZipProvider.publish(c,restored,labels,wrongHashes));
            assertEquals(first,documents(c)); // no discarded prior grant or partial generation
            SaleCheckpoint checkpoint=new SaleCheckpoint(isolated);
            int remaining=15;
            for(int p=0;p<4;p++){
                assertTrue(LocalFormAssistService.approved(c,p));
                assertEquals(p,BatchSalePolicy.next(remaining,15,checkpoint.uncertainMask(),checkpoint.observedMask()));
                String id=first.get(FormAssistPolicy.FILES[p]);assertNotNull(id);
                Uri uri=DocumentsContract.buildDocumentUri(c.getPackageName()+".approved",id);
                ParcelFileDescriptor fd=c.getContentResolver().openFileDescriptor(uri,"r");
                assertNotNull(fd);
                assertEquals(hashes.get(p),hash(new ParcelFileDescriptor.AutoCloseInputStream(fd)));
                assertTrue(checkpoint.beforeFileRequest(p));assertFalse(checkpoint.beforeFileRequest(p));
                assertTrue(checkpoint.observeFullUploadScreen(p));assertFalse(checkpoint.observed(p));
                assertEquals(-1,BatchSalePolicy.remainingAfterReview(remaining,p,checkpoint.uncertainMask(),checkpoint.observedMask(),100,200));
                // Synthetic review observation only; test the actual checkpoint persistence.
                checkpoint=new SaleCheckpoint(isolated);assertTrue(checkpoint.uncertain(p));
                assertTrue(checkpoint.observeReview(p));
                remaining=BatchSalePolicy.remainingAfterReview(remaining,p,checkpoint.uncertainMask(),checkpoint.observedMask(),100,200);
            }
            assertEquals(0,remaining);assertEquals(15,checkpoint.observedMask());
            assertEquals(4,vault.ready().size());
        }finally{
            if(published)ApprovedZipProvider.clear(c);
            vault.clear();new File(input,"vault").delete();for(File f:files)f.delete();input.delete();
            isolated.getSharedPreferences("sale_checkpoint",Context.MODE_PRIVATE).edit().clear().commit();
        }
    }
}
