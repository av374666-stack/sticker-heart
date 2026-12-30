package tw.stickerheart.verification;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Ordered, exact caption/source identity. Empty override means deliberately text-only. */
final class CreativeStaticPackPlan {
    private CreativeStaticPackPlan(){}
    static String normalizedSource(String name){
        if(name==null||name.isEmpty())return "";
        if(!name.matches("(image|ink)-[0-9a-f]{64}\\.asset"))throw new IllegalArgumentException("invalid source");
        return name;
    }
    static List<String> resolve(List<String> captions,String defaultSource,Map<String,String> overrides){
        if(captions==null||captions.size()>40||overrides==null)throw new IllegalArgumentException("invalid plan");
        String fallback=normalizedSource(defaultSource);List<String> names=new ArrayList<>();
        for(String text:captions)names.add(overrides.containsKey(text)?normalizedSource(overrides.get(text)):fallback);
        return Collections.unmodifiableList(names);
    }
    static String identity(List<String> captions,List<String> names){
        if(captions==null||names==null||captions.size()!=names.size()||captions.size()>40)throw new IllegalArgumentException("plan shape");
        try{
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(DataOutputStream out=new DataOutputStream(bytes)){
                out.writeInt(captions.size());
                for(int i=0;i<captions.size();i++){
                    byte[] text=captions.get(i).getBytes(StandardCharsets.UTF_8),name=normalizedSource(names.get(i)).getBytes(StandardCharsets.UTF_8);
                    out.writeInt(text.length);out.write(text);out.writeInt(name.length);out.write(name);
                }
            }
            StringBuilder hex=new StringBuilder();for(byte b:md.digest(bytes.toByteArray()))hex.append(String.format(Locale.ROOT,"%02x",b&255));return hex.toString();
        }catch(IOException|NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
}
