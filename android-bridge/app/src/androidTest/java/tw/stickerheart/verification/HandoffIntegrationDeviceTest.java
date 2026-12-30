package tw.stickerheart.verification;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.Intent;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import java.util.concurrent.atomic.AtomicReference;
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
    /** Snapshot bounds, package and exact node proof mirror the production picker.
     * Do not click coordinates, search results, or a non-approved root. */
    private static final class PickerSnapshot implements AutoCloseable {
        final List<AccessibilityNodeInfo> nodes=new ArrayList<>();
        final IdentityHashMap<AccessibilityNodeInfo,AccessibilityNodeInfo> parents=new IdentityHashMap<>();
        boolean complete=true;
        PickerSnapshot(UiAutomation automation){
            AccessibilityNodeInfo root=automation.getRootInActiveWindow();
            if(root==null)return;
            if(!NativePickerProof.nativePicker(root)){root.recycle();return;}
            collect(root,null,0);
        }
        private void collect(AccessibilityNodeInfo n,AccessibilityNodeInfo parent,int depth){
            if(depth>FormAssistPolicy.MAX_DEPTH||nodes.size()>=FormAssistPolicy.MAX_NODES){
                complete=false;n.recycle();return;
            }
            nodes.add(n);parents.put(n,parent);
            for(int i=0;i<n.getChildCount();i++){
                AccessibilityNodeInfo child=n.getChild(i);
                if(child!=null)collect(child,n,depth+1);
            }
        }
        String diagnostic(){
            StringBuilder s=new StringBuilder();
            s.append("nodes=").append(nodes.size()).append(" complete=").append(complete);
            // CI fixture labels only; never dump a user's picker or unrelated file names.
            for(AccessibilityNodeInfo n:nodes){
                String id=n.getViewIdResourceName();
                if(id!=null&&(id.endsWith("/toolbar")||id.endsWith("/roots_list")
                        ||id.endsWith("/dir_list")||id.endsWith("/item_root")))
                    s.append(" ").append(id).append(":").append(n.isVisibleToUser()).append("/").append(n.isClickable());
            }
            return s.toString();
        }
        @Override public void close(){for(AccessibilityNodeInfo n:nodes)n.recycle();}
    }
    private static void selectApprovedFile(UiAutomation automation,String root,String file,int pack)throws Exception{
        long deadline=SystemClock.elapsedRealtime()+30000;
        boolean drawerRequested=false,rootRequested=false;
        NativePickerProof.StableNavigation navigation=new NativePickerProof.StableNavigation();
        AccessibilityNodeInfo previous=null;
        long since=0;
        String diagnostic="no picker snapshot";
        try{
            while(SystemClock.elapsedRealtime()<deadline){
                try(PickerSnapshot snap=new PickerSnapshot(automation)){
                    diagnostic=snap.diagnostic();
                    if(snap.complete&&!snap.nodes.isEmpty()){
                        NativePickerProof proof=new NativePickerProof(snap.nodes,snap.parents);
                        int drawers=proof.drawerCount();
                        boolean verified=proof.rootVerified(root);
                        diagnostic+=" root="+verified+" drawers="+drawers+" drawerRequested="+drawerRequested+" rootRequested="+rootRequested;
                        if(!verified){
                            if(previous!=null){previous.recycle();previous=null;}
                            int step=drawers==1&&!rootRequested?2:drawers==0&&!drawerRequested&&!rootRequested?1:0;
                            AccessibilityNodeInfo target=proof.navigationTarget(root,step);
                            if(navigation.ready(target,step,pack,SystemClock.elapsedRealtime(),deadline,deadline)){
                                try(PickerSnapshot latest=new PickerSnapshot(automation)){
                                    if(latest.complete&&!latest.nodes.isEmpty()){
                                        NativePickerProof current=new NativePickerProof(latest.nodes,latest.parents);
                                        AccessibilityNodeInfo actual=current.refreshedNavigationTarget(root,step,target);
                                        if(actual!=null&&SystemClock.elapsedRealtime()<deadline){
                                            if(step==1)drawerRequested=true;else rootRequested=true;
                                            navigation.clear();
                                            // Accept neither an action return value nor a retry as
                                            // proof of navigation. Only the actual destination
                                            // and later returned approved document can pass.
                                            boolean accepted=actual.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                                            android.util.Log.i("StickerBridgeCI","Native picker navigation step "+step+" requested; Android="+accepted);
                                        }else navigation.clear();
                                    }else navigation.clear();
                                }
                            }
                        }else{
                            navigation.clear();
                            NativePickerProof.NativeFile found=proof.uniqueNativeFile(file,true);
                            diagnostic+=" fileProof="+(found!=null);
                            if(found==null){
                                if(previous!=null){previous.recycle();previous=null;}
                            }else{
                                long now=SystemClock.elapsedRealtime();
                                boolean same=previous!=null&&previous.getWindowId()==found.row.getWindowId()&&previous.equals(found.row);
                                if(!same){
                                    if(previous!=null)previous.recycle();
                                    previous=AccessibilityNodeInfo.obtain(found.row);since=now;
                                }else if(FormAssistPolicy.pickerFileStable(true,since,now,deadline,deadline)){
                                    // Exactly one file click; the returned result, authority,
                                    // document identity, grant and bytes remain mandatory.
                                    try(PickerSnapshot latest=new PickerSnapshot(automation)){
                                        NativePickerProof current=new NativePickerProof(latest.nodes,latest.parents);
                                        NativePickerProof.NativeFile actual=latest.complete?current.refreshedNativeFile(root,file,found):null;
                                        if(actual!=null&&SystemClock.elapsedRealtime()<deadline){
                                            assertTrue("verified native file action",actual.row.performAction(AccessibilityNodeInfo.ACTION_CLICK));
                                            return;
                                        }
                                    }
                                    previous.recycle();previous=null;
                                }
                            }
                        }
                    }else{
                        navigation.clear();if(previous!=null){previous.recycle();previous=null;}
                    }
                }
                SystemClock.sleep(250);
            }
            fail("native DocumentsUI proof timed out: "+diagnostic);
        }finally{navigation.clear();if(previous!=null)previous.recycle();}
    }
    private static void actualPickerReturnsFourApprovedDocuments(Context c,Map<String,String> expected,List<String> hashes)throws Exception{
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        UiAutomation automation=inst.getUiAutomation();
        AccessibilityServiceInfo info=automation.getServiceInfo();
        info.flags|=AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
        automation.setServiceInfo(info);
        MainActivity activity=(MainActivity)inst.startActivitySync(new Intent(c,MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
        try{
            for(int p=0;p<4;p++){
                AtomicReference<ActivityResult> result=new AtomicReference<>();
                AtomicReference<ActivityResultLauncher<Intent>> launcher=new AtomicReference<>();
                inst.runOnMainSync(()->{
                    launcher.set(activity.getActivityResultRegistry().register("ci-picker-"+UUID.randomUUID(),
                            new ActivityResultContracts.StartActivityForResult(),result::set));
                    launcher.get().launch(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                });
                try{
                    String file=FormAssistPolicy.FILES[p];
                    assertTrue(LocalFormAssistService.approved(c,p));
                    assertTrue(FormAssistPolicy.pickerAllowed(p,c.getPackageName(),FormAssistPolicy.root(c.getPackageName()),file));
                    selectApprovedFile(automation,FormAssistPolicy.root(c.getPackageName()),file,p);
                    long until=SystemClock.elapsedRealtime()+20000;
                    while(result.get()==null&&SystemClock.elapsedRealtime()<until)SystemClock.sleep(100);
                    ActivityResult returned=result.get();
                    assertNotNull("system picker must return an activity result",returned);
                    assertEquals(Activity.RESULT_OK,returned.getResultCode());
                    Intent data=returned.getData();assertNotNull(data);
                    assertTrue("system picker read grant",(data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0);
                    Uri uri=data.getData();assertNotNull(uri);
                    assertEquals(c.getPackageName()+".approved",uri.getAuthority());
                    assertEquals(expected.get(file),DocumentsContract.getDocumentId(uri));
                    ParcelFileDescriptor fd=c.getContentResolver().openFileDescriptor(uri,"r");assertNotNull(fd);
                    assertEquals(hashes.get(p),hash(new ParcelFileDescriptor.AutoCloseInputStream(fd)));
                    android.util.Log.i("StickerBridgeCI","Native DocumentsUI result and ZIP hash verified "+(p+1)+"/4");
                }finally{inst.runOnMainSync(()->launcher.get().unregister());}
            }
        }finally{inst.runOnMainSync(activity::finish);}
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
            actualPickerReturnsFourApprovedDocuments(c,first,hashes);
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

    /** New creative handoff uses the real Android system chooser, not a fake picker
     * or the production four-pack automation. No LINE page or upload is opened. */
    @Test public void creativePickerResultAndOwnerExistingDraftProtection()throws Exception{
        Context c=InstrumentationRegistry.getInstrumentation().getTargetContext();
        final String pref="ci-owner-draft-"+UUID.randomUUID();
        Context isolated=new ContextWrapper(c){
            @Override public SharedPreferences getSharedPreferences(String n,int mode){return super.getSharedPreferences(pref,mode);}
        };
        try{
            SaleCheckpoint initial=new SaleCheckpoint(isolated);
            assertEquals(0,initial.ownerExistingMask());assertEquals(0,initial.uncertainMask());
            assertFalse(initial.observeEditingCard(0));assertFalse(initial.observeEditingCard(-1));
            assertFalse(initial.ownerReportedExisting(0));assertFalse(initial.ownerReportedExisting(16));
            assertTrue(initial.ownerReportedExisting(15));
            SaleCheckpoint reopened=new SaleCheckpoint(isolated);
            assertEquals(15,reopened.ownerExistingMask());assertEquals(15,reopened.reviewTargets());
            assertEquals(15,reopened.uncertainMask());assertEquals(0,reopened.observedMask());assertEquals(0,reopened.uploadedScreenMask());
            assertEquals(-1,reopened.next(15));assertEquals(0,BatchSalePolicy.eligible(15,15,reopened.uncertainMask(),reopened.observedMask()));
            for(int p=0;p<4;p++){assertTrue(reopened.ownerExisting(p));assertFalse(reopened.beforeFileRequest(p));assertFalse(reopened.ownerVerifiedNoUpload(p));}
            // Editing observation is independent of both full-count and review evidence.
            assertEquals(0,reopened.observedEditingMask());
            assertTrue(reopened.observeEditingCard(0));assertTrue(reopened.observeEditingCard(1));
            SaleCheckpoint distinct=new SaleCheckpoint(isolated);
            assertEquals(3,distinct.observedEditingMask());assertEquals(0,distinct.uploadedScreenMask());
            assertEquals(0,distinct.observedMask());assertEquals(15,distinct.reviewTargets());
            assertFalse(distinct.beforeFileRequest(0));assertFalse(distinct.ownerVerifiedNoUpload(0));
            assertTrue(reopened.observeReview(0));assertEquals(1,reopened.observedMask());assertEquals(14,reopened.reviewTargets());
            assertEquals(2,distinct.observedEditingMask());assertFalse(distinct.observeEditingCard(0));
            assertEquals(15,reopened.ownerExistingMask());assertFalse(reopened.ownerVerifiedNoUpload(0));
        }finally{isolated.getSharedPreferences("sale_checkpoint",Context.MODE_PRIVATE).edit().clear().commit();}
        assertEquals(0,CreativeDraftZipProvider.activeFiles(c,System.currentTimeMillis()).length);
        File folder=new File(c.getCacheDir(),"ci-creative-picker-"+UUID.randomUUID());assertTrue(folder.mkdir());
        File pack=CreativeStaticPack.build(folder,null,CreativeStaticPack.captions("早安\n你好\n謝謝\n晚安\n加油\n辛苦了\n收到\n再見"));
        String digest=CreativeStaticPack.digest(pack);
        assertTrue(CreativeDraftZipProvider.publish(c,pack,8));
        String authority=CreativeDraftZipProvider.authority(c),root=CreativeDraftZipProvider.ROOT_TITLE,file="StickerHeart-8-draft.zip";
        assertFalse("existing four-pack picker must not accept creative root",FormAssistPolicy.pickerAllowed(0,c.getPackageName(),root,file));
        File[] active=CreativeDraftZipProvider.activeFiles(c,System.currentTimeMillis());assertEquals(1,active.length);
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();UiAutomation automation=inst.getUiAutomation();
        AccessibilityServiceInfo info=automation.getServiceInfo();info.flags|=AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;automation.setServiceInfo(info);
        MainActivity activity=(MainActivity)inst.startActivitySync(new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
        AtomicReference<ActivityResult> result=new AtomicReference<>();AtomicReference<ActivityResultLauncher<Intent>> launcher=new AtomicReference<>();
        try{
            inst.runOnMainSync(()->{
                launcher.set(activity.getActivityResultRegistry().register("ci-creative-"+UUID.randomUUID(),
                    new ActivityResultContracts.StartActivityForResult(),result::set));
                launcher.get().launch(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            });
            selectApprovedFile(automation,root,file,0);
            long end=SystemClock.elapsedRealtime()+20000;
            while(result.get()==null&&SystemClock.elapsedRealtime()<end)SystemClock.sleep(100);
            ActivityResult returned=result.get();assertNotNull("new creative system picker result",returned);assertEquals(Activity.RESULT_OK,returned.getResultCode());
            Intent data=returned.getData();assertNotNull(data);assertTrue((data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0);
            Uri uri=data.getData();assertNotNull(uri);assertEquals(authority,uri.getAuthority());assertEquals(active[0].getName(),DocumentsContract.getDocumentId(uri));
            ParcelFileDescriptor fd=c.getContentResolver().openFileDescriptor(uri,"r");assertNotNull(fd);assertEquals(digest,hash(new ParcelFileDescriptor.AutoCloseInputStream(fd)));
            android.util.Log.i("StickerBridgeCI","Native creative DocumentsUI result, isolated authority, read grant and verified ZIP bytes");
        }finally{
            inst.runOnMainSync(()->{if(launcher.get()!=null)launcher.get().unregister();activity.finish();});
            CreativeDraftZipProvider.clear(c);
        }
    }
}
