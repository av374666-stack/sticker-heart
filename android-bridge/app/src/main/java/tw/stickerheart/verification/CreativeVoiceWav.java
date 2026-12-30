package tw.stickerheart.verification;

import java.io.*;

/** Bounded, lossless PCM16 mono WAV. Stores captured samples without enhancement or synthesis. */
final class CreativeVoiceWav implements Closeable {
    static final int RATE=16000, MAX_SECONDS=120, MAX_SAMPLES=RATE*MAX_SECONDS, MIN_SAMPLES=RATE/5;
    private final RandomAccessFile out;
    private int samples;
    private boolean finished;
    CreativeVoiceWav(File file) throws IOException {
        out=new RandomAccessFile(file,"rw");
        try{out.setLength(0);out.write(new byte[44]);}catch(IOException e){out.close();throw e;}
    }
    int remaining(){return MAX_SAMPLES-samples;}
    int samples(){return samples;}
    void write(short[] data,int count) throws IOException {
        if(finished||count<0||count>data.length||count>remaining())throw new IOException("voice sample limit");
        byte[] bytes=new byte[count*2];
        for(int i=0;i<count;i++){bytes[2*i]=(byte)data[i];bytes[2*i+1]=(byte)(data[i]>>>8);}
        out.write(bytes);samples+=count;
    }
    private void le(int number,int bytes) throws IOException {for(int i=0;i<bytes;i++)out.write((number>>>(8*i))&255);}
    void finish() throws IOException {
        if(finished||samples<MIN_SAMPLES)throw new IOException("voice too short");
        out.seek(0);out.writeBytes("RIFF");le(36+samples*2,4);out.writeBytes("WAVEfmt ");le(16,4);
        le(1,2);le(1,2);le(RATE,4);le(RATE*2,4);le(2,2);le(16,2);out.writeBytes("data");le(samples*2,4);
        out.getFD().sync();finished=true;
    }
    @Override public void close() throws IOException {out.close();}
}
