package tw.stickerheart.verification;
import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
/** Monotonic private AI origin markers. A damaged/partial marker is conservative, not silently erased. */
final class CreativeAiProvenance {
    private final File directory;
    CreativeAiProvenance(Context c){this(new File(c.getNoBackupFilesDir(),"creative-ai-provenance-v1"));}
    CreativeAiProvenance(File f){directory=f;}
    private File marker(String type,String name){
        if("draft".equals(type)&&CreativeStaticDraftCodec.validId(name))return new File(directory,type+"-"+name+".marker");
        if("asset".equals(type)&&name!=null&&name.matches("image-[0-9a-f]{64}\\.asset"))return new File(directory,type+"-"+name+".marker");
        if("animated".equals(type)&&name!=null&&name.matches("animated-[0-9a-f]{64}\\.zip"))return new File(directory,type+"-"+name+".marker");
        throw new IllegalArgumentException("marker identity");
    }
    private boolean known(String type,String name){try{File f=marker(type,name);return f.exists()||new File(f.getPath()+".bak").exists()||new File(f.getPath()+".new").exists();}catch(IllegalArgumentException invalid){return false;}}
    private void mark(String type,String name)throws IOException{
        File target=marker(type,name);if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("marker directory");
        AtomicFile f=new AtomicFile(target);FileOutputStream out=null;byte[] data="gemini-nano-adopted-v1\n".getBytes(StandardCharsets.UTF_8);
        try{out=f.startWrite();out.write(data);f.finishWrite(out);out=null;try(FileInputStream in=f.openRead()){for(byte b:data)if(in.read()!=(b&255))throw new IOException("marker verification");if(in.read()!=-1)throw new IOException("marker trailing");}}
        catch(IOException|RuntimeException e){if(out!=null)f.failWrite(out);throw e;}
    }
    void markAnimated(String n)throws IOException{mark("animated",n);}
    boolean animated(String n){return known("animated",n);}
    void markAsset(String n)throws IOException{mark("asset",n);}
    void markDraft(String n)throws IOException{mark("draft",n);}
    boolean asset(String n){return known("asset",n);}
    boolean draft(String n){return known("draft",n);}
    boolean any(String id,String source,Map<String,String> overrides){if(draft(id)||asset(source))return true;for(String v:overrides.values())if(asset(v))return true;return false;}
}
