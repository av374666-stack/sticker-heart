package tw.stickerheart.verification;

import android.content.Context;
import android.graphics.Bitmap;
import com.google.android.gms.common.moduleinstall.ModuleInstall;
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter;
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Optional Google Play services on-device foreground model. Never silently downloads or fabricates a cutout. */
final class CreativeSubjectCutout {
    static final int SIDE=768;
    static final class ModelMissing extends Exception {}
    private CreativeSubjectCutout(){}
    private static SubjectSegmenter client(){
        return SubjectSegmentation.getClient(new SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build());
    }
    static Bitmap run(Context context,Bitmap source)throws Exception{
        checkSource(source);
        SubjectSegmenter segmenter=client();
        try{
            if(!Tasks.await(ModuleInstall.getClient(context).areModulesAvailable(segmenter),15,TimeUnit.SECONDS).areModulesAvailable())throw new ModelMissing();
            FloatBuffer mask=Tasks.await(segmenter.process(InputImage.fromBitmap(source,0)),45,TimeUnit.SECONDS).getForegroundConfidenceMask();
            return apply(source,mask);
        }finally{close(segmenter);}
    }
    /** Reuse one available model for all five selected frames. No partial result is returned. */
    static List<Bitmap> runClip(Context context,List<Bitmap> source)throws Exception{
        if(source==null||source.size()!=CreativeAnimatedPack.FRAMES)throw new IOException("cutout clip count");
        for(Bitmap frame:source)checkSource(frame);
        SubjectSegmenter segmenter=client();List<Bitmap> output=new ArrayList<>();boolean done=false;
        try{
            if(!Tasks.await(ModuleInstall.getClient(context).areModulesAvailable(segmenter),15,TimeUnit.SECONDS).areModulesAvailable())throw new ModelMissing();
            for(Bitmap frame:source){
                FloatBuffer mask=Tasks.await(segmenter.process(InputImage.fromBitmap(frame,0)),45,TimeUnit.SECONDS).getForegroundConfidenceMask();
                output.add(apply(frame,mask));
            }
            done=true;return output;
        }finally{
            try{close(segmenter);}finally{if(!done)for(Bitmap frame:output)frame.recycle();}
        }
    }
    /** Only after specific user consent; installation acknowledgement is not model readiness. */
    static void requestDownload(Context context)throws Exception{
        SubjectSegmenter segmenter=client();
        try{
            Tasks.await(ModuleInstall.getClient(context).installModules(ModuleInstallRequest.newBuilder().addApi(segmenter).build()),30,TimeUnit.SECONDS);
        }finally{close(segmenter);}
    }
    private static void close(SubjectSegmenter segmenter){try{segmenter.close();}catch(RuntimeException ignored){}}
    private static void checkSource(Bitmap source)throws IOException{
        if(source==null||source.isRecycled()||source.getWidth()<2||source.getHeight()<2||source.getWidth()>SIDE||source.getHeight()>SIDE)throw new IOException("cutout bounds");
    }
    /** Actual alpha compositing from a model mask. No color invention, no alpha resurrection. */
    static Bitmap apply(Bitmap source,FloatBuffer raw)throws IOException{
        checkSource(source);
        int w=source.getWidth(),h=source.getHeight(),n=w*h;
        if(raw==null||raw.remaining()!=n)throw new IOException("foreground mask size");
        FloatBuffer mask=raw.asReadOnlyBuffer();
        int[] pixels=new int[n];source.getPixels(pixels,0,w,0,0,w,h);
        int visible=0,clear=0,removed=0,original=0;
        for(int i=0;i<n;i++){
            float c=mask.get();if(!Float.isFinite(c)||c<0||c>1)throw new IOException("foreground confidence");
            int alpha=pixels[i]>>>24;
            if(alpha>=128)original++;
            float weight=Math.max(0,Math.min(1,(c-.1f)/.8f));
            int a=Math.round(alpha*weight);
            if(a>=128)visible++;
            if(a==0){clear++;if(alpha>=128)removed++;}
            pixels[i]=a==0?0:(pixels[i]&0xffffff)|(a<<24);
        }
        int min=Math.max(1,n/100);
        if(visible<min||clear<min||removed<Math.max(1,original/100))throw new IOException("no useful subject cutout");
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
    }
}
