package tw.stickerheart.verification;

import java.io.*;
import java.util.*;

/** Lossless normalized sampled x/y coordinates, preserving every completed stroke boundary. */
final class CreativeInkDocument {
    static final int SCALE=10000,MAX_STROKES=256,MAX_POINTS=16000,MAX_BYTES=128*1024;
    private static final int MAGIC=0x494e4b31;
    private final List<int[]> strokes;
    private final int points;
    private CreativeInkDocument(List<int[]> input,int points){this.strokes=input;this.points=points;}
    static CreativeInkDocument empty(){return new CreativeInkDocument(Collections.emptyList(),0);}
    int strokeCount(){return strokes.size();}
    int pointCount(){return points;}
    List<int[]> copyStrokes(){List<int[]> result=new ArrayList<>();for(int[] s:strokes)result.add(s.clone());return result;}
    CreativeInkDocument append(int[] xy){
        if(xy==null||xy.length<2||(xy.length&1)!=0||strokeCount()>=MAX_STROKES||xy.length/2>MAX_POINTS-points)throw new IllegalArgumentException("ink capacity");
        for(int v:xy)if(v<0||v>SCALE)throw new IllegalArgumentException("ink coordinate");
        List<int[]> next=new ArrayList<>(strokes);next.add(xy.clone());
        return new CreativeInkDocument(Collections.unmodifiableList(next),points+xy.length/2);
    }
    CreativeInkDocument undo(){
        if(strokes.isEmpty())return this;
        List<int[]> next=new ArrayList<>(strokes);int[] removed=next.remove(next.size()-1);
        return new CreativeInkDocument(Collections.unmodifiableList(next),points-removed.length/2);
    }
    byte[] encode() throws IOException {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(bytes)){
            out.writeInt(MAGIC);out.writeShort(strokes.size());
            for(int[] s:strokes){out.writeShort(s.length/2);for(int v:s)out.writeShort(v);}
        }
        if(bytes.size()>MAX_BYTES)throw new IOException("ink size");
        return bytes.toByteArray();
    }
    static CreativeInkDocument decode(InputStream source) throws IOException {
        if(source==null)throw new IOException("missing ink");
        DataInputStream in=new DataInputStream(source);
        if(in.readInt()!=MAGIC)throw new IOException("ink version");
        int count=in.readUnsignedShort();
        if(count>MAX_STROKES)throw new IOException("ink count");
        List<int[]> strokes=new ArrayList<>();int total=0;
        for(int i=0;i<count;i++){
            int n=in.readUnsignedShort();
            if(n<1||n>MAX_POINTS-total)throw new IOException("ink points");
            int[] xy=new int[n*2];
            for(int k=0;k<xy.length;k++){int v=in.readUnsignedShort();if(v>SCALE)throw new IOException("ink coordinate");xy[k]=v;}
            total+=n;strokes.add(xy);
        }
        if(in.read()!=-1)throw new IOException("ink trailing bytes");
        return new CreativeInkDocument(Collections.unmodifiableList(strokes),total);
    }
    static void validateFile(File file) throws IOException {
        try(FileInputStream in=new FileInputStream(file)){
            if(decode(in).strokeCount()==0)throw new IOException("empty ink is not an asset");
        }
    }
}
