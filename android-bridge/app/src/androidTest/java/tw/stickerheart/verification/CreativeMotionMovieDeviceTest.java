package tw.stickerheart.verification;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.*;
import java.nio.ByteBuffer;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
@RunWith(AndroidJUnit4.class)
public final class CreativeMotionMovieDeviceTest {
    @Test public void actualTwoTrackMovieFromPrivateVoiceAndFrames()throws Exception{
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        File folder=new File(context.getCacheDir(),"motion-movie-test-"+UUID.randomUUID());assertTrue(folder.mkdirs());
        File wav=new File(folder,"original.wav");List<Bitmap> frames=new ArrayList<>();
        try{
            try(CreativeVoiceWav writer=new CreativeVoiceWav(wav)){short[] samples=new short[CreativeVoiceWav.RATE];for(int i=0;i<samples.length;i++)samples[i]=(short)(i%20<10?1000:-1000);writer.write(samples,samples.length);writer.finish();}
            String original=CreativeStaticPack.digest(wav);byte[] pcm;try(FileInputStream in=new FileInputStream(wav)){pcm=CreativeMotionMovie.voice(in,wav.length());}
            assertEquals(64000,pcm.length);assertEquals(0,pcm[pcm.length-1]);
            for(int i=0;i<5;i++){Bitmap b=Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888);b.eraseColor(Color.rgb(i*40,100,180));frames.add(b);}
            File movie=CreativeMotionMovie.build(frames,pcm,folder);assertTrue(movie.length()>0);assertEquals(movie,CreativeMotionMovie.exact(folder,movie.getName()));assertEquals(original,CreativeStaticPack.digest(wav));
            MediaMetadataRetriever reader=new MediaMetadataRetriever();
            try{reader.setDataSource(movie.getAbsolutePath());Bitmap first=reader.getFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST);assertNotNull(first);try{assertEquals(320,first.getWidth());}finally{first.recycle();}}finally{reader.release();}
            try{CreativeMotionMovie.voice(new ByteArrayInputStream(new byte[44]),44);fail("invalid WAV accepted");}catch(IOException expected){}
            // Actual encoded video is imported and retained byte-for-byte. Extract a separate still.
            File privateFolder=new File(folder,"private");CreativeAssetStore store=new CreativeAssetStore(privateFolder);
            String movieHash=CreativeStaticPack.digest(movie);
            CreativeAssetStore.Asset clip;
            try(FileInputStream in=new FileInputStream(movie)){clip=store.importOriginal(CreativeAssetStore.Kind.VIDEO,in,CreativeVideoFrames::validate);}
            assertEquals(movieHash,clip.digest);assertEquals(CreativeAssetStore.Kind.VIDEO,clip.kind);
            byte[] png;try(FileInputStream in=store.openVerified(clip)){
                Bitmap still=CreativeVideoFrames.frame(in,1);
                try{assertTrue(still.getWidth()>0);png=CreativeVideoFrames.png(still);}finally{still.recycle();}
            }
            // Use decoded video samples, not the original synthetic input bitmaps, for a new APNG ZIP.
            File staticPack=CreativeStaticPack.build(folder,null,CreativeStaticPack.captions("一\n二\n三\n四\n五\n六\n七\n八"));
            File base=CreativeAnimatedPack.build(staticPack,8,folder);String baseHash=CreativeStaticPack.digest(base);
            List<Bitmap> clipFrames;
            try(FileInputStream in=store.openVerified(clip)){clipFrames=CreativeVideoFrames.clip(in,0);}
            try{
                assertEquals(5,clipFrames.size());
                File replaced=CreativeAnimatedPack.replaceFrames(base,8,2,clipFrames,folder);
                assertNotEquals(base.getName(),replaced.getName());CreativeAnimatedPack.verify(replaced,8);
                try(java.util.zip.ZipFile previous=new java.util.zip.ZipFile(base);java.util.zip.ZipFile next=new java.util.zip.ZipFile(replaced)){
                    for(int i=0;i<10;i++){
                        String name=i<8?String.format(Locale.ROOT,"%02d.png",i+1):i==8?"main.png":"tab.png";
                        try(InputStream old=previous.getInputStream(previous.getEntry(name));InputStream current=next.getInputStream(next.getEntry(name))){
                            byte[] x=old.readAllBytes(),y=current.readAllBytes();
                            if(i!=2)assertArrayEquals(x,y);
                            else{
                                assertFalse(Arrays.equals(x,y));
                                List<int[]> decoded=CreativeAnimatedPack.readFrames(y,320,270,true);
                                assertEquals(5,decoded.size());
                                for(int f=0;f<5;f++){
                                    int actual=decoded.get(f)[135*320+160],source=clipFrames.get(f).getPixel(clipFrames.get(f).getWidth()/2,clipFrames.get(f).getHeight()/2);
                                    assertEquals(source,actual);assertEquals(0,decoded.get(f)[0]);
                                }
                            }
                        }
                    }
                }
                // Exercise the same alpha-mask transform used by the model, on real decoded clip frames.
                // Deterministic test masks are not evidence of inference or model availability.
                List<Bitmap> cutoutFrames=new ArrayList<>();
                try{
                    for(Bitmap frame:clipFrames){
                        int w=frame.getWidth(),h=frame.getHeight();float[] mask=new float[w*h];
                        for(int y=h/3;y<2*h/3;y++)for(int x=w/3;x<2*w/3;x++)mask[y*w+x]=1f;
                        cutoutFrames.add(CreativeSubjectCutout.apply(frame,java.nio.FloatBuffer.wrap(mask)));
                    }
                    File cutout=CreativeAnimatedPack.replaceFrames(replaced,8,2,cutoutFrames,folder);
                    assertNotEquals(replaced.getName(),cutout.getName());CreativeAnimatedPack.verify(cutout,8);
                    List<Bitmap> preview=CreativeAnimatedPack.preview(cutout,8,2);
                    try{
                        for(int f=0;f<5;f++){
                            assertEquals(clipFrames.get(f).getPixel(clipFrames.get(f).getWidth()/2,clipFrames.get(f).getHeight()/2),preview.get(f).getPixel(160,135));
                            assertEquals(0,preview.get(f).getPixel(70,135));
                        }
                    }finally{for(Bitmap b:preview)b.recycle();}
                    try(java.util.zip.ZipFile old=new java.util.zip.ZipFile(replaced);java.util.zip.ZipFile next=new java.util.zip.ZipFile(cutout)){
                        for(int i=0;i<10;i++)if(i!=2){
                            String name=i<8?String.format(Locale.ROOT,"%02d.png",i+1):i==8?"main.png":"tab.png";
                            try(InputStream x=old.getInputStream(old.getEntry(name));InputStream y=next.getInputStream(next.getEntry(name))){assertArrayEquals(x.readAllBytes(),y.readAllBytes());}
                        }
                    }
                }finally{for(Bitmap frame:cutoutFrames)frame.recycle();}
                try{CreativeAnimatedPack.replaceFrames(base,8,9,clipFrames,folder);fail("invalid slot");}catch(IOException expected){}
                List<Bitmap> same=Collections.nCopies(5,clipFrames.get(0));
                try{CreativeAnimatedPack.replaceFrames(base,8,2,same,folder);fail("static clip");}catch(IOException expected){}
                assertEquals(baseHash,CreativeStaticPack.digest(base));assertEquals(movieHash,CreativeStaticPack.digest(movie));
                try(FileInputStream in=store.openVerified(clip)){try{CreativeVideoFrames.clip(in,2000);fail("clip beyond duration");}catch(IOException expected){}}
            }finally{for(Bitmap frame:clipFrames)frame.recycle();}
            CreativeAssetStore.Asset image=store.importOriginal(CreativeAssetStore.Kind.IMAGE,new ByteArrayInputStream(png),CreativeMedia::validateImage);
            Map<String,Bitmap> thumbs=CreativeSourcePreview.read(store,store.list());
            try{assertTrue(thumbs.containsKey(image.name()));assertFalse(thumbs.containsKey(clip.name()));}finally{CreativeSourcePreview.release(thumbs);}
            try(FileInputStream in=store.openVerified(clip)){assertEquals(movieHash,CreativeStaticPack.digest(in));}
            // Remux the actual encoded AAC track to an audio-only file and decode it using the new path.
            File audioFile=new File(folder,"audio-only.m4a");copyAudioOnly(movie,audioFile);
            String audioHash=CreativeStaticPack.digest(audioFile);byte[] decoded;
            try(FileInputStream in=new FileInputStream(audioFile)){decoded=CreativeAudioPcm.firstTwoSeconds(in,audioFile.length());}
            assertEquals(64000,decoded.length);
            boolean nonzero=false;for(byte value:decoded)if(value!=0){nonzero=true;break;}assertTrue("AAC decode returned only silence",nonzero);
            assertEquals(audioHash,CreativeStaticPack.digest(audioFile));
            try(FileInputStream in=new FileInputStream(movie)){CreativeAudioPcm.firstTwoSeconds(in,movie.length());fail("video accepted as audio-only");}catch(IOException expected){}
            short[] half={1000,-1000,2000,-2000};byte[] resample=CreativeAudioPcm.resample(half,4,8000);
            assertEquals(64000,resample.length);assertEquals((byte)0xe8,resample[0]);assertEquals((byte)0x03,resample[1]);assertEquals(0,resample[resample.length-1]);
            for(CreativeAssetStore.Asset a:store.list())store.remove(a);privateFolder.delete();
        }finally{for(Bitmap b:frames)b.recycle();File[] list=folder.listFiles();if(list!=null)for(File f:list){if(f.isDirectory()){File[] children=f.listFiles();if(children!=null)for(File c:children)c.delete();}f.delete();}folder.delete();}
    }
    private static void copyAudioOnly(File movie,File output)throws Exception{
        MediaExtractor ex=new MediaExtractor();MediaMuxer mux=null;boolean started=false;
        try{
            ex.setDataSource(movie.getAbsolutePath());int track=-1;MediaFormat format=null;
            for(int i=0;i<ex.getTrackCount();i++){MediaFormat f=ex.getTrackFormat(i);if(f.getString(MediaFormat.KEY_MIME).startsWith("audio/")){track=i;format=f;break;}}
            assertTrue(track>=0);ex.selectTrack(track);mux=new MediaMuxer(output.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int target=mux.addTrack(format);mux.start();started=true;ByteBuffer buffer=ByteBuffer.allocate(65536);MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            while(true){buffer.clear();int n=ex.readSampleData(buffer,0);if(n<0)break;info.set(0,n,ex.getSampleTime(),MediaCodec.BUFFER_FLAG_KEY_FRAME);mux.writeSampleData(target,buffer,info);ex.advance();}
            mux.stop();started=false;
        }finally{if(mux!=null){if(started)try{mux.stop();}catch(RuntimeException ignored){}mux.release();}ex.release();}
    }
}

