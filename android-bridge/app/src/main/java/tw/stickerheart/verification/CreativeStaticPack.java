package tw.stickerheart.verification;

import android.graphics.*;
import android.text.*;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import tw.stickerheart.StaticZipValidator;

/** Local composition of user-owned source/captions. It neither generates AI art nor submits a product. */
final class CreativeStaticPack {
    static final int MAX_INPUT=4000,MAX_PNG=1000000;
    static final long MAX_ZIP=60000000L;
    private static final String NAME="pack-[0-9a-f]{64}\\.zip";
    private CreativeStaticPack(){}
    static List<String> captions(String input){
        if(input==null||input.length()>MAX_INPUT)throw new IllegalArgumentException("caption text limit");
        String[] lines=input.replace("\r\n","\n").replace('\r','\n').split("\n",-1);
        List<String> values=new ArrayList<>();Set<String> seen=new HashSet<>();
        for(String line:lines){
            String s=line.trim();if(s.isEmpty())continue;
            if(s.codePointCount(0,s.length())>24||!seen.add(s))throw new IllegalArgumentException("caption length or duplicate");
            values.add(s);
        }
        int count=values.size();if(count!=8&&count!=16&&count!=24&&count!=32&&count!=40)throw new IllegalArgumentException("caption count");
        return Collections.unmodifiableList(values);
    }
    static Bitmap compose(Bitmap source,String caption){
        Bitmap out=Bitmap.createBitmap(370,320,Bitmap.Config.ARGB_8888);
        try{
            Canvas canvas=new Canvas(out);canvas.drawColor(Color.TRANSPARENT,PorterDuff.Mode.CLEAR);
            if(source!=null)fit(canvas,source,new RectF(12,12,358,210));
            RectF region=source==null?new RectF(16,16,354,304):new RectF(16,216,354,308);
            TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
            paint.setTypeface(Typeface.create("sans-serif",Typeface.BOLD));paint.setColor(Color.WHITE);
            StaticLayout layout=null;
            for(int size=source==null?52:40;size>=20;size-=2){
                paint.setTextSize(size);
                StaticLayout candidate=StaticLayout.Builder.obtain(caption,0,caption.length(),paint,(int)region.width())
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(true).build();
                if(candidate.getHeight()<=region.height()-8&&candidate.getLineCount()<=(source==null?4:2)){layout=candidate;break;}
            }
            if(layout==null)throw new IllegalArgumentException("caption does not fit");
            canvas.save();canvas.translate(region.left,region.top+(region.height()-layout.getHeight())/2);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(5);paint.setStrokeJoin(Paint.Join.ROUND);paint.setColor(0xff231a22);layout.draw(canvas);
            paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);layout.draw(canvas);canvas.restore();
            return out;
        }catch(RuntimeException e){out.recycle();throw e;}
    }
    private static void fit(Canvas canvas,Bitmap source,RectF region){
        float scale=Math.min(region.width()/source.getWidth(),region.height()/source.getHeight());
        float w=source.getWidth()*scale,h=source.getHeight()*scale;
        RectF dst=new RectF(region.centerX()-w/2,region.centerY()-h/2,region.centerX()+w/2,region.centerY()+h/2);
        canvas.drawBitmap(source,null,dst,new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG));
    }
    static Bitmap resizedCover(Bitmap first,int w,int h){
        Bitmap image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(image);c.drawColor(Color.TRANSPARENT,PorterDuff.Mode.CLEAR);
        fit(c,first,new RectF(8,8,w-8,h-8));return image;
    }
    /** Android PNG compression may omit DPI. Write a single valid 96dpi pHYs chunk. */
    static byte[] png(Bitmap bitmap)throws IOException{
        ByteArrayOutputStream raw=new ByteArrayOutputStream();if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,raw))throw new IOException("PNG encode");
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] bytes=raw.toByteArray();
        byte[] signature={(byte)137,80,78,71,13,10,26,10};
        if(bytes.length<33||!Arrays.equals(signature,Arrays.copyOf(bytes,8)))throw new IOException("PNG signature");
        out.write(signature);
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes,8,bytes.length-8));DataOutputStream data=new DataOutputStream(out)){
            boolean first=true,ended=false;
            while(in.available()>0){
                int length=in.readInt();if(length<0||length>in.available()-8)throw new IOException("PNG chunk bounds");
                byte[] type=new byte[4],body=new byte[length];in.readFully(type);in.readFully(body);int crc=in.readInt();
                String name=new String(type,java.nio.charset.StandardCharsets.US_ASCII);
                if(first&&!"IHDR".equals(name))throw new IOException("PNG header");
                first=false;
                if(!"pHYs".equals(name)){data.writeInt(length);data.write(type);data.write(body);data.writeInt(crc);}
                if("IHDR".equals(name)){
                    byte[] physical={0,0,14,(byte)196,0,0,14,(byte)196,1}; // 3780 pixels/m, about 96dpi
                    byte[] p={'p','H','Y','s'};CRC32 check=new CRC32();check.update(p);check.update(physical);
                    data.writeInt(physical.length);data.write(p);data.write(physical);data.writeInt((int)check.getValue());
                }
                if("IEND".equals(name)){ended=true;break;}
            }
            if(!ended||in.available()!=0)throw new IOException("PNG end");
        }
        byte[] result=out.toByteArray();if(result.length<1||result.length>MAX_PNG)throw new IOException("PNG size");
        return result;
    }
    private static void entry(ZipOutputStream zip,String name,Bitmap bitmap)throws IOException{
        byte[] data=png(bitmap);ZipEntry e=new ZipEntry(name);e.setTime(0);zip.putNextEntry(e);zip.write(data);zip.closeEntry();
    }
    interface SourceLoader {Bitmap load(int index)throws IOException;}
    static File build(File directory,Bitmap source,List<String> labels)throws IOException{
        return buildWithSources(directory,labels,index->source);
    }
    /** The caller owns and reuses/recycles source bitmaps; the builder owns only sticker renders. */
    static File buildWithSources(File directory,List<String> labels,SourceLoader sources)throws IOException{
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("preview folder");
        if(labels==null)throw new IOException("missing captions");
        StringBuilder text=new StringBuilder();for(String label:labels){if(text.length()>0)text.append('\n');text.append(label);}
        if(!captions(text.toString()).equals(labels))throw new IOException("invalid captions");
        File stage=File.createTempFile("render-",".part",directory);Bitmap first=null;
        try{
            try(FileOutputStream raw=new FileOutputStream(stage);ZipOutputStream zip=new ZipOutputStream(raw)){
                for(int i=0;i<labels.size();i++){
                    Bitmap sticker=compose(sources.load(i),labels.get(i));
                    try{entry(zip,String.format(Locale.ROOT,"%02d.png",i+1),sticker);if(i==0){first=sticker;sticker=null;}}
                    finally{if(sticker!=null)sticker.recycle();}
                }
                Bitmap main=resizedCover(first,240,240),tab=null;
                try{tab=resizedCover(first,96,74);entry(zip,"main.png",main);entry(zip,"tab.png",tab);}
                finally{main.recycle();if(tab!=null)tab.recycle();}
                zip.finish();zip.flush();raw.getFD().sync();
            }
            if(!StaticZipValidator.INSTANCE.validate(stage,labels.size()))throw new IOException("static ZIP preflight");
            verifyGeneratedContents(stage,labels.size());
            String hash=digest(stage);File result=new File(directory,"pack-"+hash+".zip");
            if(result.exists()){verify(result,labels.size());return result;}
            if(!stage.renameTo(result))throw new IOException("private preview commit");
            verify(result,labels.size());return result;
        }finally{if(first!=null)first.recycle();if(stage.exists())stage.delete();}
    }
    static String digest(InputStream in)throws IOException{
        try{
            MessageDigest md=MessageDigest.getInstance("SHA-256");byte[] b=new byte[32768];long size=0;int n;
            while((n=in.read(b))!=-1){if(n==0)throw new IOException("stalled input");size+=n;if(size>=MAX_ZIP)throw new IOException("ZIP limit");md.update(b,0,n);}
            if(size==0)throw new IOException("empty ZIP");StringBuilder out=new StringBuilder();
            for(byte x:md.digest())out.append(String.format(Locale.ROOT,"%02x",x&255));return out.toString();
        }catch(NoSuchAlgorithmException e){throw new IOException("digest unavailable",e);}
    }
    static String digest(File f)throws IOException{try(FileInputStream in=new FileInputStream(f)){return digest(in);}}
    static void verify(File f,int count)throws IOException{
        if(f==null||!f.isFile()||!f.getName().matches(NAME)||!f.getName().equals("pack-"+digest(f)+".zip")||
            !StaticZipValidator.INSTANCE.validate(f,count))throw new IOException("preview integrity");
        verifyGeneratedContents(f,count);
    }
    /** Independent checks of actual PNGs, not merely dimensions or the archive filename. */
    static void verifyGeneratedContents(File file,int count)throws IOException{
        Set<String> seen=new HashSet<>();
        try(ZipFile zip=new ZipFile(file)){
            for(int i=1;i<=count+2;i++){
                String name=i<=count?String.format(Locale.ROOT,"%02d.png",i):i==count+1?"main.png":"tab.png";
                ZipEntry e=zip.getEntry(name);if(e==null||e.getSize()<1||e.getSize()>MAX_PNG)throw new IOException("missing/oversize PNG");
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                try(InputStream in=zip.getInputStream(e)){
                    byte[] buf=new byte[8192];int size;while((size=in.read(buf))!=-1){
                        if(size<=0||bytes.size()+size>MAX_PNG)throw new IOException("PNG bounds");bytes.write(buf,0,size);
                    }
                }
                byte[] data=bytes.toByteArray();verifyPng(data,i<=count?10:6);
                if(i<=count&&!seen.add(digest(new ByteArrayInputStream(data))))throw new IOException("duplicate sticker image");
            }
        }
    }
    static void verifyPng(byte[] data,int margin)throws IOException{
        byte[] magic={(byte)137,80,78,71,13,10,26,10};
        if(data==null||data.length<33||data.length>MAX_PNG||!Arrays.equals(magic,Arrays.copyOf(data,8)))throw new IOException("PNG header");
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(data,8,data.length-8))){
            int density=0;boolean first=true,ended=false,seenIdat=false;
            while(in.available()>0){
                int size=in.readInt();if(size<0||size>in.available()-8)throw new IOException("PNG chunk length");
                byte[] type=new byte[4],body=new byte[size];in.readFully(type);in.readFully(body);int crc=in.readInt();
                CRC32 check=new CRC32();check.update(type);check.update(body);if((int)check.getValue()!=crc)throw new IOException("PNG CRC");
                String name=new String(type,java.nio.charset.StandardCharsets.US_ASCII);
                if(first&&!"IHDR".equals(name))throw new IOException("PNG IHDR");
                first=false;
                if("IDAT".equals(name))seenIdat=true;
                if("pHYs".equals(name)){
                    if(++density!=1||seenIdat||size!=9)throw new IOException("PNG physical dimensions");
                    try(DataInputStream d=new DataInputStream(new ByteArrayInputStream(body))){
                        int x=d.readInt(),y=d.readInt(),unit=d.readUnsignedByte();
                        if(x!=y||x<2835||unit!=1)throw new IOException("PNG resolution below 72dpi");
                    }
                }
                if("IEND".equals(name)){if(size!=0)throw new IOException("PNG end size");ended=true;break;}
            }
            if(!ended||!seenIdat||density!=1||in.available()!=0)throw new IOException("PNG incomplete");
        }
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,bounds);
        if(bounds.outWidth>370||bounds.outHeight>320||bounds.outWidth<=margin*2||bounds.outHeight<=margin*2)throw new IOException("PNG bounded decode");
        Bitmap bmp=BitmapFactory.decodeByteArray(data,0,data.length);if(bmp==null)throw new IOException("PNG decode");
        try{
            int w=bmp.getWidth(),h=bmp.getHeight();if(w>370||h>320||w<=margin*2||h<=margin*2)throw new IOException("PNG image bounds");
            int[] row=new int[w];boolean visible=false;
            for(int y=0;y<h;y++){
                bmp.getPixels(row,0,w,0,y,w,1);
                for(int x=0;x<w;x++){
                    int alpha=Color.alpha(row[x]);
                    if(x<margin||y<margin||x>=w-margin||y>=h-margin){
                        if(alpha!=0)throw new IOException("PNG transparent margin");
                    }else if(alpha>0)visible=true;
                }
            }
            if(!visible)throw new IOException("blank PNG");
        }finally{bmp.recycle();}
    }
    static File exact(File directory,String name)throws IOException{
        if(name==null||!name.matches(NAME))throw new IOException("invalid preview name");
        File f=new File(directory,name);
        if(!f.getCanonicalFile().equals(new File(directory.getCanonicalFile(),name)))throw new IOException("invalid preview location");
        return f;
    }
    static List<Bitmap> previews(File f,int count)throws IOException{
        verify(f,count);List<Bitmap> result=new ArrayList<>();
        try(ZipFile zip=new ZipFile(f)){
            for(int i=1;i<=count+2;i++){
                String name=i<=count?String.format(Locale.ROOT,"%02d.png",i):i==count+1?"main.png":"tab.png";
                ZipEntry e=zip.getEntry(name);if(e==null)throw new IOException("missing preview");
                try(InputStream in=zip.getInputStream(e)){
                    BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=i<=count?2:1;
                    Bitmap bitmap=BitmapFactory.decodeStream(in,null,opts);if(bitmap==null)throw new IOException("preview decode");result.add(bitmap);
                }
            }
            return result;
        }catch(IOException|RuntimeException e){for(Bitmap b:result)b.recycle();throw e;}
    }
    static void copyVerified(File f,int count,OutputStream out)throws IOException{
        verify(f,count);try(FileInputStream in=new FileInputStream(f)){
            byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
        }out.flush();
    }
}
