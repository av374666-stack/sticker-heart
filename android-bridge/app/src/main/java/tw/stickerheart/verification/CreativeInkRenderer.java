package tw.stickerheart.verification;
import android.graphics.*;
/** Raster preview is disposable; saved original remains editable coordinates. */
final class CreativeInkRenderer {
    private CreativeInkRenderer(){}
    static void draw(Canvas canvas,float left,float top,float side,CreativeInkDocument doc,int[] active){
        drawInternal(canvas,left,top,side,doc,active,true);
    }
    private static void drawInternal(Canvas canvas,float left,float top,float side,CreativeInkDocument doc,int[] active,boolean background){
        if(side<=0)return;
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        if(background){p.setColor(Color.WHITE);canvas.drawRect(left,top,left+side,top+side,p);}
        canvas.save();canvas.clipRect(left,top,left+side,top+side);canvas.translate(left,top);
        canvas.scale(side/CreativeInkDocument.SCALE,side/CreativeInkDocument.SCALE);
        p.setColor(Color.BLACK);p.setStrokeWidth(90);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
        for(int[] stroke:doc.copyStrokes())drawStroke(canvas,p,stroke);
        if(active!=null&&active.length>=2)drawStroke(canvas,p,active);
        canvas.restore();
    }
    private static void drawStroke(Canvas c,Paint p,int[] xy){
        if(xy.length>2){
            Path path=new Path();path.moveTo(xy[0],xy[1]);
            for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);
            p.setStyle(Paint.Style.STROKE);c.drawPath(path,p);
        }
        p.setStyle(Paint.Style.FILL);c.drawCircle(xy[0],xy[1],45,p);
    }
    static Bitmap transparentBitmap(CreativeInkDocument doc){
        Bitmap image=Bitmap.createBitmap(1200,1200,Bitmap.Config.ARGB_8888);
        drawInternal(new Canvas(image),0,0,1200,doc,null,false);return image;
    }
    static Bitmap bitmap(CreativeInkDocument doc){
        Bitmap image=Bitmap.createBitmap(1200,1200,Bitmap.Config.ARGB_8888);
        draw(new Canvas(image),0,0,1200,doc,null);return image;
    }
}
