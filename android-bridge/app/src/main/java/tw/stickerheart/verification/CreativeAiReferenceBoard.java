package tw.stickerheart.verification;

import android.graphics.*;
import java.io.*;
import java.util.*;

/** A bounded, private, previewable projection of only the explicitly selected still sources.
 * The exact same in-memory bitmap is passed to the local model after consent.
 */
final class CreativeAiReferenceBoard {
    static final int MAX=4,MIN=2,TILE=384;
    private CreativeAiReferenceBoard(){}
    static List<CreativeAssetStore.Asset> checked(List<CreativeAssetStore.Asset> chosen){
        if(chosen==null||chosen.size()<MIN||chosen.size()>MAX)throw new IllegalArgumentException("reference count");
        Set<String> seen=new HashSet<>();List<CreativeAssetStore.Asset> copy=new ArrayList<>();
        for(CreativeAssetStore.Asset asset:chosen){
            if(asset==null||(asset.kind!=CreativeAssetStore.Kind.IMAGE&&asset.kind!=CreativeAssetStore.Kind.INK)||
                asset.digest==null||!asset.digest.matches("[0-9a-f]{64}")||asset.size<1||asset.size>asset.kind.limit||
                !seen.add(asset.name()))throw new IllegalArgumentException("reference identity");
            copy.add(asset);
        }
        return Collections.unmodifiableList(copy);
    }
    static Bitmap build(CreativeAssetStore store,List<CreativeAssetStore.Asset> chosen)throws IOException{
        List<CreativeAssetStore.Asset> sources=checked(chosen);
        Bitmap result=Bitmap.createBitmap(2*TILE,((sources.size()+1)/2)*TILE,Bitmap.Config.ARGB_8888);
        try{
            Canvas canvas=new Canvas(result);canvas.drawColor(0xffe9e9e9);
            Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
            for(int i=0;i<sources.size();i++){
                CreativeAssetStore.Asset asset=sources.get(i);Bitmap source=null;
                int left=i%2*TILE,top=i/2*TILE;
                try(FileInputStream in=store.openVerified(asset)){
                    source=asset.kind==CreativeAssetStore.Kind.IMAGE?LocalCreativeOcr.decode(in):
                        CreativeInkRenderer.bitmap(CreativeInkDocument.decode(in));
                    if(source==null||source.getWidth()<1||source.getHeight()<1)throw new IOException("reference decode");
                    paint.setColor(Color.WHITE);
                    canvas.drawRect(left+6,top+6,left+TILE-6,top+TILE-6,paint);
                    paint.setColor(0xff222222);paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextSize(24);
                    canvas.drawText(Integer.toString(i+1),left+16,top+32,paint);
                    RectF region=new RectF(left+12,top+44,left+TILE-12,top+TILE-12);
                    float scale=Math.min(region.width()/source.getWidth(),region.height()/source.getHeight());
                    float w=source.getWidth()*scale,h=source.getHeight()*scale;
                    canvas.drawBitmap(source,null,new RectF(region.centerX()-w/2,region.centerY()-h/2,
                        region.centerX()+w/2,region.centerY()+h/2),paint);
                }finally{if(source!=null)source.recycle();}
            }
            return result;
        }catch(IOException|RuntimeException failure){result.recycle();throw failure;}
    }
}
