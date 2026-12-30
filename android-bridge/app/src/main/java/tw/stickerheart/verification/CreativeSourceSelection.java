package tw.stickerheart.verification;

import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import java.io.*;
import java.util.*;

/** Bounded user-selected documents only. No URI expansion, persistable grants or network. */
final class CreativeSourceSelection {
    private CreativeSourceSelection(){}
    static boolean valid(Uri uri){
        return uri!=null&&"content".equals(uri.getScheme())&&uri.isHierarchical()
            &&uri.getAuthority()!=null&&!uri.getAuthority().isEmpty()&&uri.getFragment()==null
            &&uri.toString().length()<=2048;
    }
    static List<Uri> fromResult(Intent result,int max){
        if(result==null||max<1||max>CreativeAssetStore.COUNT_LIMIT)throw new IllegalArgumentException("selection");
        LinkedHashSet<Uri> chosen=new LinkedHashSet<>();
        Uri primary=result.getData();if(primary!=null)add(chosen,primary,max);
        ClipData clip=result.getClipData();
        if(clip!=null){
            if(clip.getItemCount()<1||clip.getItemCount()>max)throw new IllegalArgumentException("selection limit");
            for(int i=0;i<clip.getItemCount();i++){
                ClipData.Item item=clip.getItemAt(i);
                if(item.getIntent()!=null)throw new IllegalArgumentException("nested intent");
                add(chosen,item.getUri(),max);
            }
        }
        if(chosen.isEmpty())throw new IllegalArgumentException("empty selection");
        return new ArrayList<>(chosen);
    }
    static List<Uri> restore(List<String> values){
        if(values==null||values.isEmpty()||values.size()>CreativeAssetStore.COUNT_LIMIT)throw new IllegalArgumentException("selection");
        LinkedHashSet<Uri> chosen=new LinkedHashSet<>();
        for(String value:values){if(value==null)throw new IllegalArgumentException("selection");add(chosen,Uri.parse(value),CreativeAssetStore.COUNT_LIMIT);}
        return new ArrayList<>(chosen);
    }
    private static void add(Set<Uri> chosen,Uri uri,int max){
        if(!valid(uri))throw new IllegalArgumentException("not a content document");
        chosen.add(uri);if(chosen.size()>max)throw new IllegalArgumentException("selection limit");
    }
    interface Opener {InputStream open(Uri uri) throws IOException;}
    static final class Batch {
        final int accepted,failed;final CreativeAssetStore.Asset last;
        Batch(int accepted,int failed,CreativeAssetStore.Asset last){this.accepted=accepted;this.failed=failed;this.last=last;}
    }
    /** Per-document atomic commit; a bad item does not delete completed or existing copies. */
    static Batch importImages(List<Uri> uris,CreativeAssetStore store,Opener opener){
        if(uris==null||uris.isEmpty()||uris.size()>CreativeAssetStore.COUNT_LIMIT)throw new IllegalArgumentException("selection");
        for(Uri uri:uris)if(!valid(uri))throw new IllegalArgumentException("selection");
        int accepted=0,failed=0;CreativeAssetStore.Asset last=null;
        for(Uri uri:new LinkedHashSet<>(uris)){
            CreativeAssetStore.Asset committed=null;
            try(InputStream in=opener.open(uri)){
                if(in==null)throw new IOException("missing document");
                committed=store.importOriginal(CreativeAssetStore.Kind.IMAGE,in,CreativeMedia::validateImage);
            }catch(IOException|RuntimeException failure){/* Count only confirmed atomic commits. */}
            if(committed!=null){last=committed;accepted++;}else failed++;
        }
        return new Batch(accepted,failed,last);
    }
}
