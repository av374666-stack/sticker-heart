package tw.stickerheart.verification;

import java.io.*;
import java.security.*;
import java.util.*;

/** Original private bytes in a single native creative case. Never opens public paths or the sale vault. */
final class CreativeAssetStore {
    static final int IMAGE_LIMIT=16*1024*1024,AUDIO_LIMIT=32*1024*1024,VIDEO_LIMIT=32*1024*1024;
    static final long TOTAL_LIMIT=64L*1024*1024;
    static final int COUNT_LIMIT=12;
    enum Kind { IMAGE("image",IMAGE_LIMIT), AUDIO("audio",AUDIO_LIMIT), VIDEO("video",VIDEO_LIMIT), INK("ink",CreativeInkDocument.MAX_BYTES);
        final String prefix;final int limit;
        Kind(String prefix,int limit){this.prefix=prefix;this.limit=limit;}
    }
    static final class Asset {
        final Kind kind;final String digest;final long size;
        Asset(Kind kind,String digest,long size){this.kind=kind;this.digest=digest;this.size=size;}
        String name(){return kind.prefix+"-"+digest+".asset";}
    }
    interface Validator {void validate(File file) throws IOException;}
    private static final Object LOCK=new Object();
    private final File directory;
    CreativeAssetStore(File directory){this.directory=directory;}
    private void ensureDirectory() throws IOException {
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("case unavailable");
    }
    private static MessageDigest sha() {
        try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    private static String hex(byte[] bytes){
        char[] chars=new char[bytes.length*2];String digits="0123456789abcdef";
        for(int i=0;i<bytes.length;i++){int n=bytes[i]&255;chars[2*i]=digits.charAt(n>>>4);chars[2*i+1]=digits.charAt(n&15);}
        return new String(chars);
    }
    private static long copy(InputStream in,OutputStream out,MessageDigest digest,long limit) throws IOException {
        byte[] buffer=new byte[32768];long total=0;int n;
        while((n=in.read(buffer))!=-1){
            if(n==0)throw new IOException("input stalled");
            total+=n;if(total>limit)throw new IOException("asset limit");
            digest.update(buffer,0,n);if(out!=null)out.write(buffer,0,n);
        }
        if(total==0)throw new IOException("empty asset");
        return total;
    }
    private List<Asset> scan() throws IOException {
        ensureDirectory();File[] files=directory.listFiles();if(files==null)throw new IOException("case unavailable");
        List<Asset> records=new ArrayList<>();
        for(File file:files)for(Kind kind:Kind.values()){
            String name=file.getName(),prefix=kind.prefix+"-";
            if(!name.startsWith(prefix)||!name.endsWith(".asset"))continue;
            String digest=name.substring(prefix.length(),name.length()-6);
            long size=file.length();
            if(!file.isFile()||!digest.matches("[0-9a-f]{64}")||size<1||size>kind.limit)throw new IOException("case record invalid");
            records.add(new Asset(kind,digest,size));
        }
        Collections.sort(records,(a,b)->a.name().compareTo(b.name()));
        long total=0;for(Asset asset:records)total+=asset.size;
        if(records.size()>COUNT_LIMIT||total>TOTAL_LIMIT)throw new IOException("case limits invalid");
        return records;
    }
    List<Asset> list() throws IOException {synchronized(LOCK){return scan();}}
    Asset importOriginal(Kind kind,InputStream in,Validator validator) throws IOException {
        Objects.requireNonNull(kind);Objects.requireNonNull(in);Objects.requireNonNull(validator);
        synchronized(LOCK){
            List<Asset> prior=scan();
            // No other importer can be active in this process while the lock is held.
            File[] leftovers=directory.listFiles((dir,name)->name.startsWith("stage-")&&name.endsWith(".tmp"));
            if(leftovers!=null)for(File leftover:leftovers)if(leftover.isFile()&&!leftover.delete())throw new IOException("case staging unavailable");
            File temp=File.createTempFile("stage-",".tmp",directory);
            try{
                MessageDigest digest=sha();long size;
                try(FileOutputStream out=new FileOutputStream(temp)){
                    size=copy(in,out,digest,kind.limit);out.getFD().sync();
                }
                Asset asset=new Asset(kind,hex(digest.digest()),size);
                File target=new File(directory,asset.name());
                if(target.exists()){
                    try(FileInputStream verified=openVerified(asset)){} // Do not overwrite a damaged copy.
                    return asset;
                }
                long total=size;for(Asset record:prior)total+=record.size;
                if(prior.size()>=COUNT_LIMIT||total>TOTAL_LIMIT)throw new IOException("case full");
                validator.validate(temp);
                // Ensure the validator did not alter original data.
                try(FileInputStream check=new FileInputStream(temp)){
                    MessageDigest actual=sha();if(copy(check,null,actual,kind.limit)!=size||!asset.digest.equals(hex(actual.digest())))throw new IOException("asset changed");
                }
                if(!temp.renameTo(target))throw new IOException("commit failed");
                return asset;
            }finally{if(temp.exists())temp.delete();}
        }
    }
    FileInputStream openVerified(Asset asset) throws IOException {
        if(asset==null||asset.kind==null||asset.digest==null||!asset.digest.matches("[0-9a-f]{64}")||asset.size<1||asset.size>asset.kind.limit)throw new IOException("invalid asset");
        synchronized(LOCK){
            FileInputStream in=new FileInputStream(new File(directory,asset.name()));
            try{
                MessageDigest digest=sha();long size=copy(in,null,digest,asset.kind.limit);
                if(size!=asset.size||!asset.digest.equals(hex(digest.digest())))throw new IOException("asset damaged");
                in.getChannel().position(0);return in;
            }catch(IOException|RuntimeException failure){in.close();throw failure;}
        }
    }
    void remove(Asset asset) throws IOException {
        // Require exact, unchanged record. Never delete adjacent assets or source document.
        synchronized(LOCK){
            try(FileInputStream verified=openVerified(asset)){}
            if(!new File(directory,asset.name()).delete())throw new IOException("remove failed");
        }
    }
}
