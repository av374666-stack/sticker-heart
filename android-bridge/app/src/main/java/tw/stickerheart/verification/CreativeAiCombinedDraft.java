package tw.stickerheart.verification;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.*;
import java.util.Collections;

/** Adopt one reviewed AI illustration and eight verified captions, without touching original drafts. */
final class CreativeAiCombinedDraft {
    private CreativeAiCombinedDraft(){}
    static CreativeStaticDraftCodec.Snapshot adopt(CreativeAssetStore assets,CreativeStaticDraftStore drafts,
        CreativeAiProvenance origin,String id,String captions,byte[] png,long now)throws IOException{
        if(!CreativeStaticDraftCodec.validId(id)||png==null||png.length<8||png.length>CreativeAssetStore.IMAGE_LIMIT)
            throw new IOException("combined draft input");
        String text=CreativeAiCaptionPolicy.verify(captions);
        drafts.requireNew(id);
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
        String name="image-"+CreativeStaticPack.digest(new ByteArrayInputStream(png))+".asset";
        // Conservative provenance before saving any user-visible AI output.
        origin.markDraft(id);origin.markAsset(name);
        CreativeAssetStore.Asset image=assets.importOriginal(CreativeAssetStore.Kind.IMAGE,new ByteArrayInputStream(png),CreativeMedia::validateImage);
        if(!name.equals(image.name()))throw new IOException("combined image identity");
        CreativeStaticDraftCodec.Snapshot snapshot=new CreativeStaticDraftCodec.Snapshot(id,text,name,Collections.emptyMap(),now);
        drafts.saveNew(snapshot);
        return drafts.read(id);
    }
    /** Auto-preview is bound to a saved, known-AI draft and its exact generated image. */
    static boolean ready(CreativeStaticDraftStore drafts,CreativeAiProvenance origin,String id,String text,String source){
        if(!CreativeStaticDraftCodec.validId(id)||!origin.draft(id)||!origin.asset(source))return false;
        try{
            CreativeStaticDraftCodec.Snapshot saved=drafts.read(id);
            return saved.overrides.isEmpty()&&saved.text.equals(text)&&saved.source.equals(source)
                &&CreativeAiCaptionPolicy.verify(text).equals(text);
        }catch(IOException|RuntimeException e){return false;}
    }
}
