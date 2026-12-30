package tw.stickerheart.verification;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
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

    /** Strict imported UTF-8 text. Never silently decode binary or replace malformed bytes. */
    static String readImported(InputStream in) throws IOException {
        if(in==null)throw new IOException("missing document");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] chunk=new byte[4096];int n;
        while((n=in.read(chunk))!=-1){
            if(n==0||out.size()+n>LIMIT*4+3)throw new IOException("text limit");
            out.write(chunk,0,n);
        }
        String text=StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(out.toByteArray())).toString();
        if(text.startsWith("\uFEFF"))text=text.substring(1);
        text=text.replace("\r\n","\n").replace('\r','\n');
        if(text.length()>LIMIT||text.trim().isEmpty())throw new IOException("empty or oversized text");
        for(int i=0;i<text.length();i++){
            char c=text.charAt(i);
            if(Character.isISOControl(c)&&c!='\n'&&c!='\t')throw new IOException("binary text");
        }
        return text;
    }
}
