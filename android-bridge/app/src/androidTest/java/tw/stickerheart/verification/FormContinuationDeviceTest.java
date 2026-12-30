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
    /** Fixture-only focus request: do not modify text and confirm the exact
     * input is still empty on a fresh native observation before the write. */
    private static void focusNextFixture(UiAutomation a,int field){
        AccessibilityNodeInfo n=await(a,LABELS[field],"");
        try{
            assertTrue(n.isEditable());
            if(!n.isFocused()){
                assertTrue((n.getActions()&AccessibilityNodeInfo.ACTION_FOCUS)!=0);
                assertTrue(n.performAction(AccessibilityNodeInfo.ACTION_FOCUS));
            }
        }finally{n.recycle();}
        AccessibilityNodeInfo fresh=await(a,LABELS[field],"");
        try{assertTrue(fresh.isEditable());}finally{fresh.recycle();}
    }
    private static boolean singleFixtureDisplay(Instrumentation inst){
        android.hardware.display.DisplayManager manager=(android.hardware.display.DisplayManager)inst.getTargetContext()
                .getSystemService(android.content.Context.DISPLAY_SERVICE);
        android.view.Display[] displays=manager==null?null:manager.getDisplays();
        return displays!=null&&displays.length==1&&displays[0]!=null&&displays[0].isValid()
                &&displays[0].getDisplayId()==android.view.Display.DEFAULT_DISPLAY;
    }
    /** Real default-window metadata in the disposable Android fixture, not a
     * simulated LINE origin. Use exact window id, center, focus and overlays;
     * the same production policy must prove it before any root route. */
    private static boolean proveFixtureWindow(Instrumentation inst,UiAutomation a,int window,int x,int y,boolean allDisplays){
        android.accessibilityservice.AccessibilityServiceInfo info=a.getServiceInfo();
        assertNotNull(info);
        int oldFlags=info.flags;
        info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        a.setServiceInfo(info);
        try{
            long deadline=SystemClock.elapsedRealtime()+12000;
            boolean proven=false;String diagnostic="no window proof";
            while(!proven&&SystemClock.elapsedRealtime()<deadline){
                boolean before=singleFixtureDisplay(inst);
                if(!FormAssistPolicy.nativeDefaultWindowPrimaryAllowed(true,before,SystemClock.elapsedRealtime(),deadline)){
                    diagnostic="single default before="+before;break;
                }
                java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows;
                if(allDisplays){
                    windows=new java.util.ArrayList<>();
                    if(android.os.Build.VERSION.SDK_INT>=30){
                        android.util.SparseArray<java.util.List<android.view.accessibility.AccessibilityWindowInfo>> displays=a.getWindowsOnAllDisplays();
                        if(displays!=null)for(int j=0;j<displays.size();j++){
                            java.util.List<android.view.accessibility.AccessibilityWindowInfo> list=displays.valueAt(j);
                            if(list!=null)windows.addAll(list);
                        }
                    }
                }else windows=a.getWindows();
                try{
                    boolean after=singleFixtureDisplay(inst);
                    if(windows==null||!FormAssistPolicy.nativeDefaultWindowListAllowed(before,after,!windows.isEmpty(),
                            SystemClock.elapsedRealtime(),deadline)){
                        diagnostic="single after="+after+" windows="+(windows==null?-1:windows.size());
                        SystemClock.sleep(150);continue;
                    }
                    android.view.accessibility.AccessibilityWindowInfo own=null;
                    int matches=0,other=0,overlay=0;
                    for(android.view.accessibility.AccessibilityWindowInfo w:windows)
                        if(w.getId()==window){matches++;own=w;}
                    diagnostic="windows="+windows.size()+" matches="+matches;
                    if(own!=null&&matches==1){
                        android.graphics.Rect bounds=new android.graphics.Rect();own.getBoundsInScreen(bounds);
                        boolean point=bounds.contains(x,y);
                        if(android.os.Build.VERSION.SDK_INT>=30){
                            android.graphics.Region region=new android.graphics.Region();own.getRegionInScreen(region);point=region.contains(x,y);
                        }
                        for(android.view.accessibility.AccessibilityWindowInfo w:windows)if(w!=own){
                            if(w.getType()==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION&&(w.isActive()||w.isFocused()))other++;
                            android.graphics.Rect b=new android.graphics.Rect();w.getBoundsInScreen(b);
                            boolean covers=b.contains(x,y);
                            if(android.os.Build.VERSION.SDK_INT>=30){
                                android.graphics.Region region=new android.graphics.Region();w.getRegionInScreen(region);covers=region.contains(x,y);
                            }
                            if(w.getLayer()>=own.getLayer()&&covers)overlay++;
                        }
                        diagnostic+=" app="+(own.getType()==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION)
                            +" active="+own.isActive()+" focused="+own.isFocused()+" point="+point+" other="+other+" overlays="+overlay
                            +" center="+x+","+y+" ownBounds="+bounds;
                        proven=FormAssistPolicy.scopedNativeWindowRootAllowed(matches,
                                own.getType()==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION,
                                android.os.Build.VERSION.SDK_INT<30||own.getDisplayId()==android.view.Display.DEFAULT_DISPLAY,
                                own.isActive(),own.isFocused(),point,other,overlay,SystemClock.elapsedRealtime(),deadline)
                                &&singleFixtureDisplay(inst);
                    }
                }finally{if(windows!=null)for(android.view.accessibility.AccessibilityWindowInfo w:windows)w.recycle();}
                if(!proven)SystemClock.sleep(150);
            }
            assertTrue("real "+(allDisplays?"all-display":"default")+" foreground window proof: "+diagnostic,proven);
            return proven;
        }finally{info.flags=oldFlags;a.setServiceInfo(info);}
    }
    private static AccessibilityNodeInfo fixtureWindowRoot(UiAutomation a,int window,String pkg){
        android.accessibilityservice.AccessibilityServiceInfo info=a.getServiceInfo();assertNotNull(info);
        int flags=info.flags;info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        a.setServiceInfo(info);
        try{
            java.util.List<android.view.accessibility.AccessibilityWindowInfo> windows=a.getWindows();
            try{
                if(windows==null)return null;
                android.view.accessibility.AccessibilityWindowInfo own=null;int matches=0;
                for(android.view.accessibility.AccessibilityWindowInfo w:windows)if(w.getId()==window){matches++;own=w;}
                if(matches!=1||own==null||!own.isActive()||!own.isFocused())return null;
                AccessibilityNodeInfo root=android.os.Build.VERSION.SDK_INT>=33?own.getRoot(0):own.getRoot();
                if(root==null)return null;
                if(root.getWindowId()!=window||!pkg.contentEquals(root.getPackageName())||!root.refresh()){
                    root.recycle();return null;
                }
                return root;
            }finally{if(windows!=null)for(android.view.accessibility.AccessibilityWindowInfo w:windows)w.recycle();}
        }finally{info.flags=flags;a.setServiceInfo(info);}
    }
    @Test public void acceptedWriteSurvivesForegroundInterruptionAndIndependentReadback(){
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();UiAutomation a=inst.getUiAutomation();
        Intent start=new Intent(inst.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
        Activity activity=inst.startActivitySync(start);Dialog[] dialog=new Dialog[1];EditText[] fields=new EditText[3];
        try{
            inst.runOnMainSync(()->{
                LinearLayout layout=new LinearLayout(activity);layout.setOrientation(LinearLayout.VERTICAL);layout.setFocusableInTouchMode(true);
                // Test the app's unobscured content, not an edge-to-edge field
                // center under the system status bar. Production still rejects
                // any overlapping window at the exact target point.
                float density=activity.getResources().getDisplayMetrics().density;
                layout.setPadding(0,Math.round(80*density),0,0);
                for(int i=0;i<3;i++){
                    EditText field=new EditText(activity);field.setSingleLine(true);field.setContentDescription(LABELS[i]);field.setShowSoftInputOnFocus(false);
                    field.setMinHeight(Math.round(56*density));
                    layout.addView(field,new LinearLayout.LayoutParams(-1,-2));fields[i]=field;
                }
                activity.setContentView(layout);layout.requestFocus();
            });
            inst.waitForIdleSync();
            assertEquals(FormAssistPolicy.FillAction.WRITE_TITLE,FormAssistPolicy.fillPlan(7,0,0,0,0));
            AccessibilityNodeInfo initial=await(a,LABELS[0],"");
            int preWindow=initial.getWindowId();String prePackage=initial.getPackageName().toString();
            android.graphics.Rect preBounds=new android.graphics.Rect();initial.getBoundsInScreen(preBounds);initial.recycle();
            // Real separate foreground dialog BEFORE any title dispatch.
            inst.runOnMainSync(()->{
                Dialog d=new Dialog(activity);TextView m=new TextView(activity);m.setText("CI pre-write interruption");
                m.setContentDescription("ci-before-first-write");d.setContentView(m);d.show();dialog[0]=d;
            });
            AccessibilityNodeInfo foreign=await(a,"ci-before-first-write",null);
            assertNotEquals(preWindow,foreign.getWindowId());foreign.recycle();
            assertTrue(FormAssistPolicy.preWriteForeignRouteAllowed(true,false,0,2,0,0,true,true,false,100,3000));
            assertFalse(FormAssistPolicy.preWriteScopedWindowCaptureAllowed(false,true,false,false,true,true,100,200,300));
            inst.runOnMainSync(()->{dialog[0].dismiss();dialog[0]=null;});inst.waitForIdleSync();
            AccessibilityNodeInfo unchanged=await(a,LABELS[0],"");assertEquals(preWindow,unchanged.getWindowId());unchanged.recycle();
            long preDeadline=SystemClock.elapsedRealtime()+30000;
            // The 200198 failure is not a foreign-root response: the actual
            // all-display list misses the original id before any dispatch.
            // Inject only this missing-id policy boundary; wait across a new
            // scan and require both actual Android metadata APIs.
            assertTrue(FormAssistPolicy.formWindowMetadataRetryAllowed(true,false,false,true,true,3,0,0,
                    false,false,true,false,SystemClock.elapsedRealtime(),preDeadline,preDeadline));
            PostWriteWindowRetry beforeDispatch=new PostWriteWindowRetry();beforeDispatch.consume();
            long beforeTime=SystemClock.elapsedRealtime();
            assertTrue(beforeDispatch.arm(beforeTime,preDeadline,1));
            assertFalse(beforeDispatch.begin(beforeTime,preDeadline,preDeadline,1));
            SystemClock.sleep(PostWriteWindowRetry.DELAY+100);
            assertFalse(beforeDispatch.begin(SystemClock.elapsedRealtime(),preDeadline,preDeadline,1));
            assertTrue(beforeDispatch.begin(SystemClock.elapsedRealtime(),preDeadline,preDeadline,2));
            boolean preFirst=proveFixtureWindow(inst,a,preWindow,preBounds.centerX(),preBounds.centerY(),false);
            boolean preAll=proveFixtureWindow(inst,a,preWindow,preBounds.centerX(),preBounds.centerY(),true);
            assertTrue(FormAssistPolicy.postWriteWindowMetadataPairAllowed(preFirst,preAll,singleFixtureDisplay(inst),true,
                    SystemClock.elapsedRealtime(),preDeadline,preDeadline));
            AccessibilityNodeInfo preRoot=fixtureWindowRoot(a,preWindow,prePackage);
            assertNotNull(preRoot);AccessibilityNodeInfo preField=find(preRoot,LABELS[0],0);assertNotNull(preField);
            try{assertEquals("",preField.getText()==null?"":preField.getText().toString());}finally{preField.recycle();}
            boolean preLast=proveFixtureWindow(inst,a,preWindow,preBounds.centerX(),preBounds.centerY(),false);
            assertTrue(FormAssistPolicy.preWriteScopedWindowCaptureAllowed(preFirst,false,true,preLast,singleFixtureDisplay(inst),true,
                    SystemClock.elapsedRealtime(),preDeadline,preDeadline));
            beforeDispatch.finish();assertFalse(beforeDispatch.pending());
            assertFalse(beforeDispatch.arm(SystemClock.elapsedRealtime(),preDeadline,3));
            assertFalse(FormAssistPolicy.nativeRowAdvanceAllowed(true,false));
            // Independent current field read before the first and only title request.
            unchanged=await(a,LABELS[0],"");unchanged.recycle();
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
            inst.waitForIdleSync();read(a,0);
            // The fixture uses real Android roots, not a LINE session. The
            // window-root providers are intentionally unavailable; the exact
            // ordinary active provider must supply a newly refreshed root.
            AccessibilityNodeInfo expected=await(a,LABELS[0],VALUES[0]);
            final int expectedWindow=expected.getWindowId();
            final String expectedPackage=expected.getPackageName().toString();
            android.graphics.Rect fieldBounds=new android.graphics.Rect();expected.getBoundsInScreen(fieldBounds);expected.recycle();
            // Inject only the observed missing-id metadata result at the
            // policy boundary. Both subsequent lists are actual Android
            // observations of the original field/window; no substitute id.
            long proofDeadline=SystemClock.elapsedRealtime()+30000;
            assertTrue(FormAssistPolicy.postWriteWindowMetadataRetryAllowed(true,false,true,true,3,0,0,
                    false,false,true,false,SystemClock.elapsedRealtime(),proofDeadline,proofDeadline));
            assertFalse(FormAssistPolicy.postWriteWindowMetadataRetryAllowed(true,true,true,true,3,0,0,
                    false,false,true,false,SystemClock.elapsedRealtime(),proofDeadline,proofDeadline));
            PostWriteWindowRetry retry=new PostWriteWindowRetry();retry.consume();
            long firstRetry=SystemClock.elapsedRealtime();
            assertTrue(retry.arm(firstRetry,proofDeadline,1));
            assertFalse("same scan cannot query another list",retry.begin(firstRetry,proofDeadline,proofDeadline,1));
            // First independent retry still lacks the old ID at the injected
            // metadata boundary. It must not write or reuse the title action.
            SystemClock.sleep(PostWriteWindowRetry.DELAY+100);
            assertTrue(retry.begin(SystemClock.elapsedRealtime(),proofDeadline,proofDeadline,2));
            assertFalse(FormAssistPolicy.postWriteWindowMetadataPairAllowed(false,false,true,true,
                  SystemClock.elapsedRealtime(),proofDeadline,proofDeadline));
            retry.defer(SystemClock.elapsedRealtime(),proofDeadline);
            assertTrue(retry.pending());read(a,0);
            assertFalse(FormAssistPolicy.nativeRowAdvanceAllowed(true,false));
            SystemClock.sleep(PostWriteWindowRetry.DELAY+100);
            assertFalse(retry.begin(SystemClock.elapsedRealtime(),proofDeadline,proofDeadline,2));
            assertTrue(retry.begin(SystemClock.elapsedRealtime(),proofDeadline,proofDeadline,3));
            // Later full original window: independent refreshed active root
            // plus both real window metadata APIs (no replacement ID).
            AccessibilityNodeInfo prime=a.getRootInActiveWindow();
            assertNotNull(prime);
            try{assertEquals(expectedWindow,prime.getWindowId());
                assertTrue(expectedPackage.contentEquals(prime.getPackageName()));assertTrue(prime.refresh());
            }finally{prime.recycle();}
            boolean ordinary=proveFixtureWindow(inst,a,expectedWindow,fieldBounds.centerX(),fieldBounds.centerY(),false);
            boolean all=proveFixtureWindow(inst,a,expectedWindow,fieldBounds.centerX(),fieldBounds.centerY(),true);
            assertTrue(FormAssistPolicy.postWriteWindowMetadataPairAllowed(ordinary,all,singleFixtureDisplay(inst),true,
                    SystemClock.elapsedRealtime(),proofDeadline,proofDeadline));
            read(a,0);
            NativeRootRoutes.Result<AccessibilityNodeInfo> route=NativeRootRoutes.read(true,true,true,
                SystemClock::elapsedRealtime,SystemClock.elapsedRealtime()+5000,kind->{
                    if(kind!=NativeRootRoutes.Route.STANDARD_ACTIVE)return new NativeRootRoutes.Read<>(null,false,false,false);
                    AccessibilityNodeInfo root=a.getRootInActiveWindow();
                    if(root==null)return new NativeRootRoutes.Read<>(null,false,false,false);
                    boolean same=root.getWindowId()==expectedWindow&&expectedPackage.contentEquals(root.getPackageName());
                    boolean fresh=same&&root.refresh();
                    if(!fresh){root.recycle();return new NativeRootRoutes.Read<>(null,true,false,!same);}
                    return new NativeRootRoutes.Read<>(root,true,true,false);
                });
            retry.finish();assertEquals(2,retry.attempts());assertFalse(retry.pending());
            assertFalse(retry.arm(SystemClock.elapsedRealtime(),proofDeadline,4));
            assertEquals(NativeRootRoutes.Route.STANDARD_ACTIVE,route.accepted);
            assertEquals(1,route.attempted);assertNotNull(route.root);
            AccessibilityNodeInfo actual=find(route.root,LABELS[0],0);
            assertNotNull(actual);
            try{assertEquals(VALUES[0],actual.getText().toString());}finally{actual.recycle();}
            route.root.recycle();
            // 200200: the metadata proof succeeds, but the next active
            // provider can return another window before the row readback.
            // Model that race with a real dialog, not a substituted root ID.
            NativeRootRoutes.PostWritePreference preference=new NativeRootRoutes.PostWritePreference();
            boolean originalProof=proveFixtureWindow(inst,a,expectedWindow,fieldBounds.centerX(),fieldBounds.centerY(),false);
            inst.runOnMainSync(()->{
                Dialog d=new Dialog(activity);TextView marker2=new TextView(activity);
                marker2.setContentDescription("ci-after-proof-foreign");marker2.setText("CI post-proof window");
                d.setContentView(marker2);d.show();dialog[0]=d;
            });
            AccessibilityNodeInfo foreignAfterProof=await(a,"ci-after-proof-foreign",null);
            assertNotEquals(expectedWindow,foreignAfterProof.getWindowId());foreignAfterProof.recycle();
            NativeRootRoutes.Result<AccessibilityNodeInfo> blocked=NativeRootRoutes.read(originalProof,
                preference.ordinaryFirst(true,10),true,SystemClock::elapsedRealtime,SystemClock.elapsedRealtime()+5000,kind->{
                    assertEquals(NativeRootRoutes.Route.STANDARD_ACTIVE,kind);
                    AccessibilityNodeInfo fresh=a.getRootInActiveWindow();assertNotNull(fresh);
                    boolean same=fresh.getWindowId()==expectedWindow&&expectedPackage.contentEquals(fresh.getPackageName());
                    fresh.recycle();assertFalse(same);
                    return new NativeRootRoutes.Read<>(null,true,false,true);
                });
            preference.observe(true,originalProof,10,blocked);
            assertTrue(blocked.contradiction);assertNull(blocked.root);assertEquals(1,blocked.attempted);
            assertFalse(FormAssistPolicy.nativeRowAdvanceAllowed(true,false));
            inst.runOnMainSync(()->{dialog[0].dismiss();dialog[0]=null;});inst.waitForIdleSync();
            read(a,0);
            boolean laterProof=proveFixtureWindow(inst,a,expectedWindow,fieldBounds.centerX(),fieldBounds.centerY(),false);
            assertFalse(preference.ordinaryFirst(true,11));
            NativeRootRoutes.Result<AccessibilityNodeInfo> later=NativeRootRoutes.read(laterProof,
                preference.ordinaryFirst(true,11),true,SystemClock::elapsedRealtime,SystemClock.elapsedRealtime()+5000,kind->{
                    assertEquals(NativeRootRoutes.Route.WINDOW_NO_PREFETCH,kind);
                    AccessibilityNodeInfo fresh=fixtureWindowRoot(a,expectedWindow,expectedPackage);
                    assertNotNull(fresh);
                    return new NativeRootRoutes.Read<>(fresh,true,true,false);
                });
            assertNotNull(later.root);assertFalse(later.contradiction);
            AccessibilityNodeInfo titleRead=find(later.root,LABELS[0],0);assertNotNull(titleRead);
            try{assertEquals(VALUES[0],titleRead.getText().toString());}finally{titleRead.recycle();later.root.recycle();}
            assertTrue(proveFixtureWindow(inst,a,expectedWindow,fieldBounds.centerX(),fieldBounds.centerY(),false));
            SystemClock.sleep(1500);read(a,0);
            assertEquals(FormAssistPolicy.FillAction.WRITE_DESCRIPTION,FormAssistPolicy.fillPlan(7,1,0,0,1));
            focusNextFixture(a,1);read(a,0);
            write(a,1);read(a,1);SystemClock.sleep(1500);read(a,1);
            assertEquals(FormAssistPolicy.FillAction.WRITE_COPYRIGHT,FormAssistPolicy.fillPlan(7,3,0,0,3));
            focusNextFixture(a,2);read(a,0);read(a,1);
            write(a,2);read(a,2);SystemClock.sleep(1500);read(a,2);
            assertEquals(FormAssistPolicy.FillAction.VERIFIED,FormAssistPolicy.fillPlan(7,7,0,0,7));
            inst.runOnMainSync(()->{for(int i=0;i<3;i++)assertEquals(VALUES[i],fields[i].getText().toString());});
        }finally{inst.runOnMainSync(()->{if(dialog[0]!=null)dialog[0].dismiss();activity.finish();});}
    }
    private static void renderEvidence(Instrumentation inst,Activity activity,String document,String label,String value){
        inst.runOnMainSync(()->{
            LinearLayout layout=new LinearLayout(activity);layout.setOrientation(LinearLayout.VERTICAL);
            layout.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            layout.setContentDescription(document);
            TextView item=new TextView(activity);item.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            item.setText(value);item.setContentDescription(label);
            layout.addView(item,new LinearLayout.LayoutParams(-1,-2));activity.setContentView(layout);
        });
        inst.waitForIdleSync();
    }
    /** Observed manager title fragmentation reproduced with disposable native
     * accessibility nodes. The production guard is deny-only; no real LINE
     * item, edit button, upload or review state is touched. */
    @Test public void fragmentedExistingCardsDenyInitialSmartEntry(){
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();UiAutomation automation=inst.getUiAutomation();
        Activity activity=inst.startActivitySync(new Intent(inst.getTargetContext(),MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
        String[] cards={"Sticker Heart - Religious Tr aditions NT$42+ Editing",
            "Sticker Heart - Every day Life NT$42+ Editing",
            "Sticker Heart - D eities 1 NT$42+ Editing",
            "Sticker Heart - D eities 2 NT$42+ Editing"};
        try{
            for(int p=0;p<cards.length;p++){
                renderEvidence(inst,activity,"ci-manager","ci-existing-card",cards[p]);
                AccessibilityNodeInfo card=await(automation,"ci-existing-card",cards[p]);
                try{
                    String raw=card.getText().toString();
                    assertTrue(FormAssistPolicy.existingSeriesBlocksSmartEntry(p,0,0,card.isEditable(),card.isPassword(),raw,""));
                    assertFalse(FormAssistPolicy.existingSeriesBlocksSmartEntry((p+1)%4,0,0,card.isEditable(),card.isPassword(),raw,""));
                    assertFalse(FormAssistPolicy.actionLabel(raw,FormAssistPolicy.TITLES[p],FormAssistPolicy.SERIES[p]));
                }finally{card.recycle();}
                // An official management card can expose its composite title
                // through contentDescription instead of the visible text.
                // Recreate the node and require the same deny-only result.
                renderEvidence(inst,activity,"ci-manager",cards[p],"Editing");
                AccessibilityNodeInfo descriptionCard=await(automation,cards[p],null);
                try{
                    String description=descriptionCard.getContentDescription().toString();
                    String label=descriptionCard.getText()==null?"":descriptionCard.getText().toString();
                    assertEquals(cards[p],description);
                    assertTrue(FormAssistPolicy.existingSeriesBlocksSmartEntry(p,0,0,
                        descriptionCard.isEditable(),descriptionCard.isPassword(),label,description));
                    assertTrue(FormAssistPolicy.existingSeriesBlocksSmartEntry(p,1,0,
                        descriptionCard.isEditable(),descriptionCard.isPassword(),label,description));
                    assertFalse(FormAssistPolicy.existingSeriesBlocksSmartEntry((p+1)%4,0,0,
                        descriptionCard.isEditable(),descriptionCard.isPassword(),label,description));
                    assertFalse(FormAssistPolicy.actionLabel(description,FormAssistPolicy.TITLES[p],FormAssistPolicy.SERIES[p]));
                }finally{descriptionCard.recycle();}
            }
        }finally{inst.runOnMainSync(activity::finish);}
    }
    /** Exercise the four-pack form-to-upload boundary with actual Android
     * fields and the production pack-specific texts. No LINE or Save action. */
    private static void fillFourPackFixture(Instrumentation inst,Activity activity,UiAutomation a,int pack){
        String[] values={FormAssistPolicy.TITLES[pack],FormAssistPolicy.DESCRIPTIONS[pack],FormAssistPolicy.COPYRIGHT};
        inst.runOnMainSync(()->{
            LinearLayout layout=new LinearLayout(activity);layout.setOrientation(LinearLayout.VERTICAL);layout.setFocusableInTouchMode(true);
            float density=activity.getResources().getDisplayMetrics().density;
            layout.setPadding(0,Math.round(80*density),0,0);
            for(int i=0;i<3;i++){
                EditText field=new EditText(activity);field.setContentDescription(LABELS[i]);field.setShowSoftInputOnFocus(false);
                field.setMinHeight(Math.round(56*density));layout.addView(field,new LinearLayout.LayoutParams(-1,-2));
            }
            activity.setContentView(layout);layout.requestFocus();
        });inst.waitForIdleSync();
        int requested=0,matching=0;
        FormAssistPolicy.FillAction[] plan={FormAssistPolicy.FillAction.WRITE_TITLE,FormAssistPolicy.FillAction.WRITE_DESCRIPTION,
                FormAssistPolicy.FillAction.WRITE_COPYRIGHT};
        for(int i=0;i<3;i++){
            for(int j=0;j<i;j++){AccessibilityNodeInfo prior=await(a,LABELS[j],values[j]);prior.recycle();}
            assertEquals(plan[i],FormAssistPolicy.fillPlan(7,matching,0,0,requested));
            assertFalse(FormAssistPolicy.smartUploadReadbackAllowed(true,2,requested,false));
            AccessibilityNodeInfo input=await(a,LABELS[i],"");
            try{
                assertTrue(input.isEditable());assertTrue((input.getActions()&AccessibilityNodeInfo.ACTION_SET_TEXT)!=0);
                requested|=1<<i;
                Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,values[i]);
                assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b));
            }finally{input.recycle();}
            assertEquals(FormAssistPolicy.FillAction.WAIT_READBACK,FormAssistPolicy.fillPlan(7,matching,0,0,requested));
            AccessibilityNodeInfo check=await(a,LABELS[i],values[i]);check.recycle();SystemClock.sleep(1200);
            check=await(a,LABELS[i],values[i]);check.recycle();matching|=1<<i;
        }
        assertEquals(7,matching);assertEquals(FormAssistPolicy.FillAction.VERIFIED,FormAssistPolicy.fillPlan(7,matching,0,0,requested));
        assertTrue(FormAssistPolicy.smartUploadReadbackAllowed(true,2,requested,true));
        for(int i=0;i<3;i++){AccessibilityNodeInfo check=await(a,LABELS[i],values[i]);check.recycle();}
    }
    /** Actual Android node equality and independent reads in a disposable
     * native fixture; not Chrome, LINE, or a real uploaded product. */
    @Test public void sameWindowReplacementCannotCompleteFourPackReadback(){
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();UiAutomation a=inst.getUiAutomation();
        Activity activity=inst.startActivitySync(new Intent(inst.getTargetContext(),MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
        ScopedReadback<AccessibilityNodeInfo> tracker=new ScopedReadback<>(AccessibilityNodeInfo::obtain,AccessibilityNodeInfo::recycle);
        int images=0,remaining=15,uncertain=0,observed=0;
        try{
            for(int p=0;p<4;p++){
                fillFourPackFixture(inst,activity,a,p);
                int count=FormAssistPolicy.COUNTS[p];uncertain|=1<<p;
                String text="CI count "+count;
                renderEvidence(inst,activity,"ci-old-document","ci-count",text);
                AccessibilityNodeInfo old=await(a,"ci-old-document",null),item=await(a,"ci-count",text);
                long now=SystemClock.elapsedRealtime(),deadline=now+30000;
                assertFalse(tracker.observe(p,old.getWindowId(),"fixture-editor",old,item,UploadReadbackPolicy.fullCount(p,count),now,deadline));
                item.recycle();
                renderEvidence(inst,activity,"ci-new-document","ci-count",text);
                AccessibilityNodeInfo doc=await(a,"ci-new-document",null),next=await(a,"ci-count",text);
                assertEquals(old.getWindowId(),doc.getWindowId());assertFalse(old.equals(doc));old.recycle();
                assertFalse(tracker.observe(p,doc.getWindowId(),"fixture-editor",doc,next,true,SystemClock.elapsedRealtime(),deadline));
                doc.recycle();next.recycle();SystemClock.sleep(1200);
                doc=await(a,"ci-new-document",null);next=await(a,"ci-count",text);
                assertTrue(tracker.observe(p,doc.getWindowId(),"fixture-editor",doc,next,true,SystemClock.elapsedRealtime(),deadline));
                doc.recycle();next.recycle();tracker.reset();images+=count;
                assertEquals(-1,BatchSalePolicy.remainingAfterReview(remaining,p,uncertain,observed,100,200));
                renderEvidence(inst,activity,"ci-manager","ci-review","CI review");
                doc=await(a,"ci-manager",null);next=await(a,"ci-review","CI review");
                assertFalse(tracker.observe(p,doc.getWindowId(),"fixture-manager",doc,next,true,SystemClock.elapsedRealtime(),deadline));
                doc.recycle();next.recycle();SystemClock.sleep(1200);
                doc=await(a,"ci-manager",null);next=await(a,"ci-review","CI review");
                assertTrue(tracker.observe(p,doc.getWindowId(),"fixture-manager",doc,next,true,SystemClock.elapsedRealtime(),deadline));
                doc.recycle();next.recycle();tracker.reset();observed|=1<<p;
                remaining=BatchSalePolicy.remainingAfterReview(remaining,p,uncertain,observed,100,200);
            }
            assertEquals(88,images);assertEquals(15,observed);assertEquals(0,remaining);
        }finally{tracker.reset();inst.runOnMainSync(activity::finish);}
    }
    private static void assertIndependentRowCapture(UiAutomation a,AccessibilityNodeInfo input,AccessibilityNodeInfo marker){
        for(int attempt=0;attempt<2;attempt++){
            AccessibilityNodeInfo root=await(a,"ci-row-fixture",null);
            java.util.ArrayList<AccessibilityNodeInfo> nodes=new java.util.ArrayList<>();
            java.util.IdentityHashMap<AccessibilityNodeInfo,AccessibilityNodeInfo> parents=new java.util.IdentityHashMap<>();
            int window=root.getWindowId();String pkg=root.getPackageName().toString();
            boolean inject=attempt==0;
            long deadline=SystemClock.elapsedRealtime()+5000;
            try{
                assertTrue(root.getChildCount()>0);
                NativeRowCapture.Result result=NativeRowCapture.capture(root,nodes,parents,64,8,
                    new NativeRowCapture.Access<AccessibilityNodeInfo>(){
                        public boolean current(){return SystemClock.elapsedRealtime()<deadline;}
                        public boolean inScope(AccessibilityNodeInfo n){return n.getWindowId()==window&&pkg.contentEquals(n.getPackageName());}
                        public int childCount(AccessibilityNodeInfo n){return n.getChildCount();}
                        public AccessibilityNodeInfo child(AccessibilityNodeInfo n,int i){
                            return inject&&n==root?null:n.getChild(i);
                        }
                    });
                if(inject){
                    assertEquals(NativeRowCapture.Result.MISSING_CHILD,result);
                    assertFalse(nodes.contains(input));assertFalse(nodes.contains(marker));
                }else{
                    assertEquals(NativeRowCapture.Result.COMPLETE,result);
                    assertTrue(nodes.contains(input));assertTrue(nodes.contains(marker));
                }
            }finally{if(nodes.isEmpty())root.recycle();else for(AccessibilityNodeInfo n:nodes)n.recycle();}
        }
    }
    /** Reproduce the Android failure class without LINE or account data:
     * a separate marker handle goes stale while the editable row survives.
     * A new independent node read plus a refreshed identical live input
     * must be obtained before the test writes once. */
    @Test public void replacedNonTargetMarkerRequiresFreshRowAndLiveInput(){
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();UiAutomation a=inst.getUiAutomation();
        Intent start=new Intent(inst.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
        Activity activity=inst.startActivitySync(start);LinearLayout[] layout=new LinearLayout[1];TextView[] marker=new TextView[1];
        AccessibilityNodeInfo priorMarker=null,priorInput=null,updatedMarker=null,updatedInput=null;
        try{
            inst.runOnMainSync(()->{
                LinearLayout row=new LinearLayout(activity);row.setOrientation(LinearLayout.VERTICAL);row.setFocusableInTouchMode(true);
                row.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                row.setContentDescription("ci-row-fixture");
                TextView m=new TextView(activity);m.setText("CI counter");m.setContentDescription("ci-row-old-marker");
                EditText input=new EditText(activity);input.setSingleLine(true);input.setContentDescription(LABELS[0]);input.setShowSoftInputOnFocus(false);
                row.addView(m,new LinearLayout.LayoutParams(-1,-2));row.addView(input,new LinearLayout.LayoutParams(-1,-2));
                activity.setContentView(row);row.requestFocus();layout[0]=row;marker[0]=m;
            });
            inst.waitForIdleSync();
            priorMarker=await(a,"ci-row-old-marker","CI counter");priorInput=await(a,LABELS[0],"");
            inst.runOnMainSync(()->{
                layout[0].removeView(marker[0]);TextView next=new TextView(activity);
                next.setText("CI counter");next.setContentDescription("ci-row-new-marker");
                layout[0].addView(next,0,new LinearLayout.LayoutParams(-1,-2));
            });
            inst.waitForIdleSync();
            updatedMarker=await(a,"ci-row-new-marker","CI counter");updatedInput=await(a,LABELS[0],"");
            assertFalse(priorMarker.equals(updatedMarker));assertFalse(priorMarker.refresh());
            assertTrue(priorInput.equals(updatedInput));assertEquals(priorInput.getWindowId(),updatedInput.getWindowId());
            assertTrue(priorInput.refresh());
            // Exercise the production traversal against real native nodes,
            // simulating one unavailable child from the first provider read.
            // The second capture must independently recover both the actual
            // replacement marker and the identical editable input.
            assertIndependentRowCapture(a,updatedInput,updatedMarker);
            android.graphics.Rect expected=new android.graphics.Rect(),actual=new android.graphics.Rect();
            updatedInput.getBoundsInScreen(expected);priorInput.getBoundsInScreen(actual);
            long now=SystemClock.elapsedRealtime();
            assertTrue(FormAssistPolicy.nativeRowReproofAllowed(priorInput.isEditable()&&updatedInput.isEditable(),
                android.text.TextUtils.equals(priorInput.getText(),updatedInput.getText()),expected.equals(actual),
                priorInput.isVisibleToUser()==updatedInput.isVisibleToUser()&&priorInput.getActions()==updatedInput.getActions(),now,now+5000));
            Bundle args=new Bundle();args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,VALUES[0]);
            assertTrue(priorInput.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args));
            read(a,0);SystemClock.sleep(1200);read(a,0);
        }finally{
            for(AccessibilityNodeInfo n:new AccessibilityNodeInfo[]{priorMarker,priorInput,updatedMarker,updatedInput})if(n!=null)n.recycle();
            inst.runOnMainSync(activity::finish);
        }
    }
}
