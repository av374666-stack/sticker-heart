package tw.stickerheart.verification;

import android.accessibilityservice.AccessibilityService;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Optional user-enabled, fixed-purpose assist. No networking, credentials, or submission clicks. */
public final class LocalFormAssistService extends AccessibilityService {
    private static final long WINDOW=5*60*1000L;
    private static volatile int pending=-1;
    private static volatile long expires;
    private static volatile boolean upload;
    private static volatile int stage;
    private static volatile long pickerDeadline;
    private boolean busy;
    private boolean truncated;
    static synchronized void arm(int pack,boolean uploadMode) {
        if(!FormAssistPolicy.validPack(pack)) return;
        pending=pack;upload=uploadMode;stage=0;expires=SystemClock.elapsedRealtime()+WINDOW;
    }
    static synchronized void disarm(){pending=-1;expires=0;stage=0;pickerDeadline=0;}
    @Override public void onInterrupt(){disarm();}
    @Override public void onDestroy(){disarm();super.onDestroy();}
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        int pack=pending;
        if(busy||!FormAssistPolicy.validPack(pack))return;
        if(SystemClock.elapsedRealtime()>=expires){disarm();return;}
        CharSequence pkg=event.getPackageName();
        if(pkg==null)return;
        String name=pkg.toString();
        boolean chrome=FormAssistPolicy.CHROME.equals(name);
        boolean docs="com.google.android.documentsui".equals(name)||"com.android.documentsui".equals(name);
        if(!chrome&&!(docs&&upload&&stage==1))return;
        busy=true;
        AccessibilityNodeInfo root=null;
        ArrayList<AccessibilityNodeInfo> nodes=new ArrayList<>();
        try {
            root=getRootInActiveWindow();
            if(root==null||!name.contentEquals(root.getPackageName()))return;
            truncated=false;
            collect(root,nodes,0);
            if(truncated||nodes.size()>=700)return;
            if(docs){pick(nodes,pack);return;}
            if(stage==1)return;
            String address=uniqueIdText(nodes,"com.android.chrome:id/url_bar");
            boolean secure=false;
            for(AccessibilityNodeInfo n:nodes) {
                String id=n.getViewIdResourceName();
                if(("com.android.chrome:id/security_button".equals(id)||"com.android.chrome:id/location_bar_status_icon".equals(id))
                    &&(exact(n,"Connection is secure")||exact(n,"連線安全")||exact(n,"連線是安全的"))) secure=true;
            }
            if(!FormAssistPolicy.official(address,secure))return;
            if(upload) launchPicker(nodes,pack); else fill(nodes,pack);
        } catch(RuntimeException ignored) { disarm(); }
        finally {for(AccessibilityNodeInfo node:nodes)node.recycle();busy=false;}
    }
    private void collect(AccessibilityNodeInfo root,List<AccessibilityNodeInfo> out,int depth){
        if(root==null)return;
        if(depth>24||out.size()>=700){truncated=true;root.recycle();return;}
        out.add(root);
        for(int i=0;i<root.getChildCount()&&out.size()<700;i++)collect(root.getChild(i),out,depth+1);
    }
    private static String value(CharSequence v){return v==null?"":v.toString();}
    private static boolean visible(AccessibilityNodeInfo n){return n.isVisibleToUser()&&n.isEnabled()&&!n.isPassword();}
    private static String uniqueIdText(List<AccessibilityNodeInfo> nodes,String id){
        String result=null;
        for(AccessibilityNodeInfo n:nodes)if(visible(n)&&id.equals(n.getViewIdResourceName())){
            if(result!=null)return null;result=value(n.getText());
        }
        return result;
    }
    private static boolean exact(AccessibilityNodeInfo n,String s){
        return visible(n)&&(s.equals(value(n.getText()))||s.equals(value(n.getContentDescription())));
    }
    private static boolean has(List<AccessibilityNodeInfo> nodes,String s){
        for(AccessibilityNodeInfo n:nodes)if(exact(n,s))return true;return false;
    }
    private static AccessibilityNodeInfo field(List<AccessibilityNodeInfo> nodes,int type){
        AccessibilityNodeInfo result=null;
        for(AccessibilityNodeInfo n:nodes){
            if(!visible(n)||!n.isEditable()||(n.getActions()&AccessibilityNodeInfo.ACTION_SET_TEXT)==0)continue;
            String hint=Build.VERSION.SDK_INT>=26?value(n.getHintText()):"";
            if(!FormAssistPolicy.matchField(hint,type)&&!FormAssistPolicy.matchField(value(n.getContentDescription()),type))continue;
            if(result!=null)return null;result=n;
        }
        return result;
    }
    private static String current(AccessibilityNodeInfo n){
        if(Build.VERSION.SDK_INT>=26 && n.isShowingHintText())return "";
        return value(n.getText());
    }
    private void fill(List<AccessibilityNodeInfo> nodes,int pack){
        if(!(has(nodes,"貼圖詳細內容")||has(nodes,"Sticker Details")))return;
        String[] values={FormAssistPolicy.TITLES[pack],FormAssistPolicy.DESCRIPTIONS[pack],FormAssistPolicy.COPYRIGHT};
        AccessibilityNodeInfo[] fields=new AccessibilityNodeInfo[3];
        for(int i=0;i<3;i++){
            fields[i]=field(nodes,i);
            if(fields[i]==null||!FormAssistPolicy.mayFill(current(fields[i]),values[i]))return;
            for(int j=0;j<i;j++)if(fields[i].equals(fields[j]))return;
        }
        // All fields must be unambiguous before the first write. Never click Save or terms.
        disarm();
        int done=0;
        for(int i=0;i<3;i++){
            if(values[i].equals(current(fields[i]))){done++;continue;}
            Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,values[i]);
            if(!fields[i].performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b))break;
            done++;
        }
        Toast.makeText(this,done==3?"已請求填入三欄；請核對，尚未儲存或送審":"部分欄位未填入；已停止，尚未送審",Toast.LENGTH_LONG).show();
    }
    private static AccessibilityNodeInfo uniqueClick(List<AccessibilityNodeInfo> nodes,String a,String b){
        AccessibilityNodeInfo result=null;
        for(AccessibilityNodeInfo n:nodes)if(n.isClickable()&&(exact(n,a)||exact(n,b))){
            if(result!=null)return null;result=n;
        }
        return result;
    }
    static boolean approved(android.content.Context ctx,int pack){
        if(!FormAssistPolicy.validPack(pack))return false;
        File[] files=ApprovedZipProvider.directory(ctx).listFiles();
        if(files==null)return false;
        int count=0;
        for(File f:files)if(ApprovedZipProvider.active(f,System.currentTimeMillis())
            &&f.getName().substring(33).equals(FormAssistPolicy.FILES[pack]))count++;
        return count==1;
    }
    private void launchPicker(List<AccessibilityNodeInfo> nodes,int pack){
        String title=FormAssistPolicy.TITLES[pack], count=Integer.toString(FormAssistPolicy.COUNTS[pack]);
        String status=has(nodes,"編輯中")?"編輯中":has(nodes,"Editing")?"Editing":"";
        if(!(has(nodes,"編輯貼圖")||has(nodes,"Edit Stickers"))||!has(nodes,title)||!has(nodes,count+"張")||!FormAssistPolicy.uploadAllowed(pack,title,status,count+"張")||!approved(this,pack))return;
        AccessibilityNodeInfo button=uniqueClick(nodes,"上傳壓縮檔","Upload ZIP File");
        if(button==null)return;
        stage=1;pickerDeadline=SystemClock.elapsedRealtime()+45000;
        if(!button.performAction(AccessibilityNodeInfo.ACTION_CLICK))disarm();
    }
    private void pick(List<AccessibilityNodeInfo> nodes,int pack){
        if(SystemClock.elapsedRealtime()>=pickerDeadline||!approved(this,pack)){disarm();return;}
        // A matching file name alone is insufficient: require the provider as the system toolbar title.
        boolean rootVerified=false;
        for(AccessibilityNodeInfo n:nodes)if(exact(n,FormAssistPolicy.ROOT)){
            AccessibilityNodeInfo parent=n.getParent();
            try{
                if(parent!=null){
                    String id=parent.getViewIdResourceName();
                    if("com.android.documentsui:id/toolbar".equals(id)||"com.google.android.documentsui:id/toolbar".equals(id))rootVerified=true;
                }
            }finally{if(parent!=null)parent.recycle();}
        }
        if(!rootVerified)return;
        String file=FormAssistPolicy.FILES[pack];
        if(!FormAssistPolicy.pickerAllowed(pack,FormAssistPolicy.ROOT,file))return;
        AccessibilityNodeInfo button=uniqueClick(nodes,file,file);
        if(button==null)return;
        disarm();
        if(button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            Toast.makeText(this,"已請求選取指定 ZIP；尚未核驗官方上傳或送審",Toast.LENGTH_LONG).show();
    }
}
