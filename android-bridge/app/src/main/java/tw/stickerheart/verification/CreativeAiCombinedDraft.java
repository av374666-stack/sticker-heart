package tw.stickerheart.verification;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.*;
import java.util.*;

/** Adopt one reviewed AI illustration and eight verified captions, without touching original drafts. */
final class CreativeAiCombinedDraft {
    private CreativeAiCombinedDraft(){}
    static CreativeStaticDraftCodec.Snapshot adopt(CreativeAssetStore assets,CreativeStaticDraftStore drafts,
        CreativeAiProvenance origin,String id,String captions,byte[] png,long now)throws IOException{
        if(!CreativeStaticDraftCodec.validId(id)||png==null||png.length<8||png.length>CreativeAssetStore.IMAGE_LIMIT)
            throw new IOException("combined draft input");
        String text=CreativeAiCaptionPolicy.verify(captions);
        drafts.requireNew(id);
        validatePng(png);
        String name="image-"+CreativeStaticPack.digest(new ByteArrayInputStream(png))+".asset";
        // Conservative provenance before saving any user-visible AI output.
        origin.markDraft(id);origin.markAsset(name);
        CreativeAssetStore.Asset image=assets.importOriginal(CreativeAssetStore.Kind.IMAGE,new ByteArrayInputStream(png),CreativeMedia::validateImage);
        if(!name.equals(image.name()))throw new IOException("combined image identity");
        CreativeStaticDraftCodec.Snapshot snapshot=new CreativeStaticDraftCodec.Snapshot(id,text,name,Collections.emptyMap(),now);
        drafts.saveNew(snapshot);
        return drafts.read(id);
    }
    private static void validatePng(byte[] png)throws IOException{
        if(png==null||png.length<8||png.length>CreativeAssetStore.IMAGE_LIMIT)throw new IOException("illustration bounds");
        // Enforce actual transparent illustration pixels, not an arbitrary or empty model response.
        byte[] signature={(byte)137,80,78,71,13,10,26,10};
        for(int i=0;i<signature.length;i++)if(png[i]!=signature[i])throw new IOException("combined PNG signature");
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(png,0,png.length,bounds);
        if(bounds.outWidth!=CreativeAiDrawingRenderer.SIZE||bounds.outHeight!=CreativeAiDrawingRenderer.SIZE)throw new IOException("combined illustration bounds");
        Bitmap b=BitmapFactory.decodeByteArray(png,0,png.length);
        if(b==null)throw new IOException("combined illustration decode");
        try{
            if(b.getWidth()!=CreativeAiDrawingRenderer.SIZE||b.getHeight()!=CreativeAiDrawingRenderer.SIZE)throw new IOException("combined illustration size");
            int visible=0,clear=0;
            for(int y=0;y<b.getHeight();y+=4)for(int x=0;x<b.getWidth();x+=4){
                int alpha=b.getPixel(x,y)>>>24;if(alpha>=128)visible++;if(alpha==0)clear++;
            }
            int n=(b.getWidth()/4)*(b.getHeight()/4);
            if(visible<n/100||clear<n/50)throw new IOException("combined illustration alpha");
        }finally{b.recycle();}
    }
    static List<String> validateSeries(List<byte[]> pngs)throws IOException{
        if(pngs==null||pngs.size()!=CreativeAiSeries.COUNT)throw new IOException("series count");
        List<String> names=new ArrayList<>();Set<String> unique=new HashSet<>();
        // All images must validate before any persistent write. Pixel identity, not captions, must differ.
        List<Bitmap> decoded=new ArrayList<>();
        try{
            for(byte[] png:pngs){
                validatePng(png);Bitmap b=BitmapFactory.decodeByteArray(png,0,png.length);
                if(b==null)throw new IOException("series decode");
                decoded.add(b);
                for(int i=0;i<decoded.size()-1;i++)if(b.sameAs(decoded.get(i)))throw new IOException("series duplicate pixels");
                String name="image-"+CreativeStaticPack.digest(new ByteArrayInputStream(png))+".asset";
                if(!unique.add(name))throw new IOException("series duplicate digest");names.add(name);
            }
            return Collections.unmodifiableList(names);
        }finally{for(Bitmap b:decoded)b.recycle();}
    }
    static CreativeStaticDraftCodec.Snapshot adoptSeries(CreativeAssetStore assets,CreativeStaticDraftStore drafts,
        CreativeAiProvenance origin,String id,String captions,List<byte[]> pngs,long now)throws IOException{
        String text=CreativeAiCaptionPolicy.verify(captions);drafts.requireNew(id);
        List<String> names=validateSeries(pngs),labels=CreativeStaticPack.captions(text);
        Map<String,String> overrides=new LinkedHashMap<>();
        List<CreativeAssetStore.Asset> existing=assets.list();Map<String,CreativeAssetStore.Asset> prior=new HashMap<>();
        long total=0;int count=existing.size();
        for(CreativeAssetStore.Asset asset:existing){prior.put(asset.name(),asset);total+=asset.size;}
        for(int i=0;i<names.size();i++){
            CreativeAssetStore.Asset known=prior.get(names.get(i));
            if(known==null){count++;total+=pngs.get(i).length;}
            else try(FileInputStream verified=assets.openVerified(known)){}
        }
        if(count>CreativeAssetStore.COUNT_LIMIT||total>CreativeAssetStore.TOTAL_LIMIT)throw new IOException("series storage capacity");
        origin.markDraft(id);
        for(int i=0;i<names.size();i++){
            String name=names.get(i);origin.markAsset(name);
            CreativeAssetStore.Asset asset=assets.importOriginal(CreativeAssetStore.Kind.IMAGE,new ByteArrayInputStream(pngs.get(i)),CreativeMedia::validateImage);
            if(!name.equals(asset.name()))throw new IOException("series image identity");
            overrides.put(labels.get(i),name);
        }
        CreativeStaticDraftCodec.Snapshot snapshot=new CreativeStaticDraftCodec.Snapshot(id,text,names.get(0),overrides,now);
        drafts.saveNew(snapshot);return drafts.read(id);
    }
    /** Auto-preview is bound to the exact saved, known-AI draft, including all eight distinct sources. */
    static CreativeStaticDraftCodec.Snapshot readySnapshot(CreativeStaticDraftStore drafts,CreativeAiProvenance origin,String id,String text,String source){
        if(!CreativeStaticDraftCodec.validId(id)||!origin.draft(id)||!origin.asset(source))return null;
        try{
            CreativeStaticDraftCodec.Snapshot saved=drafts.read(id);
            if(!saved.text.equals(text)||!saved.source.equals(source)||!CreativeAiCaptionPolicy.verify(text).equals(text))return null;
            if(saved.overrides.isEmpty())return saved;
            List<String> labels=CreativeStaticPack.captions(text);
            if(saved.overrides.size()!=CreativeAiSeries.COUNT||labels.size()!=CreativeAiSeries.COUNT||
                !source.equals(saved.overrides.get(labels.get(0))))return null;
            Set<String> distinct=new HashSet<>();
            for(String label:labels){String name=saved.overrides.get(label);if(name==null||!origin.asset(name)||!distinct.add(name))return null;}
            return saved;
        }catch(IOException|RuntimeException e){return null;}
    }
    static boolean ready(CreativeStaticDraftStore drafts,CreativeAiProvenance origin,String id,String text,String source){
        return readySnapshot(drafts,origin,id,text,source)!=null;
    }
}
