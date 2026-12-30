package tw.stickerheart.verification;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** Local-only text composition. Overflow never truncates either source. */
final class CreativeTextDraft {
    static final int LIMIT=12000;
    private CreativeTextDraft(){}
    static String merge(String original,String recognized) {
        if(original==null||recognized==null)throw new IllegalArgumentException("missing text");
        String merged=original.isEmpty()?recognized:
            (recognized.isEmpty()?original:original+"\n"+recognized);
        if(merged.length()>LIMIT)throw new IllegalArgumentException("text limit");
        return merged;
    }
    static byte[] encode(String value) {
        if(value==null||value.length()>LIMIT)throw new IllegalArgumentException("text limit");
        return value.getBytes(StandardCharsets.UTF_8);
    }
    static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] chunk=new byte[4096];
        int n;
        while((n=in.read(chunk))!=-1){
            if(out.size()+n>LIMIT*4)throw new IOException("text limit");
            out.write(chunk,0,n);
        }
        String value=out.toString(StandardCharsets.UTF_8.name());
        if(value.length()>LIMIT)throw new IOException("text limit");
        return value;
    }
}
