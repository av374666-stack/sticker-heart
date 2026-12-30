package tw.stickerheart.verification;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.os.Build;
import java.io.*;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

/** Own-image text recognition with bundled Chinese/Latin model; no network, file writes or logs. */
final class LocalCreativeOcr {
    static final int MAX_BYTES=16*1024*1024,MAX_SIDE=2400;
    private LocalCreativeOcr(){}
    static Bitmap decode(InputStream in) throws IOException {
        if(in==null)throw new IOException("no image");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] chunk=new byte[32768];int n;
        while((n=in.read(chunk))!=-1){
            if(out.size()+n>MAX_BYTES)throw new IOException("image limit");
            out.write(chunk,0,n);
        }
        byte[] data=out.toByteArray();
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(data,0,data.length,bounds);
        if(bounds.outWidth<=0||bounds.outHeight<=0||(long)bounds.outWidth*bounds.outHeight>100_000_000L)
            throw new IOException("invalid image dimensions");
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inPreferredConfig=Bitmap.Config.ARGB_8888;
        opts.inSampleSize=1;
        while((long)Math.max(bounds.outWidth,bounds.outHeight)>MAX_SIDE*(long)opts.inSampleSize)opts.inSampleSize*=2;
        Bitmap original=BitmapFactory.decodeByteArray(data,0,data.length,opts);
        if(original==null)throw new IOException("invalid image");
        if(original.getWidth()>MAX_SIDE||original.getHeight()>MAX_SIDE){original.recycle();throw new IOException("decoded image limit");}
        if(Build.VERSION.SDK_INT<24)return original;
        try {
            int orientation=new ExifInterface(new ByteArrayInputStream(data)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL);
            Matrix matrix=new Matrix();
            switch(orientation){
                case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:matrix.setScale(-1,1);break;
                case ExifInterface.ORIENTATION_ROTATE_180:matrix.setRotate(180);break;
                case ExifInterface.ORIENTATION_FLIP_VERTICAL:matrix.setScale(1,-1);break;
                case ExifInterface.ORIENTATION_TRANSPOSE:matrix.setRotate(90);matrix.postScale(-1,1);break;
                case ExifInterface.ORIENTATION_ROTATE_90:matrix.setRotate(90);break;
                case ExifInterface.ORIENTATION_TRANSVERSE:matrix.setRotate(-90);matrix.postScale(-1,1);break;
                case ExifInterface.ORIENTATION_ROTATE_270:matrix.setRotate(-90);break;
                default:return original;
            }
            Bitmap rotated=Bitmap.createBitmap(original,0,0,original.getWidth(),original.getHeight(),matrix,true);
            if(rotated!=original)original.recycle();
            return rotated;
        }catch(IOException ignored){return original;}
        catch(RuntimeException failure){original.recycle();throw failure;}
    }
    /** Takes ownership of bitmap; releases both model and bitmap exactly once. */
    static Task<String> recognize(Bitmap bitmap) {
        TextRecognizer client=null;
        try{
            client=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
            final TextRecognizer model=client;
            return model.process(InputImage.fromBitmap(bitmap,0)).continueWith(task->{
                try{
                    if(!task.isSuccessful())throw new IOException("recognition failed",task.getException());
                    return task.getResult().getText();
                }finally{model.close();bitmap.recycle();}
            });
        }catch(RuntimeException failure){
            if(client!=null)client.close();
            bitmap.recycle();
            return Tasks.forException(failure);
        }
    }
}
