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
    private static volatile boolean smart;
    private static volatile int stage;
    private static volatile long pickerDeadline;
    private static final AssistFeedback feedback=new AssistFeedback();
    static synchronized AssistFeedback.Step result(){
        long now=SystemClock.elapsedRealtime();
        if(FormAssistPolicy.validPack(pending) && (now>=expires || (stage==1 && now>=pickerDeadline)))
            finish(AssistFeedback.Step.EXPIRED);
        return feedback.snapshot(now);
    }
    private static void note(AssistFeedback.Step step){feedback.note(step,SystemClock.elapsedRealtime());}
    private static synchronized void finish(AssistFeedback.Step step){
        feedback.finish(step,SystemClock.elapsedRealtime());
        pending=-1;expires=0;stage=0;pickerDeadline=0;
    }
    private static volatile boolean connected;
    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        connected=true;
    }
    @Override public boolean onUnbind(android.content.Intent intent){
        connected=false;
        disarm();
        return super.onUnbind(intent);
    }
    static AssistConnectionState connectionState(android.content.Context context){
        String pkg=context.getPackageName(), cls=LocalFormAssistService.class.getName();
        boolean managerMatch=false;
        try{
            android.view.accessibility.AccessibilityManager manager=(android.view.accessibility.AccessibilityManager)
                context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE);
            if(manager!=null){
                for(android.accessibilityservice.AccessibilityServiceInfo info:
                    manager.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)){
                    android.content.pm.ResolveInfo resolved=info.getResolveInfo();
                    if(resolved!=null && resolved.serviceInfo!=null &&
                        pkg.equals(resolved.serviceInfo.packageName) && cls.equals(resolved.serviceInfo.name))managerMatch=true;
                }
            }
        }catch(RuntimeException ignored){}
        String listed=null;
        try{
            listed=android.provider.Settings.Secure.getString(context.getContentResolver(),
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        }catch(RuntimeException ignored){}
        return AssistConnectionState.resolve(pkg,cls,listed,managerMatch,connected);
    }
    private boolean busy;
    private boolean truncated;
    static synchronized void arm(int pack,boolean uploadMode) {
        if(!FormAssistPolicy.validPack(pack)) return;
        long now=SystemClock.elapsedRealtime();
        pending=pack;upload=uploadMode;smart=false;stage=0;pickerDeadline=0;expires=now+WINDOW;
        feedback.start(now,WINDOW);
    }
    static synchronized void armSmart(int pack){
        if(!FormAssistPolicy.validPack(pack))return;
        arm(pack,true);
        smart=true;
    }
    static synchronized void disarm(){finish(AssistFeedback.Step.CANCELLED);}
    @Override public void onInterrupt(){disarm();}
    @Override public void onDestroy(){connected=false;disarm();super.onDestroy();}
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        int pack=pending;
        if(busy||!FormAssistPolicy.validPack(pack))return;
        if(connectionState(this)!=AssistConnectionState.READY){finish(AssistFeedback.Step.CANCELLED);return;}
        if(SystemClock.elapsedRealtime()>=expires){finish(AssistFeedback.Step.EXPIRED);return;}
        if(!approved(this,pack)){finish(AssistFeedback.Step.ZIP_EXPIRED);return;}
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
            if(root==null){note(AssistFeedback.Step.WINDOW_TRANSITION);return;}
            // Chrome can emit an event before the active window has switched. A mismatched
            // or missing root is never traversed; wait for the next event in the same consent window.
            if(!FormAssistPolicy.matchingWindow(name,value(root.getPackageName()),upload&&stage==1)){
                root.recycle();note(AssistFeedback.Step.WINDOW_TRANSITION);return;
            }
            truncated=false;
            collect(root,nodes,0);
            if(truncated||nodes.size()>=FormAssistPolicy.MAX_NODES){note(AssistFeedback.Step.TREE_LIMIT);return;}
            if(docs){pick(nodes,pack);return;}
            if(stage==1){
                if(SystemClock.elapsedRealtime()>=pickerDeadline)finish(AssistFeedback.Step.EXPIRED);
                else note(AssistFeedback.Step.PICKER);
                return;
            }
            String address=uniqueIdText(nodes,"com.android.chrome:id/url_bar");
            boolean secure=false;
            for(AccessibilityNodeInfo n:nodes) {
                String id=n.getViewIdResourceName();
                if(("com.android.chrome:id/security_button".equals(id)||"com.android.chrome:id/location_bar_status_icon".equals(id))
                    &&(exact(n,"Connection is secure")||exact(n,"連線安全")||exact(n,"連線是安全的"))) secure=true;
            }
            if(!FormAssistPolicy.official(address,secure)){note(AssistFeedback.Step.ORIGIN);return;}
            if(smart){
                FormAssistPolicy.SmartAction next=FormAssistPolicy.smartAction(
                    has(nodes,"貼圖詳細內容")||has(nodes,"Sticker Details"),
                    has(nodes,"編輯貼圖")||has(nodes,"Edit Stickers"),stage==2);
                if(next==FormAssistPolicy.SmartAction.FILL)fill(nodes,pack);
                else if(next==FormAssistPolicy.SmartAction.UPLOAD)launchPicker(nodes,pack);
                else if(stage!=2)note(AssistFeedback.Step.PAGE);
            }else if(upload) launchPicker(nodes,pack); else fill(nodes,pack);
        } catch(RuntimeException ignored) { finish(AssistFeedback.Step.WINDOW_ERROR); }
        finally {for(AccessibilityNodeInfo node:nodes)node.recycle();busy=false;}
    }
    private void collect(AccessibilityNodeInfo root,List<AccessibilityNodeInfo> out,int depth){
        if(root==null)return;
        if(depth>FormAssistPolicy.MAX_DEPTH||out.size()>=FormAssistPolicy.MAX_NODES){truncated=true;root.recycle();return;}
        out.add(root);
        for(int i=0;i<root.getChildCount();i++){
            if(out.size()>=FormAssistPolicy.MAX_NODES){truncated=true;break;}
            collect(root.getChild(i),out,depth+1);
        }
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
        if(!(has(nodes,"貼圖詳細內容")||has(nodes,"Sticker Details"))){note(AssistFeedback.Step.PAGE);return;}
        String[] values={FormAssistPolicy.TITLES[pack],FormAssistPolicy.DESCRIPTIONS[pack],FormAssistPolicy.COPYRIGHT};
        AccessibilityNodeInfo[] fields=new AccessibilityNodeInfo[3];
        for(int i=0;i<3;i++){
            fields[i]=field(nodes,i);
            if(fields[i]==null){note(AssistFeedback.Step.FIELDS);return;}
            if(!FormAssistPolicy.mayFill(current(fields[i]),values[i])){finish(AssistFeedback.Step.OCCUPIED);return;}
            for(int j=0;j<i;j++)if(fields[i].equals(fields[j])){note(AssistFeedback.Step.FIELDS);return;}
        }
        // All fields must be unambiguous before the first write. Never click Save or terms.
        if(!approved(this,pack)){finish(AssistFeedback.Step.ZIP_EXPIRED);return;}
        // Revoke the armed action before any write; queued events must not repeat it.
        if(smart)stage=2;else pending=-1;
        int done=0;
        for(int i=0;i<3;i++){
            if(SystemClock.elapsedRealtime()>=expires)break;
            if(values[i].equals(current(fields[i]))){done++;continue;}
            Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,values[i]);
            if(!fields[i].performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b))break;
            done++;
        }
        AssistFeedback.Step outcome=done==3?AssistFeedback.Step.FILL_REQUESTED:AssistFeedback.Step.PARTIAL;
        if(smart && done==3){
            // Wait for the owner to review/save and navigate to the matching draft.
            // No further fill is possible in this session; never click Save or submit.
            note(outcome);
        }else finish(outcome);
        Toast.makeText(this,outcome.message,Toast.LENGTH_LONG).show();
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
        if(!(has(nodes,"編輯貼圖")||has(nodes,"Edit Stickers"))){note(AssistFeedback.Step.PAGE);return;}
        if(!has(nodes,title)||!has(nodes,count+"張")||!FormAssistPolicy.uploadAllowed(pack,title,status,count+"張")){note(AssistFeedback.Step.DRAFT);return;}
        if(!approved(this,pack)){finish(AssistFeedback.Step.ZIP_EXPIRED);return;}
        AccessibilityNodeInfo button=uniqueClick(nodes,"上傳壓縮檔","Upload ZIP File");
        if(button==null){note(AssistFeedback.Step.UPLOAD_BUTTON);return;}
        stage=1;pickerDeadline=SystemClock.elapsedRealtime()+45000;
        note(AssistFeedback.Step.PICKER);
        if(!button.performAction(AccessibilityNodeInfo.ACTION_CLICK))finish(AssistFeedback.Step.ACTION_FAILED);
    }
    private void pick(List<AccessibilityNodeInfo> nodes,int pack){
        if(SystemClock.elapsedRealtime()>=pickerDeadline){finish(AssistFeedback.Step.EXPIRED);return;}
        if(!approved(this,pack)){finish(AssistFeedback.Step.ZIP_EXPIRED);return;}
        // A matching file name alone is insufficient: require the provider as the system toolbar title.
        boolean rootVerified=false;
        for(AccessibilityNodeInfo n:nodes)if(exact(n,FormAssistPolicy.root(getPackageName()))){
            AccessibilityNodeInfo parent=n.getParent();
            try{
                if(parent!=null){
                    String id=parent.getViewIdResourceName();
                    if("com.android.documentsui:id/toolbar".equals(id)||"com.google.android.documentsui:id/toolbar".equals(id))rootVerified=true;
                }
            }finally{if(parent!=null)parent.recycle();}
        }
        if(!rootVerified){note(AssistFeedback.Step.PICKER_ROOT);return;}
        String file=FormAssistPolicy.FILES[pack];
        if(!FormAssistPolicy.pickerAllowed(pack,getPackageName(),FormAssistPolicy.root(getPackageName()),file))return;
        AccessibilityNodeInfo button=uniqueClick(nodes,file,file);
        if(button==null){note(AssistFeedback.Step.PICKER_FILE);return;}
        // The selector is a request to Android, never proof of an upload or submission.
        pending=-1;
        boolean clicked=button.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        AssistFeedback.Step outcome=clicked?AssistFeedback.Step.FILE_REQUESTED:AssistFeedback.Step.ACTION_FAILED;
        finish(outcome);
        Toast.makeText(this,outcome.message,Toast.LENGTH_LONG).show();
    }
}
