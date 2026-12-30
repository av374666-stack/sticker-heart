package tw.stickerheart.verification;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.*;
import android.os.SystemClock;
import java.io.*;

/** Foreground-only recording. A finished clip remains private until explicit save or discard. */
final class CreativeVoiceCapture {
    private static final Object LOCK=new Object();
    private final File directory,pending,stage;
    CreativeVoiceCapture(File directory){
        this.directory=directory;pending=new File(directory,"pending.wav");stage=new File(directory,"recording.part");
    }
    static final class Session {
        private volatile boolean stop,started;
        synchronized void requestStop(){stop=true;}
        boolean started(){return started;}
        synchronized boolean start(AudioRecord record){
            if(stop)return false;
            record.startRecording();
            if(record.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException("microphone not recording");
            started=true;return true;
        }
    }
    boolean hasPending() {synchronized(LOCK){return pending.exists();}}
    private void ensure() throws IOException{
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("voice storage unavailable");
    }
    void capture(Context context,Session session) throws IOException {
        // No background service, network, or automatic microphone permission.
        synchronized(LOCK){
            if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)throw new IOException("microphone permission required");
            if(session.stop)throw new IOException("recording cancelled");
            ensure();
            if(pending.exists())throw new IOException("pending voice must be preserved");
            if(stage.exists()&&!stage.delete())throw new IOException("staging unavailable");
            AudioRecord record=null;
            try{
                int minimum=AudioRecord.getMinBufferSize(CreativeVoiceWav.RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
                if(minimum<=0||minimum>262144)throw new IOException("microphone format unavailable");
                record=new AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(CreativeVoiceWav.RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(minimum,8192)).build();
                if(record.getState()!=AudioRecord.STATE_INITIALIZED)throw new IOException("microphone unavailable");
                try(CreativeVoiceWav wav=new CreativeVoiceWav(stage)){
                    if(!session.start(record))throw new IOException("recording cancelled");
                    long deadline=SystemClock.elapsedRealtime()+CreativeVoiceWav.MAX_SECONDS*1000L;
                    short[] buffer=new short[1024];
                    while(!session.stop&&wav.remaining()>0&&SystemClock.elapsedRealtime()<deadline){
                        int count=record.read(buffer,0,Math.min(buffer.length,wav.remaining()),AudioRecord.READ_NON_BLOCKING);
                        if(count<0)throw new IOException("microphone read failed");
                        if(count>0)wav.write(buffer,count);
                        else SystemClock.sleep(10);
                    }
                    record.stop();record.release();record=null;
                    wav.finish();
                }
                CreativeMedia.validateAudio(stage);
                if(pending.exists()||!stage.renameTo(pending))throw new IOException("cannot preserve voice");
            }catch(RuntimeException e){throw new IOException("recording unavailable",e);}
            finally{
                if(record!=null){try{if(record.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING)record.stop();}catch(RuntimeException ignored){}finally{record.release();}}
                if(stage.exists())stage.delete();
            }
        }
    }
    MediaPlayer preview() throws IOException{
        synchronized(LOCK){try(FileInputStream in=new FileInputStream(pending)){return CreativeMedia.prepareAudio(in);}}
    }
    CreativeAssetStore.Asset save(CreativeAssetStore store) throws IOException {
        synchronized(LOCK){
            CreativeAssetStore.Asset asset;
            try(FileInputStream in=new FileInputStream(pending)){asset=store.importOriginal(CreativeAssetStore.Kind.AUDIO,in,CreativeMedia::validateAudio);}
            // If deletion fails retain the pending file; deduplication makes retry safe.
            pending.delete();return asset;
        }
    }
    void discard() throws IOException{
        synchronized(LOCK){if(pending.exists()&&!pending.delete())throw new IOException("cannot discard pending voice");}
    }
}
