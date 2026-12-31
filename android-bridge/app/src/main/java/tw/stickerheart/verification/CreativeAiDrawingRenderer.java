package tw.stickerheart.verification;
import android.graphics.*;
import java.io.*;
import java.util.List;
/** Rasterizes verified model-selected shapes into actual transparent PNG pixels. */
final class CreativeAiDrawingRenderer {
    static final int SIZE=512;
    private CreativeAiDrawingRenderer(){}
    static Bitmap render(List<CreativeAiDrawingPlan.Shape> shapes){
        if(shapes.size()<CreativeAiDrawingPlan.MIN_SHAPES||shapes.size()>CreativeAiDrawingPlan.MAX_SHAPES)throw new IllegalArgumentException("shape count");
        Bitmap bitmap=Bitmap.createBitmap(SIZE,SIZE,Bitmap.Config.ARGB_8888);
        try{
            Canvas canvas=new Canvas(bitmap);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);canvas.scale(SIZE/1000f,SIZE/1000f);
            for(CreativeAiDrawingPlan.Shape s:shapes){int[] p=s.points;paint.setColor(Color.parseColor(s.color));paint.setStyle(Paint.Style.FILL);
                switch(s.kind){
                case "E":canvas.drawOval(p[0],p[1],p[2],p[3],paint);break;
                case "R":canvas.drawRect(p[0],p[1],p[2],p[3],paint);break;
                case "Q":canvas.drawRoundRect(p[0],p[1],p[2],p[3],p[4],p[4],paint);break;
                case "P":Path polygon=new Path();polygon.moveTo(p[0],p[1]);for(int i=2;i<p.length;i+=2)polygon.lineTo(p[i],p[i+1]);polygon.close();canvas.drawPath(polygon,paint);break;
                case "C":Path curve=new Path();curve.moveTo(p[0],p[1]);curve.cubicTo(p[2],p[3],p[4],p[5],p[6],p[7]);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(p[8]);paint.setStrokeCap(Paint.Cap.ROUND);canvas.drawPath(curve,paint);break;
                case "T":Path path=new Path();path.moveTo(p[0],p[1]);path.lineTo(p[2],p[3]);path.lineTo(p[4],p[5]);path.close();canvas.drawPath(path,paint);break;
                case "L":paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(p[4]);paint.setStrokeCap(Paint.Cap.ROUND);canvas.drawLine(p[0],p[1],p[2],p[3],paint);break;
                default:throw new IllegalArgumentException("shape");
                }
            }
            int visible=0,transparent=0;for(int y=0;y<SIZE;y+=4)for(int x=0;x<SIZE;x+=4){int a=Color.alpha(bitmap.getPixel(x,y));if(a>128)visible++;if(a==0)transparent++;}
            int n=(SIZE/4)*(SIZE/4);if(visible<n/100||transparent<n/50)throw new IllegalArgumentException("usable transparent drawing required");
            return bitmap;
        }catch(RuntimeException e){bitmap.recycle();throw e;}
    }
    static byte[] png(Bitmap bitmap)throws IOException{ByteArrayOutputStream out=new ByteArrayOutputStream();if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out)||out.size()==0||out.size()>CreativeAssetStore.IMAGE_LIMIT)throw new IOException("PNG");return out.toByteArray();}
}
