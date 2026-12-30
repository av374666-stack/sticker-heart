package tw.stickerheart.verification;

import android.util.AtomicFile;
import java.io.*;

/** Separate private product sidecar: the existing draft codec, source files and sale ZIP vault remain unchanged. */
final class CreativeProductStore {
    private static final Object LOCK=new Object();
    private final File root;
    CreativeProductStore(File root){this.root=root;}
    private File path(String id)throws IOException{
        if(!CreativeStaticDraftCodec.validId(id))throw new IOException("product id");
        return new File(root,"product-"+id+".bin");
    }
    private boolean exists(File target){
        return target.exists()||new File(target+".bak").exists()||new File(target+".new").exists();
    }
    CreativeProductDetails read(String id)throws IOException{
        synchronized(LOCK){
            File target=path(id);if(!exists(target))return null;
            try(FileInputStream in=new AtomicFile(target).openRead()){return CreativeProductDetails.decode(in,id);}
        }
    }
    void save(CreativeProductDetails product)throws IOException{
        synchronized(LOCK){
            if(!root.isDirectory()&&!root.mkdirs())throw new IOException("product directory");
            File target=path(product.draftId);
            if(exists(target)&&read(product.draftId)==null)throw new IOException("product prior readback");
            byte[] bytes=CreativeProductDetails.encode(product);
            AtomicFile atomic=new AtomicFile(target);FileOutputStream out=null;
            try{out=atomic.startWrite();out.write(bytes);atomic.finishWrite(out);out=null;}
            catch(IOException|RuntimeException failure){if(out!=null)atomic.failWrite(out);throw failure;}
            if(!product.equals(read(product.draftId)))throw new IOException("product readback");
        }
    }
}
