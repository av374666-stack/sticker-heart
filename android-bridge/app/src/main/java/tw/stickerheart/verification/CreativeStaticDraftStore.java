package tw.stickerheart.verification;

import android.util.AtomicFile;
import java.io.*;
import java.util.*;

/** App-private atomic drafts. Never deletes drafts or overwrites unreadable existing records. */
final class CreativeStaticDraftStore {
    private static final Object LOCK=new Object();
    private final File root;
    CreativeStaticDraftStore(File root){this.root=root;}
    private File path(String id)throws IOException{
        if(!CreativeStaticDraftCodec.validId(id))throw new IOException("invalid draft id");
        return new File(root,"draft-"+id+".bin");
    }
    private Set<String> ids()throws IOException{
        Set<String> ids=new TreeSet<>();
        if(!root.exists())return ids;
        File[] files=root.listFiles();if(files==null)throw new IOException("draft directory");
        for(File f:files){
            String name=f.getName();
            if(name.endsWith(".bak")||name.endsWith(".new"))name=name.substring(0,name.length()-4);
            if(name.startsWith("draft-")&&name.endsWith(".bin")){
                String id=name.substring(6,name.length()-4);if(CreativeStaticDraftCodec.validId(id))ids.add(id);
            }
        }
        return ids;
    }
    CreativeStaticDraftCodec.Snapshot read(String id)throws IOException{
        synchronized(LOCK){
            AtomicFile atomic=new AtomicFile(path(id));
            try(FileInputStream in=atomic.openRead()){return CreativeStaticDraftCodec.decode(in,id);}
        }
    }
    void requireNew(String id)throws IOException{
        synchronized(LOCK){
            path(id);Set<String> known=ids();
            if(known.contains(id)||known.size()>=CreativeStaticDraftCodec.MAX_DRAFTS)throw new IOException("new draft unavailable");
        }
    }
    void saveNew(CreativeStaticDraftCodec.Snapshot draft)throws IOException{
        synchronized(LOCK){requireNew(draft.id);save(draft);}
    }
    void save(CreativeStaticDraftCodec.Snapshot draft)throws IOException{
        synchronized(LOCK){
            if(!root.isDirectory()&&!root.mkdirs())throw new IOException("draft directory");
            Set<String> ids=ids();File target=path(draft.id);
            if(ids.contains(draft.id)){
                // Confirm prior record before replacement, keeping corrupted or interrupted records intact.
                read(draft.id);
            }else if(ids.size()>=CreativeStaticDraftCodec.MAX_DRAFTS)throw new IOException("draft capacity");
            byte[] bytes=CreativeStaticDraftCodec.encode(draft);
            AtomicFile atomic=new AtomicFile(target);FileOutputStream out=null;
            try{out=atomic.startWrite();out.write(bytes);atomic.finishWrite(out);out=null;}
            catch(IOException|RuntimeException e){if(out!=null)atomic.failWrite(out);throw e;}
            CreativeStaticDraftCodec.Snapshot actual=read(draft.id);
            if(!draft.text.equals(actual.text)||!draft.source.equals(actual.source)||!draft.overrides.equals(actual.overrides)||draft.updated!=actual.updated)throw new IOException("draft readback");
        }
    }
    static final class Catalog {
        final List<CreativeStaticDraftCodec.Snapshot> drafts;final int unreadable;
        Catalog(List<CreativeStaticDraftCodec.Snapshot> drafts,int unreadable){this.drafts=Collections.unmodifiableList(drafts);this.unreadable=unreadable;}
    }
    Catalog catalog()throws IOException{
        synchronized(LOCK){
            List<CreativeStaticDraftCodec.Snapshot> good=new ArrayList<>();int unreadable=0;
            for(String id:ids())try{good.add(read(id));}catch(IOException|RuntimeException e){unreadable++;}
            Collections.sort(good,(a,b)->{int order=Long.compare(b.updated,a.updated);return order!=0?order:a.id.compareTo(b.id);});
            return new Catalog(good,unreadable);
        }
    }
}

