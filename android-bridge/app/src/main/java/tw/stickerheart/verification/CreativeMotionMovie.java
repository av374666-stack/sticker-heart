package tw.stickerheart.verification;

import android.graphics.*;
import android.media.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.*;

/** Offline 2-second H.264/AAC MP4 from verified APNG frames and canonical owner-recorded PCM WAV. */
final class CreativeMotionMovie {
    static final int SIDE=320,RATE=16000,SECONDS=2,FRAME_US=200000,MAX_BYTES=8*1024*1024;
    private static final String PATTERN="movie-[0-9a-f]{64}\\.mp4";
    private CreativeMotionMovie(){}
    static byte[] voice(InputStream input,long size)throws IOException{
        if(size<44||size>CreativeAssetStore.AUDIO_LIMIT)throw new IOException("voice size");
        DataInputStream in=new DataInputStream(input);byte[] h=new byte[44];in.readFully(h);
        if(!at(h,0,"RIFF")||!at(h,8,"WAVEfmt ")||!at(h,36,"data")||le(h,16,4)!=16||le(h,20,2)!=1||le(h,22,2)!=1||le(h,24,4)!=RATE||le(h,28,4)!=RATE*2||le(h,32,2)!=2||le(h,34,2)!=16)throw new IOException("requires recorded PCM16 mono WAV");
        long length=le(h,40,4);if(length<CreativeVoiceWav.MIN_SAMPLES*2L||length%2!=0||length+44!=size||le(h,4,4)!=size-8)throw new IOException("WAV length");
        byte[] result=new byte[RATE*SECONDS*2];in.readFully(result,0,(int)Math.min(result.length,length));
        return result; // only the first two seconds, short recordings padded with silence.
    }
    private static boolean at(byte[] a,int off,String s){for(int i=0;i<s.length();i++)if(a[off+i]!=(byte)s.charAt(i))return false;return true;}
    private static long le(byte[] a,int off,int n){long v=0;for(int i=0;i<n;i++)v|=(long)(a[off+i]&255)<<(8*i);return v;}
    private static final class Sample {final byte[] bytes;final long pts;final int flags;Sample(byte[] b,long p,int f){bytes=b;pts=p;flags=f;}}
    private static final class Track {MediaFormat format;final List<Sample> samples=new ArrayList<>();}
    private interface Feeder {boolean done();long pts();int fill(MediaCodec codec,int index)throws IOException;}
    private static Track encode(MediaFormat requested,Feeder feeder)throws IOException{
        String name=new MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(requested);
        if(name==null)throw new IOException("codec unavailable");
        MediaCodec codec=MediaCodec.createByCodecName(name);boolean started=false;
        try{
            codec.configure(requested,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);codec.start();started=true;
            Track track=new Track();MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            boolean inputEnd=false,outputEnd=false;int total=0;long last=-1,deadline=android.os.SystemClock.elapsedRealtime()+30000;
            while(!outputEnd){
                if(android.os.SystemClock.elapsedRealtime()>deadline||Thread.currentThread().isInterrupted())throw new IOException("codec timeout");
                if(!inputEnd){int index=codec.dequeueInputBuffer(5000);if(index>=0){long pts=feeder.pts();if(feeder.done()){codec.queueInputBuffer(index,0,0,pts,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputEnd=true;}else{int n=feeder.fill(codec,index);if(n<1)throw new IOException("empty input");codec.queueInputBuffer(index,0,n,pts,0);}}}
                int out=codec.dequeueOutputBuffer(info,5000);
                if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){if(track.format!=null)throw new IOException("format changed");track.format=codec.getOutputFormat();}
                else if(out>=0){
                    try{
                        if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                            if(info.presentationTimeUs<last||info.presentationTimeUs<0||total+info.size>MAX_BYTES)throw new IOException("sample bounds");
                            ByteBuffer b=codec.getOutputBuffer(out);if(b==null||info.offset<0||info.offset+info.size>b.capacity())throw new IOException("sample buffer");
                            b.position(info.offset);b.limit(info.offset+info.size);byte[] data=new byte[info.size];b.get(data);total+=data.length;last=info.presentationTimeUs;
                            track.samples.add(new Sample(data,last,info.flags&MediaCodec.BUFFER_FLAG_KEY_FRAME));
                        }
                        outputEnd=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                    }finally{codec.releaseOutputBuffer(out,false);}
                }
            }
            if(track.format==null||track.samples.isEmpty())throw new IOException("empty encoder");
            for(String key:new String[]{"csd-0","csd-1","csd-2"})if(track.format.containsKey(key)){ByteBuffer source=track.format.getByteBuffer(key);if(source!=null){ByteBuffer copy=source.duplicate();byte[] bytes=new byte[copy.remaining()];copy.get(bytes);track.format.setByteBuffer(key,ByteBuffer.wrap(bytes));}}
            return track;
        }catch(RuntimeException error){throw new IOException("codec rejected",error);}
        finally{if(started)try{codec.stop();}catch(RuntimeException ignored){}codec.release();}
    }
    private static int clamp(int v){return Math.max(0,Math.min(255,v));}
    private static void put(Image.Plane plane,int x,int y,int v){ByteBuffer b=plane.getBuffer();b.put(b.position()+y*plane.getRowStride()+x*plane.getPixelStride(),(byte)clamp(v));}
    private static void fillImage(Image image,Bitmap bitmap)throws IOException{
        if(image==null||image.getWidth()!=SIDE||image.getHeight()!=SIDE||image.getPlanes().length!=3)throw new IOException("YUV input unavailable");
        Bitmap square=Bitmap.createBitmap(SIDE,SIDE,Bitmap.Config.ARGB_8888);int[] pixels=new int[SIDE*SIDE];
        try{
            Canvas canvas=new Canvas(square);canvas.drawColor(Color.WHITE);float scale=Math.min((float)SIDE/bitmap.getWidth(),(float)SIDE/bitmap.getHeight());
            float w=bitmap.getWidth()*scale,h=bitmap.getHeight()*scale;canvas.drawBitmap(bitmap,null,new RectF((SIDE-w)/2,(SIDE-h)/2,(SIDE+w)/2,(SIDE+h)/2),new Paint(Paint.FILTER_BITMAP_FLAG));
            square.getPixels(pixels,0,SIDE,0,0,SIDE,SIDE);
        }finally{square.recycle();}
        Image.Plane[] pl=image.getPlanes();
        for(int y=0;y<SIDE;y++)for(int x=0;x<SIDE;x++){int c=pixels[y*SIDE+x],r=Color.red(c),g=Color.green(c),b=Color.blue(c);put(pl[0],x,y,((66*r+129*g+25*b+128)>>8)+16);}
        for(int y=0;y<SIDE;y+=2)for(int x=0;x<SIDE;x+=2){int r=0,g=0,b=0;for(int dy=0;dy<2;dy++)for(int dx=0;dx<2;dx++){int c=pixels[(y+dy)*SIDE+x+dx];r+=Color.red(c);g+=Color.green(c);b+=Color.blue(c);}r/=4;g/=4;b/=4;put(pl[1],x/2,y/2,((-38*r-74*g+112*b+128)>>8)+128);put(pl[2],x/2,y/2,((112*r-94*g-18*b+128)>>8)+128);}
    }
    static File build(List<Bitmap> frames,byte[] pcm,File folder)throws IOException{
        if(frames==null||frames.size()!=CreativeAnimatedPack.FRAMES||pcm==null||pcm.length!=RATE*SECONDS*2)throw new IOException("media shape");
        if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("movie folder");
        File[] prior=folder.listFiles((d,n)->n.matches(PATTERN));if(prior==null||prior.length>=6)throw new IOException("movie cache capacity");
        MediaFormat video=MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC,SIDE,SIDE);
        video.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        video.setInteger(MediaFormat.KEY_BIT_RATE,500000);video.setInteger(MediaFormat.KEY_FRAME_RATE,5);video.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1);
        if(android.os.Build.VERSION.SDK_INT>=29)video.setInteger(MediaFormat.KEY_MAX_B_FRAMES,0);
        Track v=encode(video,new Feeder(){int i;public boolean done(){return i>=10;}public long pts(){return i*(long)FRAME_US;}public int fill(MediaCodec c,int index)throws IOException{Image image=c.getInputImage(index);fillImage(image,frames.get(i++%frames.size()));return SIDE*SIDE*3/2;}});
        MediaFormat audio=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,RATE,1);audio.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);audio.setInteger(MediaFormat.KEY_BIT_RATE,48000);
        Track a=encode(audio,new Feeder(){int off;public boolean done(){return off>=pcm.length;}public long pts(){return off/2L*1000000/RATE;}public int fill(MediaCodec c,int index)throws IOException{ByteBuffer buffer=c.getInputBuffer(index);if(buffer==null)throw new IOException("PCM buffer");buffer.clear();int n=Math.min(pcm.length-off,Math.min(2048,buffer.remaining()))&~1;buffer.put(pcm,off,n);off+=n;return n;}});
        File temp=File.createTempFile("stage-",".mp4",folder);MediaMuxer mux=null;boolean started=false;
        try{
            mux=new MediaMuxer(temp.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int vt=mux.addTrack(v.format),at=mux.addTrack(a.format);mux.start();started=true;
            int i=0,j=0;MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            while(i<v.samples.size()||j<a.samples.size()){
                boolean isVideo=j==a.samples.size()||(i<v.samples.size()&&v.samples.get(i).pts<=a.samples.get(j).pts);
                Sample s=isVideo?v.samples.get(i++):a.samples.get(j++);info.set(0,s.bytes.length,s.pts,s.flags);mux.writeSampleData(isVideo?vt:at,ByteBuffer.wrap(s.bytes),info);
            }
            mux.stop();started=false;mux.release();mux=null;verify(temp);
            String name="movie-"+digest(temp)+".mp4";File result=new File(folder,name);
            if(result.exists()){exact(folder,name);return result;}
            if(!temp.renameTo(result))throw new IOException("movie commit");return exact(folder,name);
        }catch(RuntimeException e){throw new IOException("movie mux",e);}
        finally{if(mux!=null){if(started)try{mux.stop();}catch(RuntimeException ignored){}mux.release();}if(temp.exists())temp.delete();}
    }
    static File exact(File folder,String name)throws IOException{
        if(name==null||!name.matches(PATTERN))throw new IOException("movie name");File f=new File(folder,name);
        if(!name.equals("movie-"+digest(f)+".mp4"))throw new IOException("movie digest");verify(f);return f;
    }
    private static String digest(File f)throws IOException{
        if(!f.isFile()||f.length()<1||f.length()>MAX_BYTES)throw new IOException("movie bytes");
        try(FileInputStream in=new FileInputStream(f)){MessageDigest d=MessageDigest.getInstance("SHA-256");byte[] b=new byte[32768];int n;while((n=in.read(b))>=0)d.update(b,0,n);StringBuilder s=new StringBuilder();for(byte x:d.digest())s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}
    }
    static void verify(File file)throws IOException{
        if(file.length()<1||file.length()>MAX_BYTES)throw new IOException("movie length");
        MediaExtractor ex=new MediaExtractor();try{
            ex.setDataSource(file.getAbsolutePath());if(ex.getTrackCount()!=2)throw new IOException("two tracks required");boolean video=false,audio=false;
            for(int i=0;i<2;i++){MediaFormat f=ex.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);long duration=f.getLong(MediaFormat.KEY_DURATION);
                if(duration<1600000||duration>2400000)throw new IOException("track duration");
                if(MediaFormat.MIMETYPE_VIDEO_AVC.equals(mime)&&f.getInteger(MediaFormat.KEY_WIDTH)==SIDE&&f.getInteger(MediaFormat.KEY_HEIGHT)==SIDE)video=true;
                else if(MediaFormat.MIMETYPE_AUDIO_AAC.equals(mime)&&f.getInteger(MediaFormat.KEY_SAMPLE_RATE)==RATE&&f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)==1)audio=true;
                else throw new IOException("track format");ex.selectTrack(i);ex.seekTo(0,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);int count=0;while(ex.getSampleTrackIndex()==i){count++;if(!ex.advance())break;}ex.unselectTrack(i);if(count<5)throw new IOException("too few samples");
            }if(!video||!audio)throw new IOException("missing stream");
        }catch(RuntimeException error){throw new IOException("movie unreadable",error);}finally{ex.release();}
    }
}
