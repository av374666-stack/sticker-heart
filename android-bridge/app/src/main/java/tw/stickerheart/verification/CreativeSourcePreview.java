package tw.stickerheart.verification;

import android.graphics.Bitmap;
import java.io.*;
import java.util.*;

/** Small visual copies from verified private originals, never exported or stored. */
final class CreativeSourcePreview {
    static final int MAX_SIDE=256;
    private CreativeSourcePreview(){}
    static Map<String,Bitmap> read(CreativeAssetStore store,List<CreativeAssetStore.Asset> assets)throws IOException {
        if(assets.size()>CreativeAssetStore.COUNT_LIMIT)throw new IOException("asset count");
        Map<String,Bitmap> result=new HashMap<>();
        try{
            for(CreativeAssetStore.Asset asset:assets){
                if(asset.kind!=CreativeAssetStore.Kind.IMAGE&&asset.kind!=CreativeAssetStore.Kind.INK)continue;
                Bitmap original=null,thumb=null;
                try(FileInputStream in=store.openVerified(asset)){
                    original=asset.kind==CreativeAssetStore.Kind.IMAGE?LocalCreativeOcr.decode(in):
                        CreativeInkRenderer.transparentBitmap(CreativeInkDocument.decode(in));
                    int width=original.getWidth(),height=original.getHeight();
                    float ratio=Math.min(1f,MAX_SIDE/(float)Math.max(width,height));
                    thumb=Bitmap.createScaledBitmap(original,Math.max(1,Math.round(width*ratio)),Math.max(1,Math.round(height*ratio)),true);
                    result.put(asset.name(),thumb);
                    if(thumb==original)original=null;
                    thumb=null;
                }catch(IOException|RuntimeException damaged){
                    // A missing/corrupt source is omitted rather than shown as a selectable valid asset.
                    Bitmap removed=result.remove(asset.name());if(removed!=null&&!removed.isRecycled())removed.recycle();
                }finally{
                    if(original!=null&&!original.isRecycled())original.recycle();
                    if(thumb!=null&&!thumb.isRecycled())thumb.recycle();
                }
            }
            return result;
        }catch(RuntimeException failure){release(result);throw failure;}
    }
    static void release(Map<String,Bitmap> values){
        for(Bitmap image:values.values())if(image!=null&&!image.isRecycled())image.recycle();
        values.clear();
    }
}
