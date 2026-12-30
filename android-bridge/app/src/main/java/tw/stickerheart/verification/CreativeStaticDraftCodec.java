package tw.stickerheart.verification;

import java.io.*;
import java.security.*;
import java.util.*;

/** Bounded, versioned private creative-plan record. No original asset bytes or credentials. */
final class CreativeStaticDraftCodec {
    static final int MAX_RECORD=32768, MAX_DRAFTS=24, MAX_TEXT=4000;
    private static final int MAGIC=0x53484431;
    private CreativeStaticDraftCodec(){}
    static boolean validId(String id){return id!=null&&id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");}
    static final class Snapshot {
        final String id,text,source;final long updated;
        final Map<String,String> overrides;
        Snapshot(String id,String text,String source,Map<String,String> overrides,long updated){
            if(!validId(id)||text==null||text.length()>MAX_TEXT||updated<0||overrides==null||overrides.size()>40)throw new IllegalArgumentException("draft shape");
            this.id=id;this.text=text;this.source=CreativeStaticPackPlan.normalizedSource(source);this.updated=updated;
            Map<String,String> copy=new TreeMap<>();
            for(Map.Entry<String,String> e:overrides.entrySet()){
                String key=e.getKey();
                if(key==null||key.trim().isEmpty()||key.codePointCount(0,key.length())>24||key.indexOf('\n')>=0||key.indexOf('\r')>=0||e.getValue()==null)throw new IllegalArgumentException("draft override");
                copy.put(key,CreativeStaticPackPlan.normalizedSource(e.getValue()));
            }
            this.overrides=Collections.unmodifiableMap(copy);
        }
    }
    private static byte[] hash(byte[] data)throws IOException{
        try{return MessageDigest.getInstance("SHA-256").digest(data);}catch(NoSuchAlgorithmException e){throw new IOException(e);}
    }
    static byte[] encode(Snapshot s)throws IOException{
        ByteArrayOutputStream body=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(body)){
            out.writeInt(MAGIC);out.writeUTF(s.id);out.writeLong(s.updated);out.writeUTF(s.text);out.writeUTF(s.source);
            out.writeInt(s.overrides.size());for(Map.Entry<String,String> e:s.overrides.entrySet()){out.writeUTF(e.getKey());out.writeUTF(e.getValue());}
        }
        byte[] data=body.toByteArray();
        if(data.length+32>MAX_RECORD)throw new IOException("draft length");
        body.write(hash(data));return body.toByteArray();
    }
    static Snapshot decode(InputStream input,String expectedId)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] chunk=new byte[4096];int n;
        while((n=input.read(chunk))!=-1){if(out.size()+n>MAX_RECORD)throw new IOException("draft length");out.write(chunk,0,n);}
        byte[] all=out.toByteArray();if(all.length<=32)throw new IOException("draft integrity");
        byte[] body=Arrays.copyOf(all,all.length-32),digest=Arrays.copyOfRange(all,all.length-32,all.length);
        if(!MessageDigest.isEqual(digest,hash(body)))throw new IOException("draft integrity");
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(body))){
            if(in.readInt()!=MAGIC)throw new IOException("draft version");
            String id=in.readUTF();if(!id.equals(expectedId))throw new IOException("draft identity");
            long time=in.readLong();String text=in.readUTF(),source=in.readUTF();
            int count=in.readInt();if(count<0||count>40)throw new IOException("draft overrides");
            Map<String,String> overrides=new HashMap<>();
            for(int i=0;i<count;i++){String key=in.readUTF(),value=in.readUTF();if(overrides.put(key,value)!=null)throw new IOException("duplicate key");}
            if(in.available()!=0)throw new IOException("draft trailing bytes");
            return new Snapshot(id,text,source,overrides,time);
        }catch(IllegalArgumentException e){throw new IOException("invalid draft",e);}
    }
}
