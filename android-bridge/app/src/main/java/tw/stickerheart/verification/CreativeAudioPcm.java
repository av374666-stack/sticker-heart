package tw.stickerheart.verification;
import android.media.*;
import java.io.*;
import java.nio.*;
/** Decode explicitly selected local audio, mix down and resample to the movie's fixed two seconds. */
final class CreativeAudioPcm {
    private static final int TARGET=CreativeMotionMovie.RATE*CreativeMotionMovie.SECONDS;
    private CreativeAudioPcm(){}
    static byte[] firstTwoSeconds(FileInputStream in,long size)throws IOException{
        try{return CreativeMotionMovie.voice(in,size);}catch(IOException notCanonical){in.getChannel().position(0);}
        if(size<=0||size>CreativeAssetStore.AUDIO_LIMIT)throw new IOException("audio size");
        MediaExtractor extractor=new MediaExtractor();MediaCodec decoder=null;boolean started=false;
        try{
            extractor.setDataSource(in.getFD());int track=-1;MediaFormat format=null;
            for(int i=0;i<extractor.getTrackCount();i++){
                MediaFormat f=extractor.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);
                if(mime==null)throw new IOException("missing mime");
                if(mime.startsWith("video/"))throw new IOException("audio-only source required");
                if(mime.startsWith("audio/")){if(track!=-1)throw new IOException("multiple audio tracks");track=i;format=f;}
            }
            if(track<0||format==null)throw new IOException("missing audio track");
            extractor.selectTrack(track);decoder=MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            decoder.configure(format,null,null,0);decoder.start();started=true;
            int rate=0,channels=0,count=0;short[] mono=null;
            boolean inputEnd=false,outputEnd=false;long deadline=android.os.SystemClock.elapsedRealtime()+20000;
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            while(!outputEnd&&(mono==null||count<mono.length)){
                if(android.os.SystemClock.elapsedRealtime()>deadline||Thread.currentThread().isInterrupted())throw new IOException("audio decode timeout");
                if(!inputEnd){int index=decoder.dequeueInputBuffer(5000);if(index>=0){
                    ByteBuffer input=decoder.getInputBuffer(index);if(input==null)throw new IOException("input");
                    input.clear();int n=extractor.readSampleData(input,0);long pts=extractor.getSampleTime();
                    if(n<0){decoder.queueInputBuffer(index,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputEnd=true;}
                    else{decoder.queueInputBuffer(index,0,n,Math.max(0,pts),0);extractor.advance();}
                }}
                int index=decoder.dequeueOutputBuffer(info,5000);
                if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    MediaFormat output=decoder.getOutputFormat();int nextRate=output.getInteger(MediaFormat.KEY_SAMPLE_RATE),nextChannels=output.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    int encoding=output.containsKey(MediaFormat.KEY_PCM_ENCODING)?output.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;
                    if(nextRate<8000||nextRate>96000||nextChannels<1||nextChannels>8||encoding!=AudioFormat.ENCODING_PCM_16BIT)throw new IOException("unsupported PCM output");
                    if(mono!=null&&(nextRate!=rate||nextChannels!=channels))throw new IOException("audio format changed");
                    rate=nextRate;channels=nextChannels;if(mono==null)mono=new short[rate*CreativeMotionMovie.SECONDS];
                }else if(index>=0){
                    try{
                        if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                            if(mono==null||info.size%(channels*2)!=0)throw new IOException("PCM frame alignment");
                            ByteBuffer buffer=decoder.getOutputBuffer(index);if(buffer==null||info.offset<0||info.offset+info.size>buffer.capacity())throw new IOException("PCM buffer");
                            buffer.position(info.offset);buffer.limit(info.offset+info.size);buffer.order(ByteOrder.LITTLE_ENDIAN);
                            while(buffer.remaining()>=channels*2&&count<mono.length){int sum=0;for(int c=0;c<channels;c++)sum+=buffer.getShort();mono[count++]=(short)(sum/channels);}
                        }
                        outputEnd=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                    }finally{decoder.releaseOutputBuffer(index,false);}
                }
            }
            if(mono==null||count<rate/5)throw new IOException("audio too short");
            return resample(mono,count,rate);
        }catch(RuntimeException e){throw new IOException("audio decode unavailable",e);}
        finally{if(decoder!=null){if(started)try{decoder.stop();}catch(RuntimeException ignored){}decoder.release();}extractor.release();}
    }
    static byte[] resample(short[] source,int count,int rate){
        if(source==null||rate<8000||rate>96000||count<1||count>source.length||count>rate*2)throw new IllegalArgumentException("PCM shape");
        byte[] output=new byte[TARGET*2];
        for(int i=0;i<TARGET;i++){
            long scaled=(long)i*rate;int pos=(int)(scaled/CreativeMotionMovie.RATE);
            if(pos>=count)break;
            int next=Math.min(pos+1,count-1),frac=(int)(scaled%CreativeMotionMovie.RATE);
            int value=(int)(((long)source[pos]*(CreativeMotionMovie.RATE-frac)+(long)source[next]*frac)/CreativeMotionMovie.RATE);
            output[i*2]=(byte)value;output[i*2+1]=(byte)(value>>>8);
        }return output;
    }
}
