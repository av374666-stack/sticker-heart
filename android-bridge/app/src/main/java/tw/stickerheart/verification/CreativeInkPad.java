package tw.stickerheart.verification;
import android.content.Context;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.View;
import java.util.Arrays;

/** Single active touch, normalized square canvas; cancelled/overflow strokes never commit partially. */
final class CreativeInkPad extends View {
    interface Listener {void changed(boolean edited,String status);}
    private CreativeInkDocument doc=CreativeInkDocument.empty();
    private int[] active=new int[128];
    private int used,pointer=-1;
    private boolean rejected;
    private Listener listener;
    CreativeInkPad(Context context){super(context);setContentDescription("本機手寫筆跡畫布");setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);setFocusable(true);setBackgroundColor(0xff242129);}
    void setListener(Listener value){listener=value;}
    CreativeInkDocument snapshot(){return doc;}
    boolean drawing(){return pointer!=-1;}
    void load(CreativeInkDocument value){doc=value;resetTouch();invalidate();}
    void undo(){if(pointer==-1&&doc.strokeCount()>0){doc=doc.undo();invalidate();notifyChange(true,"已退回一筆");}}
    void clear(){if(pointer==-1&&doc.strokeCount()>0){doc=CreativeInkDocument.empty();invalidate();notifyChange(true,"已清空目前編輯副本");}}
    private void notifyChange(boolean edited,String message){if(listener!=null)listener.changed(edited,message);}
    private float side(){return Math.min(getWidth(),getHeight());}
    private float left(){return (getWidth()-side())/2f;}
    private float top(){return (getHeight()-side())/2f;}
    private boolean inside(float x,float y){return side()>0&&x>=left()&&y>=top()&&x<=left()+side()&&y<=top()+side();}
    private int coordinate(float v,float offset){return Math.round(Math.max(0f,Math.min(1f,(v-offset)/side()))*CreativeInkDocument.SCALE);}
    @Override protected void onDraw(Canvas c){super.onDraw(c);CreativeInkRenderer.draw(c,left(),top(),side(),doc,used==0?null:Arrays.copyOf(active,used));}
    private void resetTouch(){pointer=-1;used=0;rejected=false;if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);}
    private void reject(String message){used=0;rejected=true;notifyChange(false,message);invalidate();}
    private void sample(float x,float y){
        if(rejected)return;
        if(Float.isNaN(x)||Float.isInfinite(x)||Float.isNaN(y)||Float.isInfinite(y)||side()<=0){reject("無法取得筆跡座標，本筆未加入");return;}
        if(doc.pointCount()+used/2>=CreativeInkDocument.MAX_POINTS){reject("筆跡點數已滿，本筆未加入，既有筆跡保留");return;}
        if(used+2>active.length)active=Arrays.copyOf(active,Math.min(CreativeInkDocument.MAX_POINTS*2,active.length*2));
        active[used++]=coordinate(x,left());active[used++]=coordinate(y,top());
    }
    private void samples(MotionEvent event,int index){
        for(int h=0;h<event.getHistorySize()&&!rejected;h++)sample(event.getHistoricalX(index,h),event.getHistoricalY(index,h));
        sample(event.getX(index),event.getY(index));
    }
    private void finishStroke(){
        boolean edited=false;String message=rejected?"本筆未加入，既有筆跡保留":"本筆已完成";
        if(!rejected&&used>0){
            try{doc=doc.append(Arrays.copyOf(active,used));edited=true;message="筆跡已加入編輯副本";}
            catch(IllegalArgumentException full){message="容量已滿，本筆未加入";}
        }
        resetTouch();invalidate();notifyChange(edited,message);
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        if(!isEnabled())return false;
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            if(!inside(event.getX(),event.getY()))return false;
            resetTouch();pointer=event.getPointerId(0);
            if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
            if(doc.strokeCount()>=CreativeInkDocument.MAX_STROKES)reject("筆畫已達上限，請先復原一筆");
            else{sample(event.getX(),event.getY());notifyChange(false,"書寫中…");}
            invalidate();return true;
        }
        if(pointer<0)return true;
        if(action==MotionEvent.ACTION_CANCEL){resetTouch();invalidate();notifyChange(false,"本筆已取消，既有筆跡保留");return true;}
        int index=event.findPointerIndex(pointer);
        if(index<0){resetTouch();invalidate();notifyChange(false,"本筆已取消");return true;}
        if(action==MotionEvent.ACTION_MOVE){samples(event,index);invalidate();}
        if((action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP)&&event.getPointerId(event.getActionIndex())==pointer){
            samples(event,index);finishStroke();performClick();
        }
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
