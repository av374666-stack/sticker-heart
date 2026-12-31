package tw.stickerheart.verification;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import java.io.*;
import java.util.*;
/** Validates actual local video and extracts a nearest keyframe without changing original bytes. */
final class CreativeVideoFrames {
    static final int MAX_SIDE=4096,PREVIEW_SIDE=1024,MAX_MS=120000;
    private CreativeVideoFrames(){}
    private static int metadata(MediaMetadataRetriever r,int key)throws IOException{
        String value=r.extractMetadata(key);if(value==null)throw new IOException("missing video metadata");
        try{return Integer.parseInt(value);}catch(NumberFormatException e){throw new IOException("metadata",e);}
    }
    static Bitmap frame(FileInputStream in,int position)throws IOException{
        if(position<0||position>2)throw new IOException("frame position");
        MediaMetadataRetriever retriever=new MediaMetadataRetriever();
        try{
            retriever.setDataSource(in.getFD());
            if(!"yes".equals(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)))throw new IOException("video required");
            int duration=metadata(retriever,MediaMetadataRetriever.METADATA_KEY_DURATION),width=metadata(retriever,MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH),height=metadata(retriever,MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            if(duration<200||duration>MAX_MS||width<1||height<1||width>MAX_SIDE||height>MAX_SIDE||(long)width*height>8_400_000)throw new IOException("video bounds");
            long time=(position==0?0:position==1?duration/2:Math.max(0,duration-200))*1000L;
            float scale=Math.min(1f,(float)PREVIEW_SIDE/Math.max(width,height));int w=Math.max(1,Math.round(width*scale)),h=Math.max(1,Math.round(height*scale));
            Bitmap b=Build.VERSION.SDK_INT>=27?retriever.getScaledFrameAtTime(time,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,w,h):retriever.getFrameAtTime(time,MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if(b==null)throw new IOException("video frame unavailable");
            if(Math.max(b.getWidth(),b.getHeight())>PREVIEW_SIDE){float s=(float)PREVIEW_SIDE/Math.max(b.getWidth(),b.getHeight());Bitmap resized=Bitmap.createScaledBitmap(b,Math.max(1,Math.round(b.getWidth()*s)),Math.max(1,Math.round(b.getHeight()*s)),true);if(resized!=b)b.recycle();b=resized;}
            return b;
        }catch(RuntimeException e){throw new IOException("video decode",e);}
        finally{try{retriever.release();}catch(Exception ignored){}}
    }
    /** Five actual decoded samples at 200 ms spacing from the explicitly selected full second. */
    static List<Bitmap> clip(FileInputStream in,int startMs)throws IOException{
        if(startMs<0||startMs>MAX_MS-1000||startMs%1000!=0)throw new IOException("clip start");
        MediaMetadataRetriever retriever=new MediaMetadataRetriever();List<Bitmap> frames=new ArrayList<>();
        boolean complete=false;
        try{
            retriever.setDataSource(in.getFD());
            if(!"yes".equals(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)))throw new IOException("video required");
            int duration=metadata(retriever,MediaMetadataRetriever.METADATA_KEY_DURATION),width=metadata(retriever,MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH),height=metadata(retriever,MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            if(duration<startMs+1000||duration>MAX_MS||width<1||height<1||width>MAX_SIDE||height>MAX_SIDE||(long)width*height>8_400_000)throw new IOException("clip bounds");
            float scale=Math.min(1f,320f/Math.max(width,height));int w=Math.max(1,Math.round(width*scale)),h=Math.max(1,Math.round(height*scale));
            for(int i=0;i<CreativeAnimatedPack.FRAMES;i++){
                long time=(startMs+i*CreativeAnimatedPack.DELAY_MS)*1000L;
                Bitmap b=Build.VERSION.SDK_INT>=27?retriever.getScaledFrameAtTime(time,MediaMetadataRetriever.OPTION_CLOSEST,w,h):retriever.getFrameAtTime(time,MediaMetadataRetriever.OPTION_CLOSEST);
                if(b==null)throw new IOException("clip sample unavailable");
                if(Math.max(b.getWidth(),b.getHeight())>320){
                    float factor=320f/Math.max(b.getWidth(),b.getHeight());
                    Bitmap small;
                    try{small=Bitmap.createScaledBitmap(b,Math.max(1,Math.round(b.getWidth()*factor)),Math.max(1,Math.round(b.getHeight()*factor)),true);}
                    catch(RuntimeException e){b.recycle();throw e;}
                    if(small!=b)b.recycle();b=small;
                }
                frames.add(b);
            }
            complete=true;return frames;
        }catch(RuntimeException e){throw new IOException("clip decode",e);}
        finally{
            try{retriever.release();}catch(Exception ignored){}
            if(!complete)for(Bitmap b:frames)b.recycle();
        }
    }
    static void validate(File file)throws IOException{
        try(FileInputStream in=new FileInputStream(file)){Bitmap b=frame(in,1);b.recycle();}
    }
    static byte[] png(Bitmap bitmap)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out)||out.size()<1||out.size()>CreativeAssetStore.IMAGE_LIMIT)throw new IOException("still PNG");return out.toByteArray();
    }
}

