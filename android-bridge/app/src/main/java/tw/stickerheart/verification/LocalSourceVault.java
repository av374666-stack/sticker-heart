package tw.stickerheart.verification;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;

/**
 * A device-private, non-exported snapshot of the four owner-approved original
 * ZIPs. The caller locates this under getNoBackupFilesDir(), never under the
 * exported provider. A fresh biometric grant and full ZIP/digest validation
 * remain mandatory before every short-lived handoff. The manifest pointer is
 * exchanged only after all four copied files have been verified and synced.
 */
final class LocalSourceVault {
    private static final String[] NAMES={"LINE_2.zip","LINE_3.zip","LINE_4.zip","LINE_5.zip"};
    private static final long MAX_FILE=60000000L, MAX_BATCH=250L*1024*1024;
    private static final Object LOCK=new Object();
    private final File root;
    static final class Entry {
        final File file; final String name,sha256;
        Entry(File f,String n,String h){file=f;name=n;sha256=h;}
    }
    LocalSourceVault(File directory){root=directory;}
    private File pointer(){return new File(root,"active");}
    boolean hasRecord(){synchronized(LOCK){return pointer().exists();}}
    private static boolean generation(String s){return s!=null&&s.matches("g-[a-f0-9]{32}");}
    private static String id(){return UUID.randomUUID().toString().replace("-","");}
    private static int index(String name){for(int i=0;i<NAMES.length;i++)if(NAMES[i].equals(name))return i;return -1;}
    private static boolean digest(String s){return s!=null&&s.matches("[a-f0-9]{64}");}
    private String activeName(){
        try(BufferedReader r=new BufferedReader(new InputStreamReader(new FileInputStream(pointer()),"UTF-8"))){
            String g=r.readLine();return generation(g)&&r.readLine()==null?g:null;
        }catch(IOException invalid){return null;}
    }
    List<Entry> ready(){synchronized(LOCK){
        String g=activeName();
        if(g==null)return Collections.emptyList();
        File dir=new File(root,g);
        ArrayList<Entry> out=new ArrayList<>();
        Set<String> digests=new HashSet<>();
        long total=0;
        try(BufferedReader r=new BufferedReader(new InputStreamReader(new FileInputStream(new File(dir,"manifest")),"UTF-8"))){
            for(String name:NAMES){
                String line=r.readLine();
                if(line==null||!digest(line)||!digests.add(line))return Collections.emptyList();
                File f=new File(dir,name);
                long size=f.length();total+=size;
                if(!f.isFile()||size<=0||size>=MAX_FILE||total>MAX_BATCH)return Collections.emptyList();
                out.add(new Entry(f,name,line));
            }
            if(r.readLine()!=null)return Collections.emptyList();
        }catch(IOException invalid){return Collections.emptyList();}
        return out;
    }}
    private static String copyVerified(File in,File out)throws IOException{
        try{
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            try(InputStream i=new FileInputStream(in);FileOutputStream o=new FileOutputStream(out)){
                byte[] buf=new byte[8192];long size=0;int n;
                while((n=i.read(buf))!=-1){size+=n;if(size>=MAX_FILE)throw new IOException("Size limit");md.update(buf,0,n);o.write(buf,0,n);}
                if(size<=0)throw new IOException("Empty file");
                o.getFD().sync();
            }
            StringBuilder b=new StringBuilder(64);
            for(byte v:md.digest())b.append(String.format(Locale.ROOT,"%02x",v&255));
            return b.toString();
        }catch(java.security.NoSuchAlgorithmException impossible){throw new IOException(impossible);}
    }
    private static void write(File f,String value)throws IOException{
        try(FileOutputStream o=new FileOutputStream(f)){o.write(value.getBytes("UTF-8"));o.getFD().sync();}
    }
    /** No old approved generation is discarded before the new pointer is committed. */
    boolean save(List<File> files,List<String> names,List<String> hashes){synchronized(LOCK){
        if(files.size()!=4||names.size()!=4||hashes.size()!=4)return false;
        int[] slots={-1,-1,-1,-1};Set<String> unique=new HashSet<>();long total=0;
        for(int i=0;i<4;i++){
            int k=index(names.get(i));File f=files.get(i);
            if(k<0||slots[k]!=-1||!digest(hashes.get(i))||!unique.add(hashes.get(i))||!f.isFile()||f.length()<=0||f.length()>=MAX_FILE)return false;
            slots[k]=i;total+=f.length();if(total>MAX_BATCH)return false;
        }
        if(!root.isDirectory()&&!root.mkdirs())return false;
        String g="g-"+id();
        File dir=new File(root,g), next=new File(root,"pointer-"+id());
        if(!dir.mkdir())return false;
        boolean committed=false;
        try{
            StringBuilder manifest=new StringBuilder();
            for(int k=0;k<4;k++){
                int i=slots[k];
                String actual=copyVerified(files.get(i),new File(dir,NAMES[k]));
                if(!hashes.get(i).equals(actual))throw new IOException("Copy digest mismatch");
                manifest.append(actual).append('\n');
            }
            write(new File(dir,"manifest"),manifest.toString());write(next,g+"\n");
            // Both paths reside on the same private Android filesystem. rename
            // replaces the small pointer atomically; never delete it first.
            if(!next.renameTo(pointer()))throw new IOException("Pointer commit failed");
            committed=true;cleanupExcept(g);return true;
        }catch(IOException|SecurityException invalid){return false;}
        finally{next.delete();if(!committed)deleteGeneration(dir);}
    }}
    private void deleteGeneration(File dir){
        if(!generation(dir.getName()))return;
        for(String name:NAMES)new File(dir,name).delete();
        new File(dir,"manifest").delete();dir.delete();
    }
    private void cleanupExcept(String keep){
        File[] files=root.listFiles();if(files==null)return;
        for(File f:files){
            if(generation(f.getName())&&!f.getName().equals(keep))deleteGeneration(f);
            else if(f.getName().matches("pointer-[a-f0-9]{32}"))f.delete();
        }
    }
    /** Uncommitted temporary generations are never eligible for handoff. */
    void pruneInterruptedCopies(){synchronized(LOCK){
        String g=activeName();
        if(g!=null||!pointer().exists())cleanupExcept(g);
    }}
    /** Only the owner's existing 'clear sources' action calls this. */
    void clear(){synchronized(LOCK){
        // Remove private bytes even if metadata is incomplete.
        pointer().delete();cleanupExcept(null);
    }}
}
