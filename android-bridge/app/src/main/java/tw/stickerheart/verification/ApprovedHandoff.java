package tw.stickerheart.verification;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;

/** All-or-nothing generation of short-lived approved files. The durable
 * source vault is separate and is never touched by handoff replacement. */
final class ApprovedHandoff {
    static final Object LOCK=new Object();
    static final long TTL_MS=15*60*1000L;
    private static final long MAX_FILE=60000000L,MAX_BATCH=250L*1024*1024;
    private static long mutation;
    private static final Set<File> IN_FLIGHT=new HashSet<>();
    private final File root;
    ApprovedHandoff(File root){this.root=root;}
    private File pointer(){return new File(root,"active");}
    private static boolean generation(String s){return s!=null&&s.matches("g-[a-f0-9]{32}");}
    private static boolean stageName(String s){return s!=null&&s.matches("s-[a-f0-9]{32}");}
    private static String id(){return UUID.randomUUID().toString().replace("-","");}
    static boolean validName(String name){return name!=null&&name.matches("[a-f0-9]{32}-[A-Za-z0-9_-]{1,70}\\.zip");}
    static boolean active(File file,long now){
        long age=now-file.lastModified();
        return file.isFile()&&validName(file.getName())&&age>=0&&age<TTL_MS;
    }
    /** Before the first new generation, recognize an unexpired legacy flat
     * directory. A corrupt pointer must never fall back to old copies. */
    private File activeDirectory(){
        if(!pointer().exists())return root;
        try(BufferedReader r=new BufferedReader(new InputStreamReader(new FileInputStream(pointer()),"UTF-8"))){
            String g=r.readLine();
            if(!generation(g)||r.readLine()!=null)return null;
            File selected=new File(root,g);
            return selected.isDirectory()?selected:null;
        }catch(IOException|SecurityException failure){return null;}
    }
    private static File[] list(File dir){File[] f=dir==null?null:dir.listFiles();return f==null?new File[0]:f;}
    File[] activeFiles(long now){synchronized(LOCK){
        ArrayList<File> out=new ArrayList<>();
        for(File f:list(activeDirectory()))if(active(f,now))out.add(f);
        return out.toArray(new File[0]);
    }}
    File resolve(String name,long now)throws FileNotFoundException{synchronized(LOCK){
        if(!validName(name))throw new FileNotFoundException();
        for(File f:activeFiles(now))if(name.equals(f.getName()))return f;
        throw new FileNotFoundException();
    }}
    private static String digestCopy(File in,File out)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream i=new FileInputStream(in);FileOutputStream o=new FileOutputStream(out)){
            byte[] buf=new byte[8192];int n;long bytes=0;
            while((n=i.read(buf))!=-1){
                bytes+=n;if(bytes>=MAX_FILE)throw new IOException("Size limit");
                md.update(buf,0,n);o.write(buf,0,n);
            }
            if(bytes<=0)throw new IOException("Empty ZIP");
            o.getFD().sync();
        }
        StringBuilder h=new StringBuilder(64);
        for(byte v:md.digest())h.append(String.format(Locale.ROOT,"%02x",v&255));
        return h.toString();
    }
    private boolean writePointer(String value)throws IOException{
        File temp=new File(root,"pointer-"+id());
        try{
            try(FileOutputStream out=new FileOutputStream(temp)){
                out.write((value+"\n").getBytes("UTF-8"));out.getFD().sync();
            }
            // The staging directory and pointer share this private filesystem.
            return temp.renameTo(pointer());
        }finally{temp.delete();}
    }
    /** Input SHA-256 values come from the prior successful full ZIP validation.
     * A single pointer publication makes all files visible at once; failure
     * leaves old approval, expiry and grants unchanged. */
    boolean publish(List<File> files,List<String> labels,List<String> hashes,long now){
        int n=files.size();
        if((n!=1&&n!=4&&n!=5)||labels.size()!=n||hashes.size()!=n||now<=0)return false;
        Set<String> names=new HashSet<>(),digests=new HashSet<>();long total=0;
        for(int i=0;i<n;i++){
            String label=labels.get(i),hash=hashes.get(i);File f=files.get(i);
            if(label==null||!label.matches("[A-Za-z0-9_-]{1,70}")||!names.add(label)
                    ||hash==null||!hash.matches("[a-f0-9]{64}")||!digests.add(hash)
                    ||f==null||!f.isFile()||f.length()<=0||f.length()>=MAX_FILE)return false;
            total+=f.length();if(total>MAX_BATCH)return false;
        }
        String suffix=id(),g="g-"+suffix;
        File stage=new File(root,"s-"+suffix),generation=new File(root,g);
        final long expectedMutation;
        synchronized(LOCK){
            if(!root.isDirectory()&&!root.mkdirs())return false;
            if(!stage.mkdir())return false;
            IN_FLIGHT.add(stage);expectedMutation=mutation;
        }
        boolean committed=false;
        try{
            long copied=0;
            for(int i=0;i<n;i++){
                File f=new File(stage,id()+"-"+labels.get(i)+".zip");
                if(!hashes.get(i).equals(digestCopy(files.get(i),f)))throw new IOException("Digest mismatch");
                copied+=f.length();if(copied>MAX_BATCH)throw new IOException("Batch size");
            }
            for(File f:list(stage))if(!f.setLastModified(now))throw new IOException("Expiry timestamp");
            synchronized(LOCK){
                // Keep the old generation readable during the expensive copy.
                // A concurrent clear or replacement invalidates this transaction.
                if(mutation!=expectedMutation||!stage.renameTo(generation))throw new IOException("Stale handoff");
                if(!writePointer(g))throw new IOException("Pointer commit");
                committed=true;mutation++;
                // Cleanup failure cannot turn committed publication into failure.
                try{cleanupExcept(g);}catch(SecurityException ignored){}
                return true;
            }
        }catch(Exception failure){return false;}
        finally{synchronized(LOCK){
            IN_FLIGHT.remove(stage);
            if(!committed){deleteGeneration(stage);deleteGeneration(generation);}
        }}
    }
    private void deleteGeneration(File dir){
        if(!generation(dir.getName())&&!stageName(dir.getName()))return;
        for(File f:list(dir))if(validName(f.getName()))f.delete();
        dir.delete();
    }
    private void cleanupExcept(String keep){
        for(File f:list(root)){
            if(validName(f.getName()))f.delete(); // legacy flat handoff
            else if(generation(f.getName())&&!f.getName().equals(keep))deleteGeneration(f);
            else if(stageName(f.getName())&&!IN_FLIGHT.contains(f))deleteGeneration(f);
            else if(f.getName().matches("pointer-[a-f0-9]{32}"))f.delete();
        }
    }
    /** Expired items cannot be resolved even if file deletion fails. */
    void purge(long now){synchronized(LOCK){
        for(File f:list(activeDirectory()))if(validName(f.getName())&&!active(f,now))f.delete();
        // Interrupted generations are invisible. Remove them when an active
        // pointer is known or retain legacy files while cleaning only stages.
        File current=activeDirectory();
        for(File f:list(root))if(generation(f.getName())&&(current==null||!current.equals(f))
                ||stageName(f.getName())&&!IN_FLIGHT.contains(f))deleteGeneration(f);
    }}
    /** Explicit owner action only. A tombstone prevents fallback to legacy
     * after a crash between invalidation and deleting old files. */
    void clear(){synchronized(LOCK){
        mutation++;
        if(root.isDirectory())try{writePointer("none");}catch(IOException|SecurityException ignored){}
        cleanupExcept(null);
    }}
}
