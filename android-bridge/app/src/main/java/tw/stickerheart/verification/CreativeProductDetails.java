package tw.stickerheart.verification;

import java.io.*;
import java.security.*;
import java.util.*;

/** Local-only product text and owner-reported AI use; not rights consent, an upload or an official receipt. */
final class CreativeProductDetails {
    static final int MAX_TITLE=40,MAX_DESCRIPTION=160,MAX_COPYRIGHT=50,MAX_RECORD=4096;
    static final int AI_NOT_USED=0,AI_USED=1;
    private static final int MAGIC=0x53485031;
    final String draftId,pack,title,description,copyright;
    final int count,ai;
    CreativeProductDetails(String draftId,String pack,int count,String title,String description,String copyright,int ai){
        boolean staticPack=pack!=null&&pack.matches("pack-[0-9a-f]{64}\\.zip")&&(count==8||count==16||count==24||count==32||count==40);
        boolean animatedPack=pack!=null&&pack.matches("animated-[0-9a-f]{64}\\.zip")&&(count==8||count==16||count==24);
        if(!CreativeStaticDraftCodec.validId(draftId)||(!staticPack&&!animatedPack)||(ai!=AI_USED&&ai!=AI_NOT_USED))
            throw new IllegalArgumentException("product identity");
        if(!validText(title,MAX_TITLE,false)||!validText(description,MAX_DESCRIPTION,true)||!validText(copyright,MAX_COPYRIGHT,false))
            throw new IllegalArgumentException("product text");
        this.title=title.trim();this.description=description.trim();this.copyright=copyright.trim();
        this.draftId=draftId;this.pack=pack;this.count=count;this.ai=ai;
    }
    static boolean validText(String value,int max,boolean multi){
        if(value==null||value.trim().isEmpty()||value.length()>max)return false;
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);
            if(Character.isISOControl(c)&&!(multi&&c=='\n'))return false;
            if(Character.isHighSurrogate(c)){
                if(i+1>=value.length()||!Character.isLowSurrogate(value.charAt(i+1)))return false;i++;
            }else if(Character.isLowSurrogate(c))return false;
        }
        return true;
    }
    boolean matches(String id,String name,int items){return draftId.equals(id)&&pack.equals(name)&&count==items;}
    @Override public boolean equals(Object other){
        if(!(other instanceof CreativeProductDetails))return false;CreativeProductDetails p=(CreativeProductDetails)other;
        return matches(p.draftId,p.pack,p.count)&&ai==p.ai&&title.equals(p.title)&&description.equals(p.description)&&copyright.equals(p.copyright);
    }
    @Override public int hashCode(){return Objects.hash(draftId,pack,count,title,description,copyright,ai);}
    private static byte[] hash(byte[] bytes)throws IOException{
        try{return MessageDigest.getInstance("SHA-256").digest(bytes);}catch(NoSuchAlgorithmException impossible){throw new IOException(impossible);}
    }
    static byte[] encode(CreativeProductDetails p)throws IOException{
        ByteArrayOutputStream body=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(body)){
            out.writeInt(MAGIC);out.writeUTF(p.draftId);out.writeUTF(p.pack);out.writeInt(p.count);
            out.writeUTF(p.title);out.writeUTF(p.description);out.writeUTF(p.copyright);out.writeInt(p.ai);
        }
        byte[] bytes=body.toByteArray();if(bytes.length+32>MAX_RECORD)throw new IOException("product record");
        body.write(hash(bytes));return body.toByteArray();
    }
    static CreativeProductDetails decode(InputStream in,String expected)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[1024];int n;
        while((n=in.read(buffer))!=-1){if(n==0||bytes.size()+n>MAX_RECORD)throw new IOException("product size");bytes.write(buffer,0,n);}
        byte[] all=bytes.toByteArray();if(all.length<=32)throw new IOException("product digest");
        byte[] body=Arrays.copyOf(all,all.length-32),digest=Arrays.copyOfRange(all,all.length-32,all.length);
        if(!MessageDigest.isEqual(hash(body),digest))throw new IOException("product digest");
        try(DataInputStream data=new DataInputStream(new ByteArrayInputStream(body))){
            if(data.readInt()!=MAGIC)throw new IOException("product version");
            String id=data.readUTF();if(!id.equals(expected))throw new IOException("product draft identity");
            CreativeProductDetails p=new CreativeProductDetails(id,data.readUTF(),data.readInt(),data.readUTF(),data.readUTF(),data.readUTF(),data.readInt());
            if(data.available()!=0)throw new IOException("product trailing bytes");return p;
        }catch(IllegalArgumentException invalid){throw new IOException("invalid product",invalid);}
    }
}
