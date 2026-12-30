package tw.stickerheart.verification;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import java.io.*;

/** Actual offline decode/preview of explicitly chosen assets; not transcription or generation. */
final class CreativeMedia {
    private CreativeMedia(){}
    static void validateImage(File file) throws IOException {
        try(FileInputStream in=new FileInputStream(file)){
            Bitmap image=LocalCreativeOcr.decode(in);image.recycle();
        }
    }
    static void validateAudio(File file) throws IOException {
        MediaMetadataRetriever reader=new MediaMetadataRetriever();
        try(FileInputStream in=new FileInputStream(file)){
            reader.setDataSource(in.getFD());
            String audio=reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO);
            String video=reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO);
            String duration=reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if(!"yes".equals(audio)||"yes".equals(video)||duration==null||Long.parseLong(duration)<=0)throw new IOException("audio required");
        }catch(RuntimeException failure){throw new IOException("unreadable audio",failure);}
        finally{try{reader.release();}catch(Exception ignored){}}
    }
    static MediaPlayer prepareAudio(FileInputStream in) throws IOException {
        MediaPlayer player=new MediaPlayer();
        try{player.setDataSource(in.getFD());player.setAudioAttributes(new android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
            player.prepare();return player;
        }catch(IOException|RuntimeException failure){player.release();throw failure;}
    }
}
