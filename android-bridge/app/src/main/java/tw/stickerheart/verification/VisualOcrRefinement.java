package tw.stickerheart.verification;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

/** Bounded second OCR on the complete ambiguous label, NOT a guess that a
 * duplicated glyph is safe. Caller supplies only an already approved local
 * document bitmap. No I/O, network permission, logging, or retained image. */
final class VisualOcrRefinement {
    private VisualOcrRefinement(){}
    static Task<Boolean> confirmNew(Bitmap source,Rect original){
        if(source==null||original==null||!VisualManagerProof.refinementGeometry(original.width(),original.height())
            ||original.left<0||original.top<0||original.right>source.getWidth()||original.bottom>source.getHeight())
            return Tasks.forResult(false);
        Bitmap candidate=null; TextRecognizer recognizer=null;
        try{
            // Include the ENTIRE original line (never trim a third glyph).
            // Use different scale and a neutral padded field to let the
            // model independently segment the two-character button label.
            final int h=42,w=Math.max(1,Math.round(original.width()*h/(float)original.height()));
            candidate=Bitmap.createBitmap(w+48,h+48,Bitmap.Config.ARGB_8888);
            int bg=source.getPixel(original.left,original.top);
            Canvas canvas=new Canvas(candidate);canvas.drawColor(bg);
            canvas.drawBitmap(source,original,new Rect(24,24,24+w,24+h),new Paint(Paint.FILTER_BITMAP_FLAG));
            recognizer=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
            final Bitmap image=candidate;final TextRecognizer client=recognizer;
            return client.process(InputImage.fromBitmap(image,0)).continueWith(task->{
                try{
                    if(!task.isSuccessful())return false;
                    int lines=0;boolean exact=false;
                    for(Text.TextBlock block:task.getResult().getTextBlocks())for(Text.Line line:block.getLines()){
                        if(!line.getText().trim().isEmpty()){
                            lines++;exact|=VisualManagerProof.newLabel(line.getText());
                        }
                    }
                    return lines==1&&exact;
                }finally{image.recycle();client.close();}
            });
        }catch(RuntimeException ignored){
            if(candidate!=null)candidate.recycle();if(recognizer!=null)recognizer.close();
            return Tasks.forResult(false);
        }
    }
}