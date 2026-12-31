package tw.stickerheart.verification;

import android.app.Activity;
import android.app.AlertDialog;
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
        // Actual private PNG is decoded into a bounded colour-correct thumbnail;
        // damaged source must not be offered and the original bytes remain untouched.
        File originals=new File(folder,"private-sources");
        CreativeAssetStore thumbnailStore=new CreativeAssetStore(originals);
        Bitmap sourceImage=Bitmap.createBitmap(500,250,Bitmap.Config.ARGB_8888);sourceImage.eraseColor(Color.RED);
        byte[] sourceBytes;
        try{ByteArrayOutputStream bytes=new ByteArrayOutputStream();assertTrue(sourceImage.compress(Bitmap.CompressFormat.PNG,100,bytes));sourceBytes=bytes.toByteArray();}
        finally{sourceImage.recycle();}
        CreativeAssetStore.Asset sourceAsset=thumbnailStore.importOriginal(CreativeAssetStore.Kind.IMAGE,new ByteArrayInputStream(sourceBytes),CreativeMedia::validateImage);
        Map<String,Bitmap> sourceThumbs=CreativeSourcePreview.read(thumbnailStore,thumbnailStore.list());
        Bitmap thumb=sourceThumbs.get(sourceAsset.name());assertNotNull(thumb);
        assertEquals(256,thumb.getWidth());assertEquals(128,thumb.getHeight());assertEquals(Color.RED,thumb.getPixel(100,50));
        CreativeSourcePreview.release(sourceThumbs);assertTrue(thumb.isRecycled());
        try(FileInputStream in=thumbnailStore.openVerified(sourceAsset)){assertArrayEquals(sourceBytes,read(in));}
        try(FileOutputStream out=new FileOutputStream(new File(originals,sourceAsset.name()),true)){out.write(0);}
        Map<String,Bitmap> rejected=CreativeSourcePreview.read(thumbnailStore,thumbnailStore.list());assertTrue(rejected.isEmpty());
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
    private void verifyDistinctAiSeries()throws Exception{
        File root=new File(context().getCacheDir(),"series-test-"+UUID.randomUUID());assertTrue(root.mkdirs());
        CreativeAssetStore assets=new CreativeAssetStore(new File(root,"assets"));
        CreativeStaticDraftStore drafts=new CreativeStaticDraftStore(new File(root,"drafts"));
        CreativeAiProvenance origin=new CreativeAiProvenance(new File(root,"origin"));
        String id=UUID.randomUUID().toString();StringBuilder fixture=new StringBuilder();
        for(int i=1;i<=8;i++){
            if(i>1)fixture.append('\n');
            fixture.append('@').append(i).append("\nE #").append(String.format(Locale.ROOT,"%06x",0x113300+i*0x1000))
                .append(" 200 180 800 820\nR #335577 300 290 700 450\nT #998877 350 700 500 470 650 700\nL #884455 220 530 780 530 12");
        }
        String raw=fixture.toString();List<byte[]> pngs=new ArrayList<>();
        List<List<CreativeAiDrawingPlan.Shape>> plans=CreativeAiSeries.parse(raw);
        assertEquals(8,plans.size());assertTrue(CreativeAiSeries.prompt("系列",CAPTIONS,true,2).contains("@1 至 @8"));
        for(String invalid:new String[]{raw.replace("@8","@7"),raw.substring(0,raw.indexOf("@8")),raw+"\n@9",raw.replaceFirst("#[0-9a-f]{6}","bad")}){
            try{CreativeAiSeries.parse(invalid);fail("invalid series result");}catch(IllegalArgumentException expected){}
        }
        for(List<CreativeAiDrawingPlan.Shape> plan:plans){
            Bitmap image=CreativeAiDrawingRenderer.render(plan);
            try{pngs.add(CreativeAiDrawingRenderer.png(image));}finally{image.recycle();}
        }
        List<byte[]> duplicate=new ArrayList<>(pngs);duplicate.set(7,pngs.get(0));
        try{CreativeAiCombinedDraft.adoptSeries(assets,drafts,origin,id,CAPTIONS,duplicate,1);fail("duplicate pixel series");}
        catch(IOException expected){}
        assertFalse(origin.draft(id));assertTrue(assets.list().isEmpty());
        CreativeStaticDraftCodec.Snapshot saved=CreativeAiCombinedDraft.adoptSeries(assets,drafts,origin,id,CAPTIONS,pngs,2);
        List<String> labels=CreativeStaticPack.captions(CAPTIONS),names=CreativeStaticPackPlan.resolve(labels,saved.source,saved.overrides);
        assertEquals(8,new HashSet<>(names).size());assertEquals(8,saved.overrides.size());
        assertEquals(names,CreativeAiCombinedDraft.validateSeries(pngs));
        for(String name:names)assertTrue(origin.asset(name));
        assertEquals(saved.overrides,CreativeAiCombinedDraft.readySnapshot(drafts,origin,id,CAPTIONS,saved.source).overrides);
        assertNull(CreativeAiCombinedDraft.readySnapshot(drafts,origin,id,CAPTIONS,names.get(1)));
        Bitmap[] bitmaps=new Bitmap[8];
        try{
            for(int i=0;i<8;i++)bitmaps[i]=BitmapFactory.decodeByteArray(pngs.get(i),0,pngs.get(i).length);
            File pack=CreativeStaticPack.buildWithSources(new File(root,"preview"),labels,index->bitmaps[index]);
            CreativeStaticPack.verify(pack,8);
            assertEquals(8,CreativeStaticPackPlan.resolve(labels,saved.source,drafts.read(id).overrides).size());
            // Exact selected slot only. Reject stale/reused/invalid inputs before a new draft exists.
            final int selected=3;
            String description=CreativeAiSingleRevision.prompt(labels.get(selected),"更活潑");
            assertTrue(description.contains(labels.get(selected)));assertTrue(description.contains("更活潑"));
            try{CreativeAiSingleRevision.prompt(labels.get(selected),new String(new char[1001]));fail("oversized brief");}catch(IllegalArgumentException expected){}
            Bitmap replacement=CreativeAiDrawingRenderer.render(CreativeAiDrawingPlan.parse("E #2233AA 200 180 800 820\nR #cc8855 300 290 700 450\nT #998877 350 700 500 470 650 700\nL #884455 220 530 780 530 12"));
            try{
                byte[] revisedPng=CreativeAiDrawingRenderer.png(replacement);
                CreativeStaticDraftCodec.Snapshot stale=new CreativeStaticDraftCodec.Snapshot(saved.id,saved.text,saved.source,saved.overrides,saved.updated+1);
                String rejected=UUID.randomUUID().toString();
                try{CreativeAiSingleRevision.adopt(assets,drafts,origin,stale,rejected,selected,revisedPng,3);fail("stale base");}catch(IOException expected){}
                try{CreativeAiSingleRevision.adopt(assets,drafts,origin,saved,rejected,8,revisedPng,3);fail("bad slot");}catch(IOException expected){}
                try{CreativeAiSingleRevision.adopt(assets,drafts,origin,saved,rejected,selected,pngs.get(selected),3);fail("same image");}catch(IOException expected){}
                try{CreativeAiSingleRevision.adopt(assets,drafts,origin,saved,rejected,selected,pngs.get(0),3);fail("reused image");}catch(IOException expected){}
                try{CreativeAiSingleRevision.adopt(assets,drafts,origin,saved,rejected,selected,new byte[8],3);fail("invalid PNG");}catch(IOException expected){}
                assertFalse(origin.draft(rejected));assertEquals(8,assets.list().size());
                String originalDigest=CreativeStaticPack.digest(pack),newId=UUID.randomUUID().toString();
                CreativeStaticDraftCodec.Snapshot revision=CreativeAiSingleRevision.adopt(assets,drafts,origin,saved,newId,selected,revisedPng,4);
                assertEquals(newId,revision.id);assertEquals(saved.text,revision.text);assertTrue(origin.draft(newId));
                assertTrue(CreativeAiSingleRevision.same(saved,drafts.read(id)));
                List<String> revisedNames=CreativeStaticPackPlan.resolve(labels,revision.source,revision.overrides);
                for(int i=0;i<8;i++)if(i==selected)assertNotEquals(names.get(i),revisedNames.get(i));else assertEquals(names.get(i),revisedNames.get(i));
                assertTrue(origin.asset(revisedNames.get(selected)));assertEquals(9,assets.list().size());
                File revisedPack=CreativeStaticPack.buildWithSources(new File(root,"preview"),labels,index->index==selected?replacement:bitmaps[index]);
                CreativeStaticPack.verify(revisedPack,8);assertEquals(originalDigest,CreativeStaticPack.digest(pack));
                try(ZipFile before=new ZipFile(pack);ZipFile after=new ZipFile(revisedPack)){
                    assertEquals(before.size(),after.size());
                    Enumeration<? extends ZipEntry> entries=before.entries();
                    while(entries.hasMoreElements()){
                        String entry=entries.nextElement().getName();byte[] a,b;
                        try(InputStream in=before.getInputStream(before.getEntry(entry))){a=read(in);}
                        try(InputStream in=after.getInputStream(after.getEntry(entry))){b=read(in);}
                        if(entry.equals("04.png"))assertFalse(Arrays.equals(a,b));else assertArrayEquals("unchanged "+entry,a,b);
                    }
                }
            }finally{replacement.recycle();}

        }finally{for(Bitmap bitmap:bitmaps)if(bitmap!=null)bitmap.recycle();}
        // Only the isolated app cache fixture is used; no live official product or handoff.
    }
    @Test public void reviewedCombinedDraftAutomaticallyPreviewsWithoutOfficialHandoff()throws Exception{
        verifyDistinctAiSeries();
        Context c=context();android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        File assetRoot=new File(c.getNoBackupFilesDir(),"creative-case-assets-v1"),draftRoot=new File(c.getNoBackupFilesDir(),"creative-static-drafts-v1");
        File originRoot=new File(c.getNoBackupFilesDir(),"creative-ai-provenance-v1");
        CreativeAssetStore assets=new CreativeAssetStore(assetRoot);CreativeStaticDraftStore drafts=new CreativeStaticDraftStore(draftRoot);
        CreativeAiProvenance origin=new CreativeAiProvenance(originRoot);
        String id=UUID.randomUUID().toString();Bitmap sample=Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888);
        byte[] png;
        try{
            Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(0xff000000|new Random().nextInt(0xffffff));
            new Canvas(sample).drawCircle(256,256,120,paint);png=CreativeAiDrawingRenderer.png(sample);
        }finally{sample.recycle();}
        String name="image-"+CreativeStaticPack.digest(new ByteArrayInputStream(png))+".asset";
        boolean priorMarker=origin.asset(name);CreativeAssetStore.Asset prior=null;
        for(CreativeAssetStore.Asset a:assets.list())if(a.name().equals(name))prior=a;
        Activity screen=null,unapproved=null;
        int before=CreativeDraftZipProvider.activeFiles(c,System.currentTimeMillis()).length;
        try{
            // Test fixtures validate the actual adoption and rendering pipeline, not AI inference.
            assertFalse(CreativeAiCombinedDraft.ready(drafts,origin,id,CAPTIONS,name));
            try{CreativeAiCombinedDraft.adopt(assets,drafts,origin,id,"不足",png,1000);fail("invalid captions");}catch(IllegalArgumentException expected){}
            assertFalse(origin.draft(id));
            CreativeStaticDraftCodec.Snapshot saved=CreativeAiCombinedDraft.adopt(assets,drafts,origin,id,CAPTIONS,png,1000);
            assertEquals(name,saved.source);assertEquals(CAPTIONS,saved.text);assertTrue(origin.draft(id));assertTrue(origin.asset(name));
            assertTrue(CreativeAiCombinedDraft.ready(drafts,origin,id,CAPTIONS,name));
            assertFalse(CreativeAiCombinedDraft.ready(drafts,origin,id,CAPTIONS+" geändert",name));
            try{CreativeAiCombinedDraft.adopt(assets,drafts,origin,id,CAPTIONS,png,2000);fail("overwrote adopted draft");}catch(IOException expected){}
            assertEquals(1000L,drafts.read(id).updated);
            unapproved=inst.startActivitySync(new Intent(c,CreativeStaticPackActivity.class).putExtra(CreativeStaticPackActivity.DRAFT,CAPTIONS)
                .putExtra(CreativeStaticPackActivity.AUTO_PREVIEW,true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            final Activity blocked=unapproved;
            inst.runOnMainSync(()->{View root=blocked.findViewById(android.R.id.content);assertFalse(find(root,"另存已檢查 ZIP").isEnabled());assertTrue(find(root,"產生貼圖並預覽").isEnabled());blocked.finish();});
            unapproved=null;
            screen=inst.startActivitySync(new Intent(c,CreativeStaticPackActivity.class).putExtra(CreativeStaticPackActivity.DRAFT,saved.text)
                .putExtra(CreativeStaticPackActivity.ASSET_NAME,saved.source).putExtra(CreativeStaticPackActivity.AI_DRAFT_ID,saved.id)
                .putExtra(CreativeStaticPackActivity.AUTO_PREVIEW,true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            final Activity opened=screen;
            java.util.concurrent.atomic.AtomicBoolean ready=new java.util.concurrent.atomic.AtomicBoolean();
            for(int i=0;i<240&&!ready.get();i++){inst.runOnMainSync(()->ready.set(find(opened.findViewById(android.R.id.content),"另存已檢查 ZIP").isEnabled()));if(!ready.get())android.os.SystemClock.sleep(100);}
            assertTrue("automatic verified preview required",ready.get());
            inst.runOnMainSync(()->{
                android.app.AlertDialog dialog=((CreativeStaticPackActivity)opened).showProductDetails(true);assertNotNull(dialog);
                try{
                    View root=dialog.getWindow().getDecorView();
                    assertFalse(((RadioButton)find(root,"未使用 AI")).isEnabled());
                    assertFalse(((RadioButton)find(root,"有使用 AI")).isChecked());
                    assertTrue("official handoff needs explicit action",dialog.isShowing());
                }finally{dialog.dismiss();}
            });
            // The dialog's onShow listener is dispatched on the main thread after show().
            // Allow that dispatch before clicking; verify actual durable readback, not a default dismiss.
            java.util.concurrent.atomic.AtomicReference<AlertDialog> product=new java.util.concurrent.atomic.AtomicReference<>();
            inst.runOnMainSync(()->{
                AlertDialog dialog=((CreativeStaticPackActivity)opened).showProductDetails(false);assertNotNull(dialog);product.set(dialog);
            });
            inst.waitForIdleSync();
            inst.runOnMainSync(()->{
                AlertDialog dialog=product.get();
                View root=dialog.getWindow().getDecorView();List<EditText> fields=new ArrayList<>();collectEdits(root,fields);
                assertEquals(3,fields.size());fields.get(0).setText("本機測試商品");fields.get(1).setText("測試說明");fields.get(2).setText("測試版權");
                ((RadioButton)find(root,"有使用 AI")).performClick();
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            });
            inst.waitForIdleSync();
            CreativeProductStore products=new CreativeProductStore(new File(c.getNoBackupFilesDir(),"creative-product-details-v1"));
            CreativeProductDetails savedProduct=products.read(id);assertNotNull("native product save must persist exact metadata",savedProduct);
            assertEquals("本機測試商品",savedProduct.title);assertEquals("測試說明",savedProduct.description);assertEquals("測試版權",savedProduct.copyright);
            inst.runOnMainSync(()->assertFalse("successful local save dismisses the product dialog",product.get().isShowing()));
            assertTrue(CreativeProductQuickResume.matches(savedProduct,id,savedProduct.pack,8,true));
            assertFalse(CreativeProductQuickResume.matches(savedProduct,id,"pack-"+String.join("",Collections.nCopies(64,"e"))+".zip",8,true));
            java.util.concurrent.atomic.AtomicReference<AlertDialog> quick=new java.util.concurrent.atomic.AtomicReference<>();
            inst.runOnMainSync(()->{
                AlertDialog dialog=((CreativeStaticPackActivity)opened).showQuickResume();assertNotNull(dialog);quick.set(dialog);
            });
            inst.waitForIdleSync();
            inst.runOnMainSync(()->{
                AlertDialog dialog=quick.get();View root=dialog.getWindow().getDecorView();assertNotNull(find(root,"複製商品標題"));
                CheckBox consent=(CheckBox)find(root,CreativeProductQuickResume.CONSENT);assertNotNull(consent);assertFalse(consent.isChecked());
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();assertTrue("fresh rights confirmation required",dialog.isShowing());
            });
            products.save(new CreativeProductDetails(id,savedProduct.pack,8,"已改變的標題",savedProduct.description,savedProduct.copyright,CreativeProductDetails.AI_USED));
            inst.runOnMainSync(()->{
                AlertDialog dialog=quick.get();CheckBox consent=(CheckBox)find(dialog.getWindow().getDecorView(),CreativeProductQuickResume.CONSENT);
                consent.setChecked(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                assertTrue("changed exact product must block even after consent",dialog.isShowing());dialog.dismiss();
            });
            assertEquals(before,CreativeDraftZipProvider.activeFiles(c,System.currentTimeMillis()).length);
        }finally{
            new File(new File(c.getNoBackupFilesDir(),"creative-product-details-v1"),"product-"+id+".bin").delete();
            if(unapproved!=null){final Activity a=unapproved;inst.runOnMainSync(a::finish);}
            if(screen!=null){final Activity a=screen;inst.runOnMainSync(a::finish);inst.waitForIdleSync();}
            new File(draftRoot,"draft-"+id+".bin").delete();new File(originRoot,"draft-"+id+".marker").delete();
            if(prior==null)for(CreativeAssetStore.Asset a:assets.list())if(a.name().equals(name))assets.remove(a);
            if(!priorMarker)new File(originRoot,"asset-"+name+".marker").delete();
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
                assertNotNull(render);assertNotNull(export);assertFalse(export.isEnabled());Button sale=find(root,"準備新創作販售");assertNotNull(sale);assertFalse(sale.isEnabled());render.performClick();
            });
            java.util.concurrent.atomic.AtomicBoolean ready=new java.util.concurrent.atomic.AtomicBoolean(false);
            for(int i=0;i<240&&!ready.get();i++){inst.runOnMainSync(()->ready.set(find(screen.findViewById(android.R.id.content),"另存已檢查 ZIP").isEnabled()));if(!ready.get())android.os.SystemClock.sleep(100);}
            assertTrue("real composed/resized PNG ZIP preview not ready",ready.get());
            inst.runOnMainSync(()->{
                View root=screen.findViewById(android.R.id.content);assertNotNull(find(root,"編輯本張"));
                assertTrue(find(root,"準備新創作販售").isEnabled());assertTrue(find(root,"商品資料／複製").isEnabled());assertTrue(find(root,"製作動態貼圖草稿").isEnabled());
                // Actual native dialog: AI and rights must not be preselected for a new product.
                android.app.AlertDialog dialog=((CreativeStaticPackActivity)screen).showProductDetails(true);
                assertNotNull(dialog);
                try{
                    View form=dialog.getWindow().getDecorView();
                    RadioButton yes=(RadioButton)find(form,"有使用 AI"),no=(RadioButton)find(form,"未使用 AI");
                    assertNotNull(yes);assertNotNull(no);assertFalse(yes.isChecked());assertFalse(no.isChecked());
                    assertNotNull(find(form,"複製商品標題"));assertNotNull(find(form,"複製商品說明"));assertNotNull(find(form,"複製版權聲明"));
                    CheckBox resume=(CheckBox)find(form,"續接 Chrome 目前頁面（已建立或正在編輯官方草稿，不重開管理頁）");
                    assertNotNull(resume);assertFalse(resume.isChecked());
                    Intent chrome=new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(FormAssistPolicy.CHROME,"example.Launcher"))
                        .setData(android.net.Uri.parse("https://example.invalid/some-page")).putExtra("old","private");
                    Intent continuation=CreativeStaticPackActivity.creativeBrowserIntent(chrome,true);
                    assertNotNull(continuation);assertEquals(Intent.ACTION_MAIN,continuation.getAction());assertNull(continuation.getData());
                    assertNull(continuation.getExtras());assertEquals(FormAssistPolicy.CHROME,continuation.getPackage());
                    assertNull(CreativeStaticPackActivity.creativeBrowserIntent(null,true));
                    assertNull(CreativeStaticPackActivity.creativeBrowserIntent(new Intent().setComponent(new ComponentName("other.app","Other")),true));
                    Intent fresh=CreativeStaticPackActivity.creativeBrowserIntent(null,false);
                    assertEquals(Intent.ACTION_VIEW,fresh.getAction());assertEquals(FormAssistPolicy.MANAGER_ENTRY,fresh.getDataString());
                    Button approval=dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE);
                    assertNotNull(approval);approval.performClick();
                    assertTrue("blank/unconfirmed product must not proceed",dialog.isShowing());
                }finally{dialog.dismiss();}
            });
        }finally{inst.runOnMainSync(screen::finish);}
    }

    private static void collectEdits(View view,List<EditText> result){
        if(view instanceof EditText)result.add((EditText)view);
        else if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++)collectEdits(g.getChildAt(i),result);}
    }
    private static EditText findEdit(View view){
        if(view instanceof EditText)return (EditText)view;
        if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++){EditText e=findEdit(g.getChildAt(i));if(e!=null)return e;}}
        return null;
    }
    @Test public void privateDraftAtomicReadbackAndCorruptionNeverOverwrites()throws Exception{
        File folder=new File(context().getCacheDir(),"draft-store-"+UUID.randomUUID());
        CreativeStaticDraftStore drafts=new CreativeStaticDraftStore(folder);
        String first=UUID.randomUUID().toString(),second=UUID.randomUUID().toString();
        String image="image-"+String.format(Locale.ROOT,"%064d",1)+".asset";
        String ink="ink-"+String.format(Locale.ROOT,"%064d",2)+".asset";
        Map<String,String> sources=new HashMap<>();sources.put("你好",ink);sources.put("謝謝","");
        CreativeStaticDraftCodec.Snapshot a=new CreativeStaticDraftCodec.Snapshot(first,CAPTIONS,image,sources,100L);
        drafts.save(a);drafts.save(new CreativeStaticDraftCodec.Snapshot(second,"未完成文字草稿","",Collections.emptyMap(),200L));
        CreativeStaticDraftStore reopened=new CreativeStaticDraftStore(folder);
        CreativeStaticDraftCodec.Snapshot r=reopened.read(first);
        assertEquals(CAPTIONS,r.text);assertEquals(image,r.source);assertEquals(sources,r.overrides);
        assertEquals(second,reopened.catalog().drafts.get(0).id);
        String changed=CAPTIONS+"\n未完成";
        reopened.save(new CreativeStaticDraftCodec.Snapshot(first,changed,image,sources,300L));
        assertEquals(changed,drafts.read(first).text);assertEquals("未完成文字草稿",drafts.read(second).text);
        File record=new File(folder,"draft-"+first+".bin");try(FileOutputStream out=new FileOutputStream(record,true)){out.write(7);}
        byte[] corrupted;try(InputStream in=new FileInputStream(record)){corrupted=read(in);}
        try{reopened.read(first);fail("corrupted draft read");}catch(IOException expected){}
        try{reopened.save(a);fail("corrupted draft overwritten");}catch(IOException expected){}
        try(InputStream in=new FileInputStream(record)){assertArrayEquals(corrupted,read(in));}
        assertEquals(1,reopened.catalog().unreadable);assertEquals(second,reopened.catalog().drafts.get(0).id);
        byte[] encoded=CreativeStaticDraftCodec.encode(a);
        try{CreativeStaticDraftCodec.decode(new ByteArrayInputStream(encoded),second);fail("cross-record identity accepted");}catch(IOException expected){}
        try{new CreativeStaticDraftCodec.Snapshot(first,CAPTIONS,"../private",sources,0);fail("invalid source accepted");}catch(IllegalArgumentException expected){}
        // Product details stay separate from the legacy draft and four-pack vault.
        File products=new File(folder,"products");CreativeProductStore productStore=new CreativeProductStore(products);
        String pack="pack-"+String.format(Locale.ROOT,"%064d",3)+".zip",otherPack="pack-"+String.format(Locale.ROOT,"%064d",4)+".zip";
        assertNull(productStore.read(first));assertNull(productStore.read(second));
        CreativeProductDetails details=new CreativeProductDetails(first,pack,8,"早安貼圖","每天問候","© Own Artist",CreativeProductDetails.AI_USED);
        productStore.save(details);CreativeProductStore reopenedProduct=new CreativeProductStore(products);
        assertEquals(details,reopenedProduct.read(first));assertNull(reopenedProduct.read(second));
        assertTrue(details.matches(first,pack,8));assertFalse(details.matches(first,otherPack,8));
        assertFalse(details.matches(second,pack,8));assertFalse(details.matches(first,pack,16));
        try{new CreativeProductDetails(first,pack,8,"早安貼圖","說明","版權",-1);fail("unknown AI declaration accepted");}catch(IllegalArgumentException expected){}
        try{new CreativeProductDetails(first,pack,8," ","說明","版權",0);fail("empty title accepted");}catch(IllegalArgumentException expected){}
        assertFalse(CreativeProductDetails.validText("title\nextra",40,false));
        assertFalse(CreativeProductDetails.validText("bad"+(char)0,40,false));
        assertTrue(CreativeProductDetails.validText("兩行\n說明",160,true));
        byte[] productBytes=CreativeProductDetails.encode(details);
        try{CreativeProductDetails.decode(new ByteArrayInputStream(productBytes),second);fail("cross-draft metadata accepted");}catch(IOException expected){}
        File productRecord=new File(products,"product-"+first+".bin");try(FileOutputStream out=new FileOutputStream(productRecord,true)){out.write(1);}
        byte[] damaged;try(FileInputStream in=new FileInputStream(productRecord)){damaged=read(in);}
        try{reopenedProduct.save(details);fail("corrupted product record overwritten");}catch(IOException expected){}
        try(FileInputStream in=new FileInputStream(productRecord)){assertArrayEquals(damaged,read(in));}
        // Existing legacy draft bytes are not modified by product sidecar writes.
        assertEquals("未完成文字草稿",drafts.read(second).text);
    }
    @Test public void actualNativeDraftSaveAndResumeAfterActivityExit()throws Exception{
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        File folder=new File(context().getNoBackupFilesDir(),"creative-static-drafts-v1");
        CreativeStaticDraftStore drafts=new CreativeStaticDraftStore(folder);
        String id=UUID.randomUUID().toString();
        String image="image-"+String.format(Locale.ROOT,"%064d",71)+".asset";
        String ink="ink-"+String.format(Locale.ROOT,"%064d",72)+".asset";
        Map<String,String> overrides=new HashMap<>();overrides.put("你好",ink);overrides.put("謝謝","");
        drafts.save(new CreativeStaticDraftCodec.Snapshot(id,CAPTIONS,image,overrides,100));
        String edited=CAPTIONS+"\n未完成的第九張";
        CreativeStaticPackActivity screen=(CreativeStaticPackActivity)inst.startActivitySync(new Intent(context(),CreativeStaticPackActivity.class)
            .putExtra(CreativeStaticPackActivity.DRAFT,"新草稿").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            inst.runOnMainSync(()->{
                View root=screen.findViewById(android.R.id.content);
                assertNotNull(find(root,"續接已存草稿"));assertNotNull(find(root,"保存本機創作草稿"));
                screen.resumeSavedDraft(id);assertEquals(CAPTIONS,findEdit(root).getText().toString());
                assertFalse(find(root,"另存已檢查 ZIP").isEnabled());
                findEdit(root).setText(edited);find(root,"保存本機創作草稿").performClick();
            });
            assertEquals(edited,drafts.read(id).text);assertEquals(overrides,drafts.read(id).overrides);
        }finally{inst.runOnMainSync(screen::finish);}
        inst.waitForIdleSync();
        CreativeStaticPackActivity reopened=(CreativeStaticPackActivity)inst.startActivitySync(new Intent(context(),CreativeStaticPackActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            inst.runOnMainSync(()->{
                View root=reopened.findViewById(android.R.id.content);
                reopened.resumeSavedDraft(id);assertEquals(edited,findEdit(root).getText().toString());
                assertFalse("restored draft cannot export stale ZIP",find(root,"另存已檢查 ZIP").isEnabled());
            });
            assertEquals(image,drafts.read(id).source);
        }finally{inst.runOnMainSync(reopened::finish);}
    }

    private static String onlyDocument(Context c,String authority,String root,String expectedName)throws Exception{
        android.net.Uri child=android.provider.DocumentsContract.buildChildDocumentsUri(authority,root);
        String[] cols={android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME};
        try(android.database.Cursor cursor=c.getContentResolver().query(child,cols,null,null,null)){
            assertNotNull(cursor);assertEquals(1,cursor.getCount());assertTrue(cursor.moveToFirst());
            assertEquals(expectedName,cursor.getString(1));return cursor.getString(0);
        }
    }
    private static void deniedRead(Context c,android.net.Uri uri)throws Exception{
        try(android.os.ParcelFileDescriptor fd=c.getContentResolver().openFileDescriptor(uri,"r")){if(fd!=null)fail("inactive or modified document opened");}
        catch(FileNotFoundException|SecurityException expected){}
    }
    @Test public void creativeHandoffProviderStrictReadOnlyIsolatedFromOriginal()throws Exception{
        Context c=context();long now=System.currentTimeMillis();
        assertEquals(0,ApprovedZipProvider.activeFiles(c,now).length);assertEquals(0,CreativeDraftZipProvider.activeFiles(c,now).length);
        File folder=new File(c.getCacheDir(),"creative-handoff-test-"+UUID.randomUUID());assertTrue(folder.mkdirs());
        File pack=CreativeStaticPack.build(folder,null,CreativeStaticPack.captions(CAPTIONS));
        String hash=CreativeStaticPack.digest(pack),originalAuthority=c.getPackageName()+".approved",creativeAuthority=CreativeDraftZipProvider.authority(c);
        boolean originalPublished=false;
        try{
            assertTrue(ApprovedZipProvider.publish(c,Collections.singletonList(pack),Collections.singletonList("fixture-original"),Collections.singletonList(hash)));originalPublished=true;
            String original=onlyDocument(c,originalAuthority,ApprovedZipProvider.ROOT,"fixture-original.zip");
            assertNotEquals(originalAuthority,creativeAuthority);
            assertTrue(CreativeDraftZipProvider.publish(c,pack,8));
            String id=onlyDocument(c,creativeAuthority,CreativeDraftZipProvider.ROOT,"StickerHeart-8-draft.zip");
            assertEquals(original,onlyDocument(c,originalAuthority,ApprovedZipProvider.ROOT,"fixture-original.zip"));
            android.net.Uri doc=android.provider.DocumentsContract.buildDocumentUri(creativeAuthority,id);
            try(android.os.ParcelFileDescriptor fd=c.getContentResolver().openFileDescriptor(doc,"r")){
                assertNotNull(fd);try(InputStream in=new android.os.ParcelFileDescriptor.AutoCloseInputStream(fd)){assertEquals(hash,CreativeStaticPack.digest(in));}
            }
            try(android.os.ParcelFileDescriptor fd=c.getContentResolver().openFileDescriptor(doc,"w")){fail("creative write mode accepted");}
            catch(FileNotFoundException|SecurityException|UnsupportedOperationException expected){}
            assertFalse("wrong sticker count must not replace approved copy",CreativeDraftZipProvider.publish(c,pack,16));
            assertEquals(id,onlyDocument(c,creativeAuthority,CreativeDraftZipProvider.ROOT,"StickerHeart-8-draft.zip"));
            File[] staged=CreativeDraftZipProvider.activeFiles(c,System.currentTimeMillis());assertEquals(1,staged.length);
            try(FileOutputStream out=new FileOutputStream(staged[0],true)){out.write(1);}
            deniedRead(c,doc);
            assertTrue(CreativeDraftZipProvider.publish(c,pack,8));
            String replacement=onlyDocument(c,creativeAuthority,CreativeDraftZipProvider.ROOT,"StickerHeart-8-draft.zip");
            assertNotEquals(id,replacement);deniedRead(c,doc);
            File replacementFile=CreativeDraftZipProvider.activeFiles(c,System.currentTimeMillis())[0];
            assertTrue(replacementFile.setLastModified(System.currentTimeMillis()-ApprovedHandoff.TTL_MS-1000));
            android.net.Uri expired=android.provider.DocumentsContract.buildDocumentUri(creativeAuthority,replacement);deniedRead(c,expired);
            assertEquals(0,CreativeDraftZipProvider.activeFiles(c,System.currentTimeMillis()).length);
            // Expiry and explicit withdrawal affect only the new creative copy.
            CreativeDraftZipProvider.clear(c);assertEquals(original,onlyDocument(c,originalAuthority,ApprovedZipProvider.ROOT,"fixture-original.zip"));
            CreativeStaticPack.verify(pack,8);assertEquals(hash,CreativeStaticPack.digest(pack));
        }finally{CreativeDraftZipProvider.clear(c);if(originalPublished)ApprovedZipProvider.clear(c);}
    }

    @Test public void actualAnimatedApngPixelsZipAndNativePreview()throws Exception{
        Context c=context();
        File originals=new File(c.getCacheDir(),"creative-static-preview-v1");
        File source=CreativeStaticPack.build(originals,null,CreativeStaticPack.captions(CAPTIONS));
        String sourceHash=CreativeStaticPack.digest(source);
        File output=new File(c.getCacheDir(),"animated-test-"+UUID.randomUUID());
        assertFalse(CreativeAnimatedPack.supported(40));assertTrue(CreativeAnimatedPack.supported(24));
        File pack=CreativeAnimatedPack.build(source,8,output);
        CreativeAnimatedPack.verify(pack,8);
        assertEquals(sourceHash,CreativeStaticPack.digest(source));
        try(ZipFile zip=new ZipFile(pack);ZipFile old=new ZipFile(source)){
            assertEquals(10,zip.size());
            for(int i=1;i<=9;i++){
                String name=i<=8?String.format(Locale.ROOT,"%02d.png",i):"main.png";
                byte[] data;try(InputStream in=zip.getInputStream(zip.getEntry(name))){data=read(in);}
                int w=i<=8?320:240,h=i<=8?270:240;
                List<int[]> frames=CreativeAnimatedPack.readFrames(data,w,h,true);
                assertEquals(5,frames.size());assertFalse(Arrays.equals(frames.get(0),frames.get(1)));
                assertFalse(Arrays.equals(frames.get(1),frames.get(2)));assertEquals(0,frames.get(0)[0]);
                assertTrue(data.length<1000000);
                Bitmap defaultImage=BitmapFactory.decodeByteArray(data,0,data.length);assertNotNull(defaultImage);
                try{assertEquals(w,defaultImage.getWidth());assertEquals(h,defaultImage.getHeight());}finally{defaultImage.recycle();}
                byte[] corrupt=data.clone();corrupt[corrupt.length-1]^=1;
                try{CreativeAnimatedPack.readFrames(corrupt,w,h,false);fail("corrupt CRC accepted");}catch(IOException expected){}
            }
            try(InputStream a=zip.getInputStream(zip.getEntry("tab.png"));InputStream b=old.getInputStream(old.getEntry("tab.png"))){assertArrayEquals(read(a),read(b));}
        }
        // The optional AI reference is exactly one selected, verified source image, never the archive.
        try(ZipFile original=new ZipFile(source)){
            for(int index:new int[]{0,1,8}){
                Bitmap reference=CreativeAnimatedPack.motionReference(source,8,index);
                String entry=index<8?String.format(Locale.ROOT,"%02d.png",index+1):"main.png";
                try(InputStream in=original.getInputStream(original.getEntry(entry))){
                    byte[] bytes=read(in);Bitmap expected=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
                    assertNotNull(expected);
                    try{assertTrue("exact selected reference pixels",expected.sameAs(reference));}
                    finally{expected.recycle();}
                }finally{reference.recycle();}
            }
        }
        try{CreativeAnimatedPack.motionReference(source,8,9);fail("reference selection");}catch(IOException expected){}
        try{CreativeMotionPlan.prompt("",false);fail("blank text without consent");}catch(IllegalArgumentException expected){}
        assertTrue(CreativeMotionPlan.prompt("",true).contains("參考圖"));
        assertTrue(CreativeMotionPlan.prompt("輕快",false).contains("不使用任何圖像"));
        Bitmap recycledReference=Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888);recycledReference.recycle();
        try{CreativeAiNano.motion("",recycledReference);fail("recycled reference reached model");}catch(IllegalArgumentException expected){}
        File damagedReference=new File(output,source.getName());
        try(FileInputStream in=new FileInputStream(source);FileOutputStream out=new FileOutputStream(damagedReference)){
            byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);out.write(1);
        }
        try{CreativeAnimatedPack.motionReference(damagedReference,8,0);fail("damaged reference");}catch(IOException expected){}
        finally{assertTrue(damagedReference.delete());}
        // Bounded model-shaped data and all local motion presets must produce real, distinct decoded frames.
        CreativeMotionPlan custom=CreativeMotionPlan.parse("0,0,100\n-8,4,95\n4,-6,88\n8,2,93\n0,0,100");
        assertEquals(-8,custom.x(1));assertEquals(88,custom.scale(2));
        for(String invalid:new String[]{"0,0,100","9,0,100\n10,0,100\n0,0,90\n0,0,95\n0,0,100",
            "0,0,100\n0,0,100\n0,0,90\n0,0,95\n0,0,100",
            "0,0,100\n0,0,87\n0,0,90\n0,0,95\n0,0,100","junk\n0,0,100\n0,0,90\n0,0,95\n0,0,100"}){
            try{CreativeMotionPlan.parse(invalid);fail("invalid motion accepted");}catch(IllegalArgumentException expected){}
        }
        Bitmap sample=Bitmap.createBitmap(100,80,Bitmap.Config.ARGB_8888);
        try{
            Paint bright=new Paint();bright.setColor(Color.RED);new Canvas(sample).drawRect(20,15,80,65,bright);
            Set<String> motionDigests=new HashSet<>();
            for(CreativeMotionPlan plan:new CreativeMotionPlan[]{CreativeMotionPlan.BOUNCE,CreativeMotionPlan.SWAY,CreativeMotionPlan.PULSE,custom}){
                byte[] encoded=CreativeAnimatedPack.animate(sample,320,270,plan);
                assertTrue(motionDigests.add(CreativeStaticPack.digest(new ByteArrayInputStream(encoded))));
                List<int[]> decoded=CreativeAnimatedPack.readFrames(encoded,320,270,true);
                assertEquals(5,decoded.size());for(int i=1;i<5;i++)assertFalse(Arrays.equals(decoded.get(i-1),decoded.get(i)));
                assertEquals(Color.RED,sample.getPixel(50,40));
            }
        }finally{sample.recycle();}
        Set<String> beforeMotionPreview=new HashSet<>(Arrays.asList(output.list()));
        List<Bitmap> motionPreview=CreativeAnimatedPack.previewMotion(source,8,0,custom);
        List<Bitmap> mainPreview=Collections.emptyList();
        File customPack;
        try{
            mainPreview=CreativeAnimatedPack.previewMotion(source,8,8,custom);
            assertEquals(beforeMotionPreview,new HashSet<>(Arrays.asList(output.list())));
            assertEquals(sourceHash,CreativeStaticPack.digest(source));
            customPack=CreativeAnimatedPack.build(source,8,output,custom);
            assertNotEquals(pack.getName(),customPack.getName());CreativeAnimatedPack.verify(customPack,8);
            for(int index:new int[]{0,8}){
                List<Bitmap> alternateFrames=CreativeAnimatedPack.preview(customPack,8,index);
                List<Bitmap> before=index==0?motionPreview:mainPreview;
                try{
                    assertEquals(5,alternateFrames.size());assertEquals(5,before.size());
                    for(int i=0;i<5;i++)assertTrue("preview must equal the adopted APNG pixels",before.get(i).sameAs(alternateFrames.get(i)));
                }finally{for(Bitmap frame:alternateFrames)frame.recycle();}
            }
        }finally{for(Bitmap frame:motionPreview)frame.recycle();for(Bitmap frame:mainPreview)frame.recycle();}
        try{CreativeAnimatedPack.previewMotion(source,8,9,custom);fail("invalid preview slot");}catch(IOException expected){}
        try{CreativeAnimatedPack.previewMotion(source,8,0,null);fail("missing motion plan");}catch(IOException expected){}
        assertEquals(sourceHash,CreativeStaticPack.digest(source));
        try{CreativeAnimatedPack.build(source,32,output);fail("unsupported count");}catch(IOException expected){}
        // Distinct animated SAF root exposes only verified APNG copies, never the static or original four-pack root.
        String animatedAuthority=CreativeAnimatedDraftZipProvider.authority(c);
        String animatedDigest=CreativeStaticPack.digest(pack);
        Set<String> priorStatic=new HashSet<>();for(File file:CreativeDraftZipProvider.activeFiles(c,System.currentTimeMillis()))priorStatic.add(file.getName());
        try{
            assertFalse(CreativeAnimatedDraftZipProvider.publish(c,source,8));
            assertTrue(CreativeAnimatedDraftZipProvider.publish(c,pack,8));
            String animatedDocument=onlyDocument(c,animatedAuthority,CreativeAnimatedDraftZipProvider.ROOT,"StickerHeart-animated-8-draft.zip");
            assertFalse(FormAssistPolicy.pickerAllowed(0,c.getPackageName(),CreativeAnimatedDraftZipProvider.ROOT_TITLE,"StickerHeart-animated-8-draft.zip"));
            android.net.Uri exact=android.provider.DocumentsContract.buildDocumentUri(animatedAuthority,animatedDocument);
            try(InputStream in=c.getContentResolver().openInputStream(exact)){assertNotNull(in);assertEquals(animatedDigest,CreativeStaticPack.digest(in));}
            try(android.os.ParcelFileDescriptor fd=c.getContentResolver().openFileDescriptor(exact,"w")){if(fd!=null)fail("animated ZIP writable");}
            catch(FileNotFoundException|SecurityException expected){}
            assertFalse(CreativeAnimatedDraftZipProvider.publish(c,source,8));
            assertEquals(animatedDocument,onlyDocument(c,animatedAuthority,CreativeAnimatedDraftZipProvider.ROOT,"StickerHeart-animated-8-draft.zip"));
            File active=CreativeAnimatedDraftZipProvider.activeFiles(c,System.currentTimeMillis())[0];assertTrue(active.setLastModified(System.currentTimeMillis()-ApprovedHandoff.TTL_MS-1000));
            deniedRead(c,exact);
        }finally{CreativeAnimatedDraftZipProvider.clear(c);}
        Set<String> remainingStatic=new HashSet<>();for(File file:CreativeDraftZipProvider.activeFiles(c,System.currentTimeMillis()))remainingStatic.add(file.getName());
        assertEquals(priorStatic,remainingStatic);assertEquals(sourceHash,CreativeStaticPack.digest(source));
        try(FileOutputStream append=new FileOutputStream(pack,true)){append.write(1);}
        try{CreativeAnimatedPack.verify(pack,8);fail("changed ZIP accepted");}catch(IOException expected){}
        assertFalse(CreativeAnimatedDraftZipProvider.publish(c,pack,8));
        android.app.Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        String draftId=UUID.randomUUID().toString();
        File draftRoot=new File(c.getNoBackupFilesDir(),"creative-static-drafts-v1");
        CreativeStaticDraftStore drafts=new CreativeStaticDraftStore(draftRoot);
        drafts.save(new CreativeStaticDraftCodec.Snapshot(draftId,CAPTIONS,"",Collections.emptyMap(),System.currentTimeMillis()));
        CreativeProductDetails animatedDetails=new CreativeProductDetails(draftId,pack.getName(),8,"動態標題","動態說明","© Own Artist",CreativeProductDetails.AI_USED);
        assertFalse(animatedDetails.matches(draftId,source.getName(),8));assertTrue(animatedDetails.matches(draftId,pack.getName(),8));
        try{new CreativeProductDetails(draftId,pack.getName(),32,"動態標題","動態說明","© Own Artist",0);fail("animated product count mismatch");}catch(IllegalArgumentException expected){}
        Activity screen=inst.startActivitySync(new Intent(c,CreativeAnimatedPackActivity.class)
            .putExtra(CreativeAnimatedPackActivity.SOURCE,source.getName()).putExtra(CreativeAnimatedPackActivity.COUNT,8)
            .putExtra(CreativeAnimatedPackActivity.DRAFT_ID,draftId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{
            // Native consent is off by default; empty text cannot silently send the selected image.
            Bitmap referenceUi=CreativeAnimatedPack.motionReference(source,8,0);
            java.util.concurrent.atomic.AtomicReference<AlertDialog> referenceDialog=new java.util.concurrent.atomic.AtomicReference<>();
            inst.runOnMainSync(()->{
                View root=screen.findViewById(android.R.id.content);
                assertFalse(find(root,"另存動態 ZIP").isEnabled());assertFalse(find(root,"播放本張動畫").isEnabled());
                assertTrue(find(root,"選擇動態方式").isEnabled());assertTrue(find(root,"AI 自主編排動態").isEnabled());
                AlertDialog d=((CreativeAnimatedPackActivity)screen).reviewMotionReference(0,referenceUi);
                assertNotNull(d);referenceDialog.set(d);
            });
            inst.waitForIdleSync();
            inst.runOnMainSync(()->{
                AlertDialog d=referenceDialog.get();View form=d.getWindow().getDecorView();
                CheckBox visual=(CheckBox)find(form,"同意使用上方這張圖片作為本機AI參考");
                assertNotNull(visual);assertFalse(visual.isChecked());
                assertTrue(d.getButton(AlertDialog.BUTTON_POSITIVE).performClick());
                assertTrue("no prompt and no consent must not invoke AI",d.isShowing());d.dismiss();
            });
            inst.waitForIdleSync();assertTrue("cancel releases private bitmap",referenceUi.isRecycled());
            inst.runOnMainSync(()->assertTrue(find(screen.findViewById(android.R.id.content),"產生動態 APNG 與 ZIP").performClick()));
            java.util.concurrent.atomic.AtomicBoolean ready=new java.util.concurrent.atomic.AtomicBoolean(false);
            for(int i=0;i<600&&!ready.get();i++){
                inst.runOnMainSync(()->ready.set(find(screen.findViewById(android.R.id.content),"另存動態 ZIP").isEnabled()));
                if(!ready.get())android.os.SystemClock.sleep(100);
            }
            assertTrue("actual decoded animation failed to load",ready.get());
            inst.runOnMainSync(()->{
                View root=screen.findViewById(android.R.id.content);
                assertTrue(find(root,"播放本張動畫").performClick());
                assertTrue(find(root,"動態商品資料／複製").isEnabled());assertTrue(find(root,"準備動態貼圖販售").isEnabled());
                android.app.AlertDialog dialog=((CreativeAnimatedPackActivity)screen).showAnimatedProduct(true);assertNotNull(dialog);
                try{
                    View form=dialog.getWindow().getDecorView();
                    RadioButton yes=(RadioButton)find(form,"有使用 AI"),no=(RadioButton)find(form,"未使用 AI");
                    assertNotNull(yes);assertNotNull(no);assertFalse(yes.isChecked());assertFalse(no.isChecked());
                    assertNotNull(find(form,"複製動態商品說明"));
                    dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
                    assertTrue("blank or unchecked animated product must not hand off",dialog.isShowing());
                }finally{dialog.dismiss();}
            });
            // Simulate an adopted model result marker, not inference. Only the exact animated ZIP is marked.
            CreativeAiProvenance origin=new CreativeAiProvenance(c);
            File marker=new File(new File(c.getNoBackupFilesDir(),"creative-ai-provenance-v1"),"animated-"+pack.getName()+".marker");
            boolean priorMarker=origin.animated(pack.getName());
            try{
                origin.markAnimated(pack.getName());assertTrue(origin.animated(pack.getName()));
                assertFalse(origin.animated(customPack.getName()));assertFalse(origin.draft(draftId));
                inst.runOnMainSync(()->{
                    android.app.AlertDialog dialog=((CreativeAnimatedPackActivity)screen).showAnimatedProduct(false);assertNotNull(dialog);
                    try{View form=dialog.getWindow().getDecorView();RadioButton no=(RadioButton)find(form,"未使用 AI");
                        assertNotNull(no);assertFalse("AI animation must require honest disclosure",no.isEnabled());
                    }finally{dialog.dismiss();}
                });
                CreativeProductStore animatedProducts=new CreativeProductStore(new File(c.getNoBackupFilesDir(),"creative-animated-product-details-v1"));
                animatedProducts.save(new CreativeProductDetails(draftId,pack.getName(),8,"動態測試標題","動態測試說明","動態測試版權",CreativeProductDetails.AI_NOT_USED));
                inst.runOnMainSync(()->assertNull("known AI must not resume older incompatible product",((CreativeAnimatedPackActivity)screen).showQuickResume()));
                animatedProducts.save(new CreativeProductDetails(draftId,pack.getName(),8,"動態測試標題","動態測試說明","動態測試版權",CreativeProductDetails.AI_USED));
                java.util.concurrent.atomic.AtomicReference<AlertDialog> animatedQuick=new java.util.concurrent.atomic.AtomicReference<>();
                inst.runOnMainSync(()->{
                    AlertDialog dialog=((CreativeAnimatedPackActivity)screen).showQuickResume();assertNotNull(dialog);animatedQuick.set(dialog);
                });
                inst.waitForIdleSync();
                inst.runOnMainSync(()->{
                    AlertDialog dialog=animatedQuick.get();
                    try{
                        CheckBox consent=(CheckBox)find(dialog.getWindow().getDecorView(),CreativeProductQuickResume.CONSENT);
                        assertNotNull(consent);assertFalse(consent.isChecked());
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();assertTrue(dialog.isShowing());
                    }finally{dialog.dismiss();}
                });
                assertFalse("animation AI must not mark original static draft",origin.draft(draftId));
            }finally{if(!priorMarker)marker.delete();}
            assertEquals(sourceHash,CreativeStaticPack.digest(source));
        }finally{inst.runOnMainSync(screen::finish);new File(draftRoot,"draft-"+draftId+".bin").delete();
            new File(new File(c.getNoBackupFilesDir(),"creative-animated-product-details-v1"),"product-"+draftId+".bin").delete();}

    }
}


