package tw.stickerheart.verification;

import android.view.accessibility.AccessibilityNodeInfo;
import java.util.IdentityHashMap;
import java.util.List;

/** Read-only native DocumentsUI proof shared by the service and device integration.
 * The caller owns all nodes and must obtain a fresh snapshot before any file action. */
final class NativePickerProof {
    private final List<AccessibilityNodeInfo> nodes;
    private final IdentityHashMap<AccessibilityNodeInfo,AccessibilityNodeInfo> scanParents;
    NativePickerProof(List<AccessibilityNodeInfo> nodes,IdentityHashMap<AccessibilityNodeInfo,AccessibilityNodeInfo> scanParents){
        this.nodes=nodes;this.scanParents=scanParents;
    }
    private static String value(CharSequence v){return v==null?"":v.toString();}
    private static boolean visible(AccessibilityNodeInfo n){return n.isVisibleToUser()&&n.isEnabled()&&!n.isPassword();}
    private static boolean exact(AccessibilityNodeInfo n,String s){
        return visible(n)&&(s.equals(value(n.getText()))||s.equals(value(n.getContentDescription())));
    }
    /** Identity only, never an action permit. A second independently acquired
     * native snapshot must observe the same control after the UI transition. */
    static final class StableNavigation {
        private AccessibilityNodeInfo identity;
        private int step,pack;
        private long since;
        void clear(){
            if(identity!=null)identity.recycle();
            identity=null;step=0;pack=-1;since=0;
        }
        boolean ready(AccessibilityNodeInfo target,int nextStep,int nextPack,long now,long deadline,long expires){
            if(target==null||nextStep<1||nextStep>2||!FormAssistPolicy.validPack(nextPack)
                    ||now>=deadline||now>=expires){clear();return false;}
            boolean same=identity!=null&&step==nextStep&&pack==nextPack
                &&identity.getWindowId()==target.getWindowId()&&identity.equals(target);
            if(!same){
                clear();identity=AccessibilityNodeInfo.obtain(target);
                step=nextStep;pack=nextPack;since=now;return false;
            }
            return FormAssistPolicy.pickerFileStable(true,since,now,deadline,expires);
        }
    }
    AccessibilityNodeInfo navigationTarget(String root,int step){
        if(rootVerified(root))return null;
        int drawers=drawerCount();
        if(step==1&&drawers==0)return uniqueDrawer();
        if(step==2&&drawers==1)return uniqueNativeRoot(root);
        return null;
    }
    /** Match a freshly collected native target to the prior identity, then
     * refresh that exact control (not an old node or coordinate guess). */
    AccessibilityNodeInfo refreshedNavigationTarget(String root,int step,AccessibilityNodeInfo prior){
        AccessibilityNodeInfo actual=navigationTarget(root,step);
        if(prior==null||actual==null||!actual.equals(prior)||actual.getWindowId()!=prior.getWindowId())return null;
        try{
            if(!actual.refresh()||!nativePicker(actual)||!visible(actual)||actual.isEditable()
                    ||!actual.isClickable()||(actual.getActions()&AccessibilityNodeInfo.ACTION_CLICK)==0
                    ||!actual.equals(prior)||actual.getWindowId()!=prior.getWindowId())return null;
            AccessibilityNodeInfo still=navigationTarget(root,step);
            return still!=null&&still.equals(actual)?actual:null;
        }catch(RuntimeException ignored){return null;}
    }
    int drawerCount(){
        int drawers=0;
        for(AccessibilityNodeInfo n:nodes)if(visible(n)&&nativePicker(n)
                &&(value(n.getPackageName())+":id/roots_list").equals(n.getViewIdResourceName()))drawers++;
        return drawers;
    }
    boolean rootVerified(String root){
        int titles=0;
        for(AccessibilityNodeInfo n:nodes)if(visible(n)&&nativePicker(n)
                &&exact(n,root)&&nativeAncestor(n,value(n.getPackageName())+":id/toolbar")!=null)titles++;
        return titles==1&&drawerCount()==0;
    }
    AccessibilityNodeInfo uniqueDrawer(){
        AccessibilityNodeInfo target=null;
        for(AccessibilityNodeInfo n:nodes)if(visible(n)&&nativePicker(n)&&n.isClickable()
                &&!n.isEditable()&&(n.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0
                &&nativeAncestor(n,value(n.getPackageName())+":id/toolbar")!=null
                &&FormAssistPolicy.pickerDrawerLabel(value(n.getContentDescription()))){
            if(target!=null&&!target.equals(n))return null;
            target=n;
        }
        return target;
    }
    static boolean nativePicker(AccessibilityNodeInfo n){
        String pkg=value(n.getPackageName());
        return "com.android.documentsui".equals(pkg)||"com.google.android.documentsui".equals(pkg);
    }
    // DocumentsUI's native directory/file row IDs are independent of labels.
    // Use original snapshot ancestry rather than live parent queries.
    private AccessibilityNodeInfo nativeAncestor(AccessibilityNodeInfo node,String id){
        String pkg=value(node.getPackageName());int window=node.getWindowId();
        for(int depth=0;node!=null&&depth<10;depth++,node=scanParents.get(node)){
            if(!nativePicker(node)||!pkg.equals(value(node.getPackageName()))||node.getWindowId()!=window)return null;
            if(id.equals(node.getViewIdResourceName()))return node;
        }
        return null;
    }
    AccessibilityNodeInfo uniqueNativeRoot(String root){
        AccessibilityNodeInfo result=null;
        int labels=0;
        for(AccessibilityNodeInfo n:nodes)if(visible(n)&&nativePicker(n)&&exact(n,root)){
            String id=value(n.getPackageName())+":id/roots_list";
            AccessibilityNodeInfo list=nativeAncestor(n,id);
            if(list==null)continue;
            labels++;
            for(AccessibilityNodeInfo cur=n;cur!=null&&cur!=list;cur=scanParents.get(cur)){
                if(!nativePicker(cur)||cur.isEditable()||cur.isPassword()||cur.getWindowId()!=n.getWindowId())break;
                if(visible(cur)&&cur.isClickable()&&(cur.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0){
                    if(result!=null&&!result.equals(cur))return null;
                    result=cur;break;
                }
            }
        }
        return labels==1?result:null;
    }
    static final class NativeFile {
        final AccessibilityNodeInfo row,label;
        NativeFile(AccessibilityNodeInfo row,AccessibilityNodeInfo label){this.row=row;this.label=label;}
    }
    /** A third independent picker snapshot must still contain the same
     * exact provider, row and label, and both actual handles must refresh.
     * Never click a retained node or accept a changed file or source. */
    NativeFile refreshedNativeFile(String root,String file,NativeFile prior){
        if(prior==null)return null;
        NativeFile actual=uniqueNativeFile(file,rootVerified(root));
        if(actual==null||!actual.row.equals(prior.row)||!actual.label.equals(prior.label)
                ||actual.row.getWindowId()!=prior.row.getWindowId())return null;
        try{
            if(!actual.row.refresh()||!actual.label.refresh())return null;
            NativeFile still=uniqueNativeFile(file,rootVerified(root));
            return still!=null&&still.row.equals(actual.row)&&still.label.equals(actual.label)?actual:null;
        }catch(RuntimeException ignored){return null;}
    }
    /** Only one exact approved filename within the native dir_list/item_root.
     * A TextView label need not itself be clickable. No search results, other
     * roots, arbitrary filenames, coordinates or guessed ancestor allowed. */
    NativeFile uniqueNativeFile(String file,boolean rootVerified){
        AccessibilityNodeInfo row=null,label=null;
        int lists=0,rows=0,conflicts=0;
        for(AccessibilityNodeInfo n:nodes)if(visible(n)&&nativePicker(n)){
            String pkg=value(n.getPackageName());
            if((pkg+":id/dir_list").equals(n.getViewIdResourceName()))lists++;
            if(!exact(n,file))continue;
            AccessibilityNodeInfo item=nativeAncestor(n,pkg+":id/item_root");
            AccessibilityNodeInfo list=item==null?null:nativeAncestor(item,pkg+":id/dir_list");
            if(list==null)continue;
            if(row!=null&&!row.equals(item))return null;
            if(row==null){row=item;label=n;rows++;}
        }
        if(row==null||label==null)return null;
        String pkg=value(row.getPackageName());
        AccessibilityNodeInfo list=nativeAncestor(row,pkg+":id/dir_list");
        List<AccessibilityNodeInfo> local=VerifiedCardScope.selectBounded(scanParents,list,row,label,8,64,true);
        if(local==null)return null;
        for(AccessibilityNodeInfo n:local){
            if(!nativePicker(n)||!pkg.equals(value(n.getPackageName()))||n.getWindowId()!=row.getWindowId()||n.isEditable()||n.isPassword())return null;
            for(String other:FormAssistPolicy.FILES)if(!other.equals(file)&&exact(n,other))conflicts++;
        }
        boolean clickable=visible(row)&&row.isClickable()&&(row.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0;
        return FormAssistPolicy.pickerFileRowAllowed(rootVerified,lists,rows,conflicts,true,clickable,true,true)?new NativeFile(row,label):null;
    }
}
