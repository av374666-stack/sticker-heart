package tw.stickerheart.verification;

import android.app.Activity;
import android.app.Dialog;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Synthetic Android-native fixture; no LINE, credentials, network or actual ZIP. */
@RunWith(AndroidJUnit4.class)
public final class FormContinuationDeviceTest {
    private static final String[] LABELS={"ci-fixture-title","ci-fixture-description","ci-fixture-copyright"};
    private static final String[] VALUES={"CI Title","CI Description","CI Copyright"};
    private static AccessibilityNodeInfo find(AccessibilityNodeInfo n,String label,int depth){
        if(n==null)return null;
        if(depth<=32&&label.contentEquals(n.getContentDescription()==null?"":n.getContentDescription()))return n;
        if(depth<32)for(int i=0;i<n.getChildCount();i++){
            AccessibilityNodeInfo found=find(n.getChild(i),label,depth+1);
            if(found!=null){n.recycle();return found;}
        }
        n.recycle();return null;
    }
    private static AccessibilityNodeInfo await(UiAutomation a,String label,String expected){
        long end=SystemClock.elapsedRealtime()+15000;
        while(SystemClock.elapsedRealtime()<end){
            AccessibilityNodeInfo n=find(a.getRootInActiveWindow(),label,0);
            if(n!=null){
                if(expected==null||expected.contentEquals(n.getText()==null?"":n.getText()))return n;
                n.recycle();
            }
            SystemClock.sleep(150);
        }
        throw new AssertionError("Synthetic accessibility node not observed: "+label);
    }
    private static void write(UiAutomation a,int field){
        AccessibilityNodeInfo n=await(a,LABELS[field],"");
        try{
            assertTrue(n.isEditable());assertTrue((n.getActions()&AccessibilityNodeInfo.ACTION_SET_TEXT)!=0);
            Bundle args=new Bundle();args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,VALUES[field]);
            assertTrue(n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args));
        }finally{n.recycle();}
    }
    private static void read(UiAutomation a,int field){AccessibilityNodeInfo n=await(a,LABELS[field],VALUES[field]);n.recycle();}
    @Test public void acceptedWriteSurvivesForegroundInterruptionAndIndependentReadback(){
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();UiAutomation a=inst.getUiAutomation();
        Intent start=new Intent(inst.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
        Activity activity=inst.startActivitySync(start);Dialog[] dialog=new Dialog[1];EditText[] fields=new EditText[3];
        try{
            inst.runOnMainSync(()->{
                LinearLayout layout=new LinearLayout(activity);layout.setOrientation(LinearLayout.VERTICAL);layout.setFocusableInTouchMode(true);
                for(int i=0;i<3;i++){
                    EditText field=new EditText(activity);field.setSingleLine(true);field.setContentDescription(LABELS[i]);field.setShowSoftInputOnFocus(false);
                    layout.addView(field,new LinearLayout.LayoutParams(-1,-2));fields[i]=field;
                }
                activity.setContentView(layout);layout.requestFocus();
            });
            inst.waitForIdleSync();
            assertEquals(FormAssistPolicy.FillAction.WRITE_TITLE,FormAssistPolicy.fillPlan(7,0,0,0,0));
            write(a,0);
            assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,0,0,0,1));
            inst.runOnMainSync(()->{
                Dialog d=new Dialog(activity);TextView marker=new TextView(activity);marker.setText("CI temporary window");
                marker.setContentDescription("ci-fixture-interruption");d.setContentView(marker);d.show();dialog[0]=d;
            });
            AccessibilityNodeInfo marker=await(a,"ci-fixture-interruption",null);marker.recycle();
            assertTrue(FormAssistPolicy.postWriteRootRecoveryAllowed(true,false,true,true,false,true,false,1,100,3000));
            assertFalse(FormAssistPolicy.nativeRowAdvanceAllowed(true,false));
            inst.runOnMainSync(()->{dialog[0].dismiss();dialog[0]=null;});
            read(a,0);SystemClock.sleep(1500);read(a,0);
            assertEquals(FormAssistPolicy.FillAction.WRITE_DESCRIPTION,FormAssistPolicy.fillPlan(7,1,0,0,1));
            write(a,1);read(a,1);SystemClock.sleep(1500);read(a,1);
            assertEquals(FormAssistPolicy.FillAction.WRITE_COPYRIGHT,FormAssistPolicy.fillPlan(7,3,0,0,3));
            write(a,2);read(a,2);SystemClock.sleep(1500);read(a,2);
            assertEquals(FormAssistPolicy.FillAction.VERIFIED,FormAssistPolicy.fillPlan(7,7,0,0,7));
            inst.runOnMainSync(()->{for(int i=0;i<3;i++)assertEquals(VALUES[i],fields[i].getText().toString());});
        }finally{inst.runOnMainSync(()->{if(dialog[0]!=null)dialog[0].dismiss();activity.finish();});}
    }
}
