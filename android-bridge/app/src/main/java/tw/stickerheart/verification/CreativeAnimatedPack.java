package tw.stickerheart.verification;

import android.graphics.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Offline, deliberately limited full-canvas RGBA APNG writer and independent readback.
 * Motion renders bounded translation/scale data on the confirmed static composition.
 * This accepts only the exact subset we generate; other valid APNG formats are not inferred.
 */
final class CreativeAnimatedPack {
    static final int FRAMES=5, DELAY_MS=200, LOOPS=2, MAX_PNG=1000000;
    private static final byte[] MAGIC={(byte)137,80,78,71,13,10,26,10};
    private static final String NAME="animated-[0-9a-f]{64}\\.zip";
    private CreativeAnimatedPack(){}
    static boolean supported(int count){return count==8||count==16||count==24;}
    private static String sticker(int i){return String.format(Locale.ROOT,"%02d.png",i);}
    static File exact(File dir,String name)throws IOException{
        if(name==null||!name.matches(NAME))throw new IOException("animated name");
        File f=new File(dir,name);
        if(!f.getCanonicalFile().equals(new File(dir.getCanonicalFile(),name)))throw new IOException("animated location");
        return f;
    }
    private static byte[] ints(int... values)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        try(DataOutputStream d=new DataOutputStream(b)){for(int x:values)d.writeInt(x);}return b.toByteArray();
    }
    private static void chunk(DataOutputStream d,String name,byte[] data)throws IOException{
        byte[] type=name.getBytes(StandardCharsets.US_ASCII);CRC32 crc=new CRC32();crc.update(type);crc.update(data);
        d.writeInt(data.length);d.write(type);d.write(data);d.writeInt((int)crc.getValue());
    }
    private static byte[] header(int w,int h)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();try(DataOutputStream d=new DataOutputStream(b)){
            d.writeInt(w);d.writeInt(h);d.write(new byte[]{8,6,0,0,0});
        }return b.toByteArray();
    }
    private static byte[] control(int sequence,int w,int h)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();try(DataOutputStream d=new DataOutputStream(b)){
            d.writeInt(sequence);d.writeInt(w);d.writeInt(h);d.writeInt(0);d.writeInt(0);
            d.writeShort(DELAY_MS);d.writeShort(1000);d.writeByte(0);d.writeByte(0);
        }return b.toByteArray();
    }
    private static int[] pixels(Bitmap source,int w,int h,CreativeMotionPlan plan,int frame){
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        try{
            Canvas c=new Canvas(b);float scale=Math.min((w-32f)/source.getWidth(),(h-44f)/source.getHeight());
            if(plan.scale(frame)!=100)scale*=plan.scale(frame)/100f;
            float sw=source.getWidth()*scale,sh=source.getHeight()*scale;
            RectF r=new RectF((w-sw)/2+plan.x(frame),(h-sh)/2+plan.y(frame),(w+sw)/2+plan.x(frame),(h+sh)/2+plan.y(frame));
            c.drawBitmap(source,null,r,new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG));
            int[] result=new int[w*h];b.getPixels(result,0,w,0,0,w,h);return result;
        }finally{b.recycle();}
    }
    private static byte[] compress(int[] pixels,int w,int h)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();Deflater compressor=new Deflater(Deflater.BEST_COMPRESSION);
        try(DeflaterOutputStream z=new DeflaterOutputStream(b,compressor)){
            byte[] row=new byte[w*4+1];
            for(int y=0;y<h;y++){
                int p=1;
                for(int x=0;x<w;x++){
                    int argb=pixels[y*w+x];
                    row[p++]=(byte)(argb>>>16);row[p++]=(byte)(argb>>>8);row[p++]=(byte)argb;row[p++]=(byte)(argb>>>24);
                }
                z.write(row);
            }
        }finally{compressor.end();}
        return b.toByteArray();
    }
    static byte[] animate(Bitmap source,int w,int h)throws IOException{return animate(source,w,h,CreativeMotionPlan.BOUNCE);}
    static byte[] animate(Bitmap source,int w,int h,CreativeMotionPlan plan)throws IOException{
        if(plan==null||source==null||source.isRecycled()||!dimensions(w,h))throw new IOException("animated source");
        List<int[]> rendered=new ArrayList<>(FRAMES);
        for(int i=0;i<FRAMES;i++)rendered.add(pixels(source,w,h,plan,i));
        return encodeFrames(rendered,w,h);
    }
    /** Each original frame is fitted independently; no invented motion or background removal. */
    static byte[] animateFrames(List<Bitmap> source,int w,int h)throws IOException{
        if(source==null||source.size()!=FRAMES||!dimensions(w,h))throw new IOException("frame input");
        List<int[]> rendered=new ArrayList<>(FRAMES);
        for(Bitmap frame:source){
            if(frame==null||frame.isRecycled()||frame.getWidth()<1||frame.getHeight()<1)throw new IOException("bad frame");
            Bitmap fitted=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            try{
                float scale=Math.min((w-24f)/frame.getWidth(),(h-24f)/frame.getHeight());
                float sw=frame.getWidth()*scale,sh=frame.getHeight()*scale;
                new Canvas(fitted).drawBitmap(frame,null,new RectF((w-sw)/2,(h-sh)/2,(w+sw)/2,(h+sh)/2),new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG));
                int[] argb=new int[w*h];fitted.getPixels(argb,0,w,0,0,w,h);rendered.add(argb);
            }finally{fitted.recycle();}
        }
        return encodeFrames(rendered,w,h);
    }
    private static byte[] encodeFrames(List<int[]> rendered,int w,int h)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();int sequence=0;
        try(DataOutputStream d=new DataOutputStream(bytes)){
            d.write(MAGIC);chunk(d,"IHDR",header(w,h));chunk(d,"pHYs",new byte[]{0,0,14,(byte)196,0,0,14,(byte)196,1});
            chunk(d,"acTL",ints(FRAMES,LOOPS));
            for(int i=0;i<FRAMES;i++){
                chunk(d,"fcTL",control(sequence++,w,h));
                byte[] compressed=compress(rendered.get(i),w,h);
                if(i==0)chunk(d,"IDAT",compressed);
                else{
                    ByteArrayOutputStream frame=new ByteArrayOutputStream();frame.write(ints(sequence++));frame.write(compressed);
                    chunk(d,"fdAT",frame.toByteArray());
                }
                if(bytes.size()>=MAX_PNG)throw new IOException("animated image too large");
            }
            chunk(d,"IEND",new byte[0]);
        }
        byte[] out=bytes.toByteArray();readFrames(out,w,h,false);return out;
    }
    private static boolean dimensions(int w,int h){return (w==320&&h==270)||(w==240&&h==240);}
    private static byte[] take(DataInputStream d,String expect)throws IOException{
        if(d.available()<12)throw new IOException("missing "+expect);
        int length=d.readInt();if(length<0||length>d.available()-8||length>=MAX_PNG)throw new IOException("chunk length");
        byte[] type=new byte[4],data=new byte[length];d.readFully(type);d.readFully(data);
        CRC32 check=new CRC32();check.update(type);check.update(data);
        if((int)check.getValue()!=d.readInt()||!expect.equals(new String(type,StandardCharsets.US_ASCII)))throw new IOException("chunk integrity "+expect);
        return data;
    }
    private static int[] decode(byte[] compressed,int w,int h)throws IOException{
        int stride=1+w*4;byte[] raw=new byte[stride*h+1];Inflater z=new Inflater();
        try{
            z.setInput(compressed);int p=0;
            while(!z.finished()&&p<raw.length){
                int n=z.inflate(raw,p,raw.length-p);
                if(n==0){if(z.finished())break;throw new IOException("incomplete zlib");}
                p+=n;
            }
            if(!z.finished()||z.getRemaining()!=0||p!=stride*h)throw new IOException("frame size");
        }catch(DataFormatException e){throw new IOException("frame zlib",e);}finally{z.end();}
        int[] pixels=new int[w*h];boolean visible=false;
        for(int y=0;y<h;y++){
            int k=y*stride;if(raw[k++]!=0)throw new IOException("unexpected filter");
            for(int x=0;x<w;x++){
                int r=raw[k++]&255,g=raw[k++]&255,b=raw[k++]&255,a=raw[k++]&255;
                if(x<6||y<6||x>=w-6||y>=h-6){if(a!=0)throw new IOException("transparent margin");}
                else if(a>0)visible=true;
                pixels[y*w+x]=a==0?0:(a<<24)|(r<<16)|(g<<8)|b;
            }
        }
        if(!visible)throw new IOException("blank frame");
        return pixels;
    }
    /** Checks actual decompressed pixels, sequence, dimensions, CRC, finite loops and timing. */
    static List<int[]> readFrames(byte[] data,int w,int h,boolean keep)throws IOException{
        if(!dimensions(w,h)||data==null||data.length>=MAX_PNG||data.length<8||!Arrays.equals(MAGIC,Arrays.copyOf(data,8)))throw new IOException("APNG signature");
        List<int[]> result=new ArrayList<>();int[] previous=null;int sequence=0;
        try(DataInputStream d=new DataInputStream(new ByteArrayInputStream(data,8,data.length-8))){
            if(!Arrays.equals(take(d,"IHDR"),header(w,h)))throw new IOException("APNG format");
            if(!Arrays.equals(take(d,"pHYs"),new byte[]{0,0,14,(byte)196,0,0,14,(byte)196,1}))throw new IOException("APNG density");
            if(!Arrays.equals(take(d,"acTL"),ints(FRAMES,LOOPS)))throw new IOException("APNG frame or loop limit");
            for(int i=0;i<FRAMES;i++){
                if(!Arrays.equals(take(d,"fcTL"),control(sequence++,w,h)))throw new IOException("APNG frame control");
                byte[] encoded=take(d,i==0?"IDAT":"fdAT");
                if(i>0){
                    byte[] seq=ints(sequence++);
                    if(encoded.length<=4||!Arrays.equals(seq,Arrays.copyOf(encoded,4)))throw new IOException("APNG sequence");
                    encoded=Arrays.copyOfRange(encoded,4,encoded.length);
                }
                int[] pixels=decode(encoded,w,h);
                if(previous!=null&&Arrays.equals(previous,pixels))throw new IOException("identical adjacent frames");
                previous=pixels;if(keep)result.add(pixels);
            }
            if(take(d,"IEND").length!=0||d.available()!=0)throw new IOException("APNG trailing bytes");
        }
        return result;
    }
    private static byte[] entry(ZipFile zip,String name)throws IOException{
        ZipEntry e=zip.getEntry(name);
        if(e==null||e.isDirectory()||e.getSize()<1||e.getSize()>=MAX_PNG)throw new IOException("invalid image "+name);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();CRC32 crc=new CRC32();
        try(InputStream in=zip.getInputStream(e)){
            byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){
                if(n<=0||bytes.size()+n>=MAX_PNG)throw new IOException("image bounds");
                bytes.write(b,0,n);crc.update(b,0,n);
            }
        }
        if(bytes.size()!=e.getSize()||crc.getValue()!=e.getCrc())throw new IOException("ZIP CRC");
        return bytes.toByteArray();
    }
    private static void write(ZipOutputStream zip,String name,byte[] bytes)throws IOException{
        ZipEntry e=new ZipEntry(name);e.setTime(0);zip.putNextEntry(e);zip.write(bytes);zip.closeEntry();
    }
    static File build(File source,int count,File folder)throws IOException{return build(source,count,folder,CreativeMotionPlan.BOUNCE);}
    static File build(File source,int count,File folder,CreativeMotionPlan plan)throws IOException{
        if(plan==null||!supported(count))throw new IOException("animated sticker count");
        CreativeStaticPack.verify(source,count);
        if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("animated cache");
        File stage=File.createTempFile("motion-",".part",folder);
        try{
            try(ZipFile original=new ZipFile(source);FileOutputStream out=new FileOutputStream(stage);ZipOutputStream zip=new ZipOutputStream(out)){
                for(int i=1;i<=count+1;i++){
                    String name=i<=count?sticker(i):"main.png";byte[] bytes=entry(original,name);
                    Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
                    if(bitmap==null)throw new IOException("source decode");
                    try{write(zip,name,animate(bitmap,i<=count?320:240,i<=count?270:240,plan));}finally{bitmap.recycle();}
                }
                write(zip,"tab.png",entry(original,"tab.png"));zip.finish();zip.flush();out.getFD().sync();
            }
            validateContents(stage,count);
            String hash=CreativeStaticPack.digest(stage);File result=exact(folder,"animated-"+hash+".zip");
            if(result.exists()){verify(result,count);return result;}
            if(!stage.renameTo(result))throw new IOException("animated commit");
            verify(result,count);return result;
        }finally{if(stage.exists())stage.delete();}
    }
    /** Replace just the explicit slot in a new digest-named ZIP; all other PNG bytes are unchanged. */
    static File replaceFrames(File base,int count,int index,List<Bitmap> frames,File folder)throws IOException{
        if(index<0||index>count)throw new IOException("frame slot");
        verify(base,count);
        byte[] replacement=animateFrames(frames,index<count?320:240,index<count?270:240);
        if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("animated cache");
        File stage=File.createTempFile("clip-",".part",folder);
        try{
            try(ZipFile original=new ZipFile(base);FileOutputStream out=new FileOutputStream(stage);ZipOutputStream zip=new ZipOutputStream(out)){
                for(int i=0;i<=count;i++){
                    String name=i<count?sticker(i+1):"main.png";
                    write(zip,name,i==index?replacement:entry(original,name));
                }
                write(zip,"tab.png",entry(original,"tab.png"));zip.finish();zip.flush();out.getFD().sync();
            }
            validateContents(stage,count);
            File result=exact(folder,"animated-"+CreativeStaticPack.digest(stage)+".zip");
            if(result.exists()){verify(result,count);return result;}
            if(!stage.renameTo(result))throw new IOException("clip commit");
            verify(result,count);return result;
        }finally{if(stage.exists())stage.delete();}
    }
    private static void validateContents(File file,int count)throws IOException{
        if(!supported(count)||!file.isFile()||file.length()<=0||file.length()>=CreativeStaticPack.MAX_ZIP)throw new IOException("animated ZIP limit");
        Set<String> expected=new HashSet<>();for(int i=1;i<=count;i++)expected.add(sticker(i));
        expected.add("main.png");expected.add("tab.png");
        try(ZipFile zip=new ZipFile(file)){
            if(zip.size()!=expected.size())throw new IOException("animated entries");
            Enumeration<? extends ZipEntry> all=zip.entries();while(all.hasMoreElements()){
                if(!expected.remove(all.nextElement().getName()))throw new IOException("unexpected or duplicate entry");
            }
            if(!expected.isEmpty())throw new IOException("missing entry");
            Set<String> seen=new HashSet<>();
            for(int i=1;i<=count+1;i++){
                byte[] data=entry(zip,i<=count?sticker(i):"main.png");
                readFrames(data,i<=count?320:240,i<=count?270:240,false);
                if(i<=count&&!seen.add(CreativeStaticPack.digest(new ByteArrayInputStream(data))))throw new IOException("duplicate animation");
            }
            byte[] tab=entry(zip,"tab.png");CreativeStaticPack.verifyPng(tab,6);
            // Static tab must not have any animation control chunks.
            try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(tab,8,tab.length-8))){
                byte[] ihdr=take(in,"IHDR");if(ihdr.length!=13)throw new IOException("tab header");
                try(DataInputStream h=new DataInputStream(new ByteArrayInputStream(ihdr))){
                    if(h.readInt()!=96||h.readInt()!=74)throw new IOException("tab dimensions");
                }
                while(in.available()>0){
                    int n=in.readInt();byte[] type=new byte[4];in.readFully(type);
                    String name=new String(type,StandardCharsets.US_ASCII);
                    if(name.equals("acTL")||name.equals("fcTL")||name.equals("fdAT"))throw new IOException("animated tab");
                    if(n<0||n>in.available()-4||in.skipBytes(n+4)!=n+4)throw new IOException("tab chunk");
                }
            }
        }
    }
    static void verify(File file,int count)throws IOException{
        if(file==null||!file.isFile()||!file.getName().equals("animated-"+CreativeStaticPack.digest(file)+".zip"))throw new IOException("animated digest");
        validateContents(file,count);
    }
    /** Read one explicitly selected, digest-bound static PNG; do not hand the ZIP to AI. */
    static Bitmap motionReference(File source,int count,int index)throws IOException{
        if(!supported(count)||index<0||index>count)throw new IOException("motion reference selection");
        CreativeStaticPack.verify(source,count);
        try(ZipFile zip=new ZipFile(source)){
            byte[] bytes=entry(zip,index<count?sticker(index+1):"main.png");
            Bitmap image=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
            if(image==null)throw new IOException("source decode");
            if(image.getWidth()<1||image.getHeight()<1||image.getWidth()>370||image.getHeight()>320){
                image.recycle();throw new IOException("motion reference dimensions");
            }
            return image;
        }
    }
    /** Produce the exact eventual APNG pixels without writing a new ZIP or AI provenance. */
    static List<Bitmap> previewMotion(File source,int count,int index,CreativeMotionPlan plan)throws IOException{
        if(plan==null)throw new IOException("motion preview plan");
        Bitmap bitmap=motionReference(source,count,index);
        int w=index<count?320:240,h=index<count?270:240;
        List<Bitmap> images=new ArrayList<>();
        try{
            for(int[] pixels:readFrames(animate(bitmap,w,h,plan),w,h,true))
                images.add(Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888));
            return images;
        }catch(IOException|RuntimeException failure){for(Bitmap b:images)b.recycle();throw failure;}
        finally{bitmap.recycle();}
    }
    static List<Bitmap> preview(File file,int count,int index)throws IOException{
        if(index<0||index>count)throw new IOException("preview selection");
        verify(file,count);int w=index<count?320:240,h=index<count?270:240;List<Bitmap> images=new ArrayList<>();
        try(ZipFile zip=new ZipFile(file)){
            for(int[] pixels:readFrames(entry(zip,index<count?sticker(index+1):"main.png"),w,h,true))
                images.add(Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888));
            return images;
        }catch(IOException|RuntimeException e){for(Bitmap b:images)b.recycle();throw e;}
    }
}


