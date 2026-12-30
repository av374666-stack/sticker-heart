package tw.stickerheart.verification;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import android.graphics.Rect;
import android.graphics.Region;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Optional user-enabled, fixed-purpose assist. No networking, credentials, or submission clicks. */
public final class LocalFormAssistService extends AccessibilityService {
    private static volatile int pending=-1;
    private static volatile long expires;
    private static volatile boolean upload;
    private static volatile boolean smart;
    private static volatile boolean verifyOnly;
    private static volatile int reviewQueue;
    // Volatile only: fresh explicit resumed-batch consent, never persisted or extended.
    private static volatile int resumeReviewMask,resumeBatchMask;
    private static volatile int batchMask;
    private static volatile boolean batchNeedsManager;
    private static volatile int lastBatchReviewed=-1;
    private static volatile int stage;
    private static volatile int navigationStage;
    private static volatile int fillRequestedMask;
    private static volatile boolean formReadbackVerified,countChoiceRequested;
    // At most one owner-completed login recovery per original smart consent.
    private static volatile boolean loginNavigationPending;
    private static volatile boolean loginNavigationRecovered;
    private static volatile long navigationRequestedAt;
    private static volatile long navigationConfirmedAt;
    private static volatile int navigationConfirmedWindow=-1;
    private static volatile int navigationRetries;
    private static volatile long navigationGuardUntil;
    private static volatile AssistFeedback.Step navigationGuardFailure;
    private static void resetNavigationRecovery(){
        navigationRequestedAt=0;navigationConfirmedAt=0;navigationConfirmedWindow=-1;navigationRetries=0;navigationGuardUntil=0;navigationGuardFailure=null;
    }
    private static void clearNavigationObservation(){
        navigationConfirmedAt=0;navigationConfirmedWindow=-1;
    }
    private static LocalFormAssistService liveService;
    private final android.os.Handler scanHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean scanTickRunning,scanTickRequested;
    private final Runnable scanTick=new Runnable(){
        @Override public void run(){
            if(!connected||!FormAssistPolicy.validPack(pending))return;
            scanTickRunning=true;scanTickRequested=false;
            try{scan(null);}finally{scanTickRunning=false;}
            if(connected&&FormAssistPolicy.validPack(pending)&&!scanTickRequested)scanHandler.postDelayed(this,1500);
        }
    };
    private void scheduleScan(){
        if(scanTickRunning)scanTickRequested=true;
        scanHandler.removeCallbacks(scanTick);
        scanHandler.postDelayed(scanTick,500);
    }
    private static volatile long pickerDeadline;
    private static volatile int pickerNavigationStage;
    private static volatile boolean pickerEntryUncertain;
    private static final AssistFeedback feedback=new AssistFeedback();
    static synchronized AssistFeedback.Step result(){
        long now=SystemClock.elapsedRealtime();
        if(FormAssistPolicy.validPack(pending) && (now>=expires || (stage==1 && now>=pickerDeadline)))
            finish(AssistFeedback.Step.EXPIRED);
        return feedback.snapshot(now);
    }
    static synchronized String resultMessage(){
        result();
        return feedback.description(SystemClock.elapsedRealtime());
    }
    static synchronized boolean consentActive(){result();return FormAssistPolicy.validPack(pending);}
    private static void note(AssistFeedback.Step step){feedback.note(step,SystemClock.elapsedRealtime());}
    private static synchronized void finish(AssistFeedback.Step step){
        feedback.finish(step,SystemClock.elapsedRealtime());
        pending=-1;expires=0;stage=0;fillRequestedMask=0;formReadbackVerified=false;countChoiceRequested=false;navigationStage=0;loginNavigationPending=false;loginNavigationRecovered=false;resetNavigationRecovery();pickerDeadline=0;pickerNavigationStage=0;reviewQueue=0;resumeReviewMask=0;resumeBatchMask=0;batchMask=0;batchNeedsManager=false;lastBatchReviewed=-1;
        if(liveService!=null){liveService.resetTlsSession();liveService.scanHandler.removeCallbacks(liveService.scanTick);}
    }
    private static volatile boolean connected;
    @Override protected void onServiceConnected(){
        super.onServiceConnected();
        connected=true;
        liveService=this;
        // Never inherit expanded traversal from an interrupted prior session.
        expandedTreeActive=true;restoreNormalTree();
        // Restore the platform default even after an interrupted process.
        if(Build.VERSION.SDK_INT>=33)try{setCacheEnabled(true);}catch(RuntimeException ignored){}
    }
    @Override public boolean onUnbind(android.content.Intent intent){
        connected=false;
        resetTlsSession();
        scanHandler.removeCallbacks(scanTick);
        if(liveService==this)liveService=null;
        finish(AssistFeedback.Step.CONNECTION_LOST);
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
    private boolean homeEntryClosed,googleEntryClosed,homeEntryDispatched,homeSeenThisScan,directManagerRequested;
    private String homeAddress;
    private int homeWindow=-1,homePack=-1;
    private long homeSince;
    private void clearHomeObservation(){homeWindow=-1;homePack=-1;homeSince=0;homeAddress=null;}
    // One additional *fixed manager* request per fresh smart arm after an
    // independently observed 400. Never retain/restore OAuth URL parameters.
    private boolean login400RetryUsed,login400SeenThisScan;
    private int login400Window=-1,login400Pack=-1,login400Document;
    private long login400Since,login400RequestedAt;
    private void clearLogin400Observation(){login400Window=-1;login400Pack=-1;login400Document=0;login400Since=0;}
    private int directChooserWindow=-1,directChooserPhase=-1;
    private long directChooserSince,directChooserGuardUntil;
    private boolean directChooserSeenThisScan;
    private void clearDirectChooserObservation(){directChooserWindow=-1;directChooserPhase=-1;directChooserSince=0;}
    private int formRecoveryMask,formRecoveryWindow=-1,formRecoveryPhase;
    private long formRecoverySince;
    private boolean formRecoverySeenThisScan;
    private int pickerFileWindow=-1,pickerFilePack=-1;
    private long pickerFileSince;
    private boolean pickerFileSeenThisScan,pickerNavSeenThisScan;
    private final NativePickerProof.StableNavigation pickerNavigation=new NativePickerProof.StableNavigation();
    private final ScopedReadback<AccessibilityNodeInfo> uploadReadback=newNodeReadback();
    private boolean uploadReadbackSeenThisScan;
    private final java.util.List<ScopedReadback<AccessibilityNodeInfo>> reviewReadback=java.util.Arrays.asList(
        newNodeReadback(),newNodeReadback(),newNodeReadback(),newNodeReadback());
    private final java.util.List<ScopedReadback<AccessibilityNodeInfo>> editingReadback=java.util.Arrays.asList(
        newNodeReadback(),newNodeReadback(),newNodeReadback(),newNodeReadback());
    private int reviewSeenThisScan,editingSeenThisScan;
    private static ScopedReadback<AccessibilityNodeInfo> newNodeReadback(){
        return new ScopedReadback<>(AccessibilityNodeInfo::obtain,AccessibilityNodeInfo::recycle);
    }
    private void resetReviewReadback(){
        for(ScopedReadback<AccessibilityNodeInfo> t:reviewReadback)t.reset();
        for(ScopedReadback<AccessibilityNodeInfo> t:editingReadback)t.reset();
        reviewSeenThisScan=0;editingSeenThisScan=0;
    }
    private void clearUnseenReviewReadback(){
        for(int p=0;p<4;p++){
            if((reviewSeenThisScan&(1<<p))==0)reviewReadback.get(p).reset();
            if((editingSeenThisScan&(1<<p))==0)editingReadback.get(p).reset();
        }
    }
    private void clearFormObservation(){formRecoveryWindow=-1;formRecoveryPhase=0;formRecoverySince=0;}
    private void clearPickerFileObservation(){pickerFileWindow=-1;pickerFilePack=-1;pickerFileSince=0;}
    private boolean busy;
    private boolean expandedTreeAttempted;
    private boolean expandedTreeActive;
    private int treeRecoveryMask,unknownWindow=-1,unknownPhase;
    private long unknownSince;
    private boolean unknownSeenThisScan;
    // Only volatile per-arm counts, window IDs and the exact already-verified
    // native address during the bounded recovery. No DOM content or credentials
    // are stored in the cache recovery state.
    private int cacheRecoveryFirstMask,cacheRecoverySecondMask,formCacheFirstMask,formCacheSecondMask;
    private int missingTreeFirstMask,missingTreeSecondMask;
    private boolean cachePendingForm;
    private String cachePendingAddress,verifiedAddress;
    private boolean verifiedPanelThisScan;
    private int fieldFocusMask;
    private int cachePendingPhase,cachePendingWindow=-1,cachePendingMode,cachePendingReads;
    private long cacheReadNext,cacheReadDeadline,cacheCaptureDeadline;
    private boolean cacheDisabledThisScan,cacheFreshThisScan;
    // Exact identity for the special pre- or post-write read pair, never write authority.
    private int preWriteRootRetryMask;
    private AccessibilityNodeInfo cacheScopedDocument;
    private void clearCacheSchedule(){
        cachePendingPhase=0;cachePendingWindow=-1;cachePendingMode=0;cachePendingReads=0;cachePendingForm=false;cachePendingAddress=null;cacheReadNext=0;cacheReadDeadline=0;
        if(cacheScopedDocument!=null){cacheScopedDocument.recycle();cacheScopedDocument=null;}
    }
    private boolean scheduledDocumentMatches(List<AccessibilityNodeInfo> nodes,int window){
        if(cacheScopedDocument==null)return true;
        AccessibilityNodeInfo web=uniqueWebView(nodes);
        return web!=null&&web.getWindowId()==window&&cacheScopedDocument.equals(web);
    }
    private boolean schedulePreWriteRootRetry(int pack){
        if(Build.VERSION.SDK_INT<33||verifiedDocument==null||verifiedAddress==null)return false;
        long now=SystemClock.elapsedRealtime();
        SaleCheckpoint checkpoint=new SaleCheckpoint(this);
        int bit=FormAssistPolicy.formReadbackBit(pack,0);
        if(!FormAssistPolicy.preWriteRootRetryAllowed(smart,verifyOnly,pack,stage,fillRequestedMask,
                pending==pack&&approved(this,pack),checkpoint.uncertain(pack)||checkpoint.observed(pack),
                (preWriteRootRetryMask&bit)!=0,verifiedDocument.getWindowId()>=0,now,expires))return false;
        // Do not retry on the just-failed root or send any input. A later
        // normal active-window scan must prove the same exact WebView before
        // AND after the cache refresh. No deadline or requested bit changes.
        preWriteRootRetryMask|=bit;
        clearCacheSchedule();
        cacheScopedDocument=AccessibilityNodeInfo.obtain(verifiedDocument);
        cachePendingForm=true;cachePendingPhase=bit;cachePendingWindow=verifiedDocument.getWindowId();
        cachePendingMode=1;cachePendingReads=2;cachePendingAddress=verifiedAddress;
        cacheReadNext=now+1500;
        cacheReadDeadline=Math.min(expires,now+FormAssistPolicy.formCacheReadWindow(true));
        feedback.nativePreWriteProbe(1,SystemClock.elapsedRealtime());
        note(AssistFeedback.Step.FORM_CACHE_RECHECK);
        return true;
    }
    private void restoreCaptureCache(){
        if(cacheDisabledThisScan&&Build.VERSION.SDK_INT>=33){
            try{setCacheEnabled(true);}catch(RuntimeException ignored){}
        }
        cacheDisabledThisScan=false;cacheFreshThisScan=false;cacheCaptureDeadline=0;
    }
    // Keep only the dispatched document identity and its exact scope, not
    // a stale field or text. It is never a write permit or reusable authorization.
    private AccessibilityNodeInfo postWriteDocument;
    private String postWriteAddress;
    private int postWritePack=-1,postWriteMask;
    private boolean postWriteInterrupted,postWriteResumeUsed;
    private final PostWriteWindowRetry postWriteWindowRetry=new PostWriteWindowRetry();
    private final NativeRootRoutes.PostWritePreference postWriteRootPreference=new NativeRootRoutes.PostWritePreference();
    private final PostWriteWindowRetry preWriteWindowRetry=new PostWriteWindowRetry();
    private int preWriteWindowRecoveryUsedMask;
    private long scanSerial;
    private boolean nativeRootContradictionThisScan;
    // A missing active root may select a fresh window-root retrieval route
    // for subsequent scans of the very same verified document. This stores
    // identity only, never authorization or editable field values.
    private AccessibilityNodeInfo nativeWindowRouteDocument;
    private String nativeWindowRouteAddress;
    private boolean preWriteScopedRoute;
    private int preWriteRouteX,preWriteRouteY,preWriteRoutePack=-1,preWriteRouteStage=-1,preWriteRouteNavigation=-1;
    private void clearNativeWindowRoute(){
        if(nativeWindowRouteDocument!=null)nativeWindowRouteDocument.recycle();
        nativeWindowRouteDocument=null;nativeWindowRouteAddress=null;preWriteScopedRoute=false;
        preWriteRouteX=0;preWriteRouteY=0;preWriteRoutePack=-1;preWriteRouteStage=-1;preWriteRouteNavigation=-1;
        preWriteWindowRetry.reset();
    }
    private boolean prefersNativeWindowRoute(){
        return verifiedDocument!=null&&verifiedAddress!=null&&nativeWindowRouteDocument!=null
            &&nativeWindowRouteDocument.equals(verifiedDocument)&&verifiedAddress.equals(nativeWindowRouteAddress);
    }
    private void rememberNativeWindowRoute(){
        if(prefersNativeWindowRoute())return;
        clearNativeWindowRoute();
        if(verifiedDocument==null||verifiedAddress==null)return;
        nativeWindowRouteDocument=AccessibilityNodeInfo.obtain(verifiedDocument);nativeWindowRouteAddress=verifiedAddress;
    }
    /** Remember only an original independently verified document/point.
     * A foreign root or a missing id is always rejected for that scan. */
    private boolean preWriteEligible(int pack,boolean scheduled){
        SaleCheckpoint state=new SaleCheckpoint(this);
        String address=scheduled?cachePendingAddress:verifiedAddress;
        return address!=null&&FormAssistPolicy.preWriteForeignRouteAllowed(smart,verifyOnly,pack,navigationStage,stage,
            fillRequestedMask,FormAssistPolicy.official(address,true),approved(this,pack),
            state.uncertain(pack)||state.observed(pack),SystemClock.elapsedRealtime(),expires);
    }
    private void rememberPreWriteRoute(int x,int y,boolean foreign){
        if(verifiedDocument==null||!preWriteEligible(pending,false))return;
        rememberNativeWindowRoute();
        preWriteScopedRoute=true;preWriteRouteX=x;preWriteRouteY=y;
        preWriteRoutePack=pending;preWriteRouteStage=stage;preWriteRouteNavigation=navigationStage;
        feedback.nativePreWriteRouteProbe(foreign?1:4,false,false,false,SystemClock.elapsedRealtime());
    }
    private boolean preWriteRoutePhase(){
        return preWriteScopedRoute&&pending==preWriteRoutePack&&stage==preWriteRouteStage
            &&navigationStage==preWriteRouteNavigation&&fillRequestedMask==0&&smart&&!verifyOnly
            &&(stage==0||stage==2)&&(navigationStage==2||navigationStage==3);
    }
    private boolean preWriteWindowRouteCurrent(){
        return preWriteRoutePhase()&&prefersNativeWindowRoute();
    }
    private boolean scheduledPreWriteWindowRoute(int window){
        return preWriteRoutePhase()&&cacheScopedDocument!=null&&nativeWindowRouteDocument!=null
                &&cacheScopedDocument.equals(nativeWindowRouteDocument)&&cacheScopedDocument.getWindowId()==window
                &&cachePendingAddress!=null&&cachePendingAddress.equals(nativeWindowRouteAddress)
                &&cachePendingForm&&cachePendingWindow==window&&cachePendingMode==1;
    }
    // The preflight has already proved the complete matching original
    // document. Do not spend or clear its scheduled full-capture pair while
    // a delayed metadata probe is pending; let the current full scan run its
    // independent native shell and row checks. No action uses this hold alone.
    private boolean pendingWindowRecoveryPreflight(int pack,int window){
        if(cacheScopedDocument==null||!cachePendingForm||cachePendingWindow!=window)return false;
        if(preWriteWindowRetry.pending()&&scheduledPreWriteWindowRoute(window)&&preWriteEligible(pack,true))return true;
        return postWriteWindowRetry.pending()&&smart&&!verifyOnly&&stage==2&&fillRequestedMask!=0
            &&pending==pack&&postWritePack==pack&&postWriteMask==fillRequestedMask&&postWriteDocument!=null
            &&postWriteDocument.getWindowId()==window&&postWriteDocument.equals(cacheScopedDocument)
            &&postWriteAddress!=null&&postWriteAddress.equals(cachePendingAddress);
    }
    private void clearPostWriteScope(){
        if(postWriteDocument!=null)postWriteDocument.recycle();
        postWriteDocument=null;postWriteAddress=null;postWritePack=-1;postWriteMask=0;
        postWriteInterrupted=false;postWriteResumeUsed=false;postWriteWindowRetry.reset();postWriteRootPreference.reset();
    }
    private boolean postWriteScope(int pack){
        return smart&&!verifyOnly&&stage==2&&fillRequestedMask!=0&&pending==pack&&postWritePack==pack
            &&postWriteMask==fillRequestedMask&&verifiedDocument!=null&&postWriteDocument!=null
            &&postWriteDocument.getWindowId()==verifiedDocument.getWindowId()&&postWriteDocument.equals(verifiedDocument)
            &&postWriteAddress!=null&&postWriteAddress.equals(verifiedAddress);
    }
    private void rememberPostWriteScope(int pack){
        clearPostWriteScope();
        if(verifiedDocument==null||verifiedAddress==null)return;
        postWriteDocument=AccessibilityNodeInfo.obtain(verifiedDocument);postWriteAddress=verifiedAddress;
        postWritePack=pack;postWriteMask=fillRequestedMask;
        feedback.nativePostWriteProbe(0,postWriteMask,false,false,SystemClock.elapsedRealtime());
    }
    private boolean resumePostWriteReadback(int pack){
        // A complete current official snapshot can schedule a read-only pair even
        // when the subsequent live-root provider is unavailable. No write permit.
        if(Build.VERSION.SDK_INT<33||!postWriteScope(pack))return false;
        long now=SystemClock.elapsedRealtime();
        SaleCheckpoint state=new SaleCheckpoint(this);
        if(!FormAssistPolicy.postWriteRootRecoveryAllowed(verifiedAddress!=null&&FormAssistPolicy.official(verifiedAddress,true),
                nativeRootContradictionThisScan,postWriteScope(pack),postWriteInterrupted,postWriteResumeUsed,
                approved(this,pack),state.uncertain(pack)||state.observed(pack),fillRequestedMask,now,expires))return false;
        int phase=FormAssistPolicy.formReadbackBit(pack,fillRequestedMask);
        if(cachePendingForm&&cachePendingPhase==phase&&cachePendingWindow==verifiedDocument.getWindowId()
                &&cachePendingReads>0&&now<cacheReadDeadline)return false;
        postWriteResumeUsed=true;
        clearCacheSchedule();
        cacheScopedDocument=AccessibilityNodeInfo.obtain(verifiedDocument);
        cachePendingForm=true;cachePendingPhase=phase;cachePendingWindow=verifiedDocument.getWindowId();
        cachePendingMode=1;cachePendingReads=2;cachePendingAddress=verifiedAddress;
        cacheReadNext=now+FormAssistPolicy.postWriteReadDelay(true);
        cacheReadDeadline=Math.min(expires,now+FormAssistPolicy.formCacheReadWindow(true));
        feedback.nativePostWriteProbe(3,postWriteMask,true,true,now);
        note(AssistFeedback.Step.FORM_CACHE_RECHECK);
        return true;
    }
    private int copyrightRevealMask,copyrightBlurMask,copyrightFocusMask,copyrightScrollMask;
    private int copyrightWindow=-1,copyrightPack=-1,copyrightKey;
    private long copyrightSince;
    private boolean copyrightSeenThisScan;
    private void clearCopyrightObservation(){copyrightWindow=-1;copyrightPack=-1;copyrightKey=0;copyrightSince=0;}
    private int fieldGeometryWindow=-1,fieldGeometryPack=-1,fieldGeometryMask=-1,fieldGeometryKey,fieldRevealMask;
    private long fieldGeometrySince;
    private boolean fieldGeometrySeenThisScan,fieldGeometryNative;
    private int fieldGeometryStage=-1,fieldGeometryDocument;
    private String fieldGeometryAddress;
    private void clearFieldGeometry(){fieldGeometryWindow=-1;fieldGeometryPack=-1;fieldGeometryMask=-1;fieldGeometryKey=0;fieldGeometrySince=0;
        fieldGeometryNative=false;fieldGeometryStage=-1;fieldGeometryDocument=0;fieldGeometryAddress=null;}
    private boolean nativeGeometryScope(int window,int pack,String address,AccessibilityNodeInfo web){
        return fieldGeometryNative&&web!=null&&fieldGeometryWindow==window&&web.getWindowId()==window
            &&fieldGeometryPack==pack&&fieldGeometryMask==fillRequestedMask&&fieldGeometryStage==stage
            &&fieldGeometryDocument==web.hashCode()&&fieldGeometryAddress!=null&&fieldGeometryAddress.equals(address);
    }
    private void holdNativeScheduledObservation(List<AccessibilityNodeInfo> nodes,String address,int window,int pack,long now){
        if(!cachePendingForm||!fieldGeometryNative)return;
        AccessibilityNodeInfo web=uniqueWebView(nodes);
        SaleCheckpoint state=new SaleCheckpoint(this);
        boolean allowed=FormAssistPolicy.nativeRowScheduledHold(true,nativeGeometryScope(window,pack,address,web),true,
            smart&&!verifyOnly&&pending==pack&&approved(this,pack)&&!state.uncertain(pack)&&!state.observed(pack),
            fieldGeometrySince,now,cacheReadNext,cacheReadDeadline,expires);
        if(allowed){
            // No action, no timestamp update, and no second observation.
            fieldGeometrySeenThisScan=true;
            feedback.nativeRowPairProbe(false,false,true,now);
        }
    }
    private int geometryWindow=-1,geometryPack=-1,geometryControl;
    private final Rect geometryBounds=new Rect();
    private long geometrySince;
    private boolean geometrySeenThisScan;
    private void clearGeometryObservation(){geometryWindow=-1;geometryPack=-1;geometryControl=0;geometryBounds.setEmpty();geometrySince=0;}
    private int managerWindow=-1,managerPhase,managerEvidence;
    private long managerSince;
    private boolean managerSeenThisScan;
    private void clearManagerObservation(){managerWindow=-1;managerPhase=0;managerEvidence=0;managerSince=0;}
    /** The manager title and New button can precede actual item cards. A
     * new navigation request or a fallback must see a stable populated list
     * on two fresh verified snapshots, never count grey loading placeholders.
     * Existing same-title drafts still use their separate exact card check. */
    private boolean stableManagerList(int pack,int evidence){
        if(evidence==0||verifiedDocument==null){clearManagerObservation();return false;}
        int window=verifiedDocument.getWindowId(),phase=FormAssistPolicy.treeRecoveryBit(pack,navigationStage);
        if(window<0||phase==0){clearManagerObservation();return false;}
        managerSeenThisScan=true;
        long now=SystemClock.elapsedRealtime();
        boolean same=managerWindow==window&&managerPhase==phase&&managerEvidence==evidence;
        if(!same){managerWindow=window;managerPhase=phase;managerEvidence=evidence;managerSince=now;return false;}
        return FormAssistPolicy.managerListStable(evidence,same,managerSince,now,expires);
    }
    private void clearUnknownSurfaceObservation(){unknownWindow=-1;unknownPhase=0;unknownSince=0;}
    private final java.util.IdentityHashMap<AccessibilityNodeInfo,AccessibilityNodeInfo> scanParents=new java.util.IdentityHashMap<>();
    private AssistFeedback.Step webRootIssue=AssistFeedback.Step.TLS_WEBVIEW_ABSENT;
    private NativeTlsProof tlsProof;
    private boolean tlsMenuPending;
    private AccessibilityNodeInfo tlsWebView;
    private String lastTlsKey;
    private int tlsAttempts;
    private void resetTlsProof(){
        tlsProof=null;tlsMenuPending=false;
        if(tlsWebView!=null){tlsWebView.recycle();tlsWebView=null;}
    }
    private void resetTlsSession(){
        clearVisualScope();visualAttempted=false;visualAttempts=0;visualRetryAddress=null;visualRetryWindow=-1;
        resetTlsProof();lastTlsKey=null;tlsAttempts=0;expandedTreeAttempted=false;
        clearPostWriteScope();clearNativeWindowRoute();preWriteRootRetryMask=0;preWriteWindowRecoveryUsedMask=0;
        restoreCaptureCache();cacheRecoveryFirstMask=0;cacheRecoverySecondMask=0;formCacheFirstMask=0;formCacheSecondMask=0;missingTreeFirstMask=0;missingTreeSecondMask=0;fieldFocusMask=0;clearCacheSchedule();
        treeRecoveryMask=0;clearUnknownSurfaceObservation();clearManagerObservation();clearGeometryObservation();clearFieldGeometry();fieldRevealMask=0;copyrightRevealMask=0;copyrightBlurMask=0;copyrightFocusMask=0;copyrightScrollMask=0;clearCopyrightObservation();
        homeEntryClosed=false;googleEntryClosed=false;homeEntryDispatched=false;directManagerRequested=false;clearHomeObservation();
        login400RetryUsed=false;login400RequestedAt=0;clearLogin400Observation();
        directChooserGuardUntil=0;clearDirectChooserObservation();
        formRecoveryMask=0;clearFormObservation();clearPickerFileObservation();pickerNavigation.clear();uploadReadback.reset();resetReviewReadback();pickerEntryUncertain=false;
        restoreNormalTree();
    }
    private void restoreNormalTree(){
        if(!expandedTreeActive)return;
        try{
            AccessibilityServiceInfo info=getServiceInfo();
            if(info!=null){
                info.flags&=~AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
                setServiceInfo(info);
            }
        }catch(RuntimeException ignored){}
        expandedTreeActive=false;
    }
    private boolean requestExpandedTree(){
        if(expandedTreeAttempted||SystemClock.elapsedRealtime()>=expires)return false;
        expandedTreeAttempted=true;
        try{
            AccessibilityServiceInfo info=getServiceInfo();
            if(info==null)return false;
            if((info.flags&AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS)==0){
                info.flags|=AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
                setServiceInfo(info);
                expandedTreeActive=true;
                note(AssistFeedback.Step.TLS_TREE_EXPANDING);
                return true;
            }
        }catch(RuntimeException ignored){}
        return false;
    }
    /** The verified Chrome document may temporarily expose mostly invisible
     * structure after a window change. Re-observe using the alternate Android
     * accessibility tree mode, once per pack/navigation phase. No web action,
     * no URL reload, no navigation reset, and no processing this old snapshot.
     * Only a later independently verified snapshot may authorize an action. */
    private boolean recoverUnknownTree(int pack){
        if(verifiedDocument==null||stage!=0||fillRequestedMask!=0||!smart||verifyOnly)return false;
        int bit=FormAssistPolicy.treeRecoveryBit(pack,navigationStage);
        if(bit==0||(treeRecoveryMask&bit)!=0)return false;
        long now=SystemClock.elapsedRealtime();
        int window=verifiedDocument.getWindowId();
        if(window<0)return false;
        unknownSeenThisScan=true;
        boolean same=unknownWindow==window&&unknownPhase==bit;
        if(!same){unknownWindow=window;unknownPhase=bit;unknownSince=now;return false;}
        SaleCheckpoint state=new SaleCheckpoint(this);
        if(!FormAssistPolicy.treeRecoveryAllowed(smart,verifyOnly,pack,navigationStage,stage,fillRequestedMask,
                state.uncertain(pack)||state.observed(pack),treeRecoveryMask,same,unknownSince,now,expires)
                ||!approved(this,pack))return false;
        // Consume before changing the Android service flags; even a failed request
        // cannot loop. No page nodes, identifiers or text persist outside the scan.
        treeRecoveryMask|=bit;
        clearUnknownSurfaceObservation();
        try{
            AccessibilityServiceInfo info=getServiceInfo();
            if(info==null)return false;
            boolean expanded=(info.flags&AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS)!=0;
            if(expanded)info.flags&=~AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            else info.flags|=AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            setServiceInfo(info);
            expandedTreeActive=!expanded;expandedTreeAttempted=true;
            note(AssistFeedback.Step.PAGE_TREE_RECHECK);
            return true;
        }catch(RuntimeException ignored){return false;}
    }
    /** Only when the already origin/TLS-verified document is unusually sparse
     * with no known page evidence. Do not reload the website or reopen a tab.
     * Ask Android to invalidate its accessibility cache; if the same state
     * persists, capture two fresh, cache/prefetch-disabled snapshots. The
     * normal independent page proof remains mandatory for ANY action. */
    private boolean recoverSparseCache(List<AccessibilityNodeInfo> nodes,int pack,int visibleNodes,
            boolean manager,boolean chooser,boolean existing){
        if(Build.VERSION.SDK_INT<33||verifiedDocument==null||!smart||verifyOnly||stage!=0||fillRequestedMask!=0)return false;
        boolean evidence=FormAssistPolicy.sparseCacheEvidence(nodes.size(),visibleNodes,manager,chooser,existing);
        if(!evidence)return false;
        int phase=FormAssistPolicy.treeRecoveryBit(pack,navigationStage),window=verifiedDocument.getWindowId();
        if(phase==0||window<0)return false;
        int attempt=(cacheRecoveryFirstMask&phase)==0?0:(cacheRecoverySecondMask&phase)==0?1:2;
        long now=SystemClock.elapsedRealtime();
        int rawManager=0,rawOld=0,rawNew=0;
        boolean traffic=false,military=false;
        for(AccessibilityNodeInfo n:nodes)if(!n.isPassword()&&!n.isEditable()){
            if(structuralLabel(n,"項目管理","Manage Items"))rawManager++;
            if(structuralLabel(n,"新增","New"))rawNew++;
            String t=value(n.getText()),d=value(n.getContentDescription());
            traffic|=FormAssistPolicy.knownTraffic(t)||FormAssistPolicy.knownTraffic(d);
            military|=FormAssistPolicy.knownMilitary(t)||FormAssistPolicy.knownMilitary(d);
        }
        rawOld=(traffic?1:0)+(military?1:0);
        // Do not replace an in-flight scheduled second read. Those reads are
        // spaced apart so the ordinary manager stability proof can succeed.
        if(!cachePendingForm&&cachePendingPhase==phase&&cachePendingWindow==window&&cachePendingReads>0&&now<cacheReadDeadline){
            feedback.cacheProbe(rawManager,rawOld,rawNew,attempt,cacheFreshThisScan,now);
            note(AssistFeedback.Step.CACHE_FRESH_WAIT);return true;
        }
        if(attempt>=2){feedback.cacheProbe(rawManager,rawOld,rawNew,attempt,cacheFreshThisScan,now);return false;}
        // A read-only cache refresh does not need a second OLD snapshot.
        // TLS or foreground transitions can interrupt that accumulation. The
        // scheduled root still must match the current Chrome window/pack/phase;
        // all new snapshots independently re-prove origin and control identity.
        SaleCheckpoint state=new SaleCheckpoint(this);
        if(!FormAssistPolicy.sparseCacheScheduleAllowed(smart,verifyOnly,pack,navigationStage,stage,fillRequestedMask,
                state.uncertain(pack)||state.observed(pack),approved(this,pack),evidence,verifiedDocument!=null,attempt,now,expires)){
            feedback.cacheProbe(rawManager,rawOld,rawNew,attempt,cacheFreshThisScan,now);return false;
        }
        if(attempt==0)cacheRecoveryFirstMask|=phase;else cacheRecoverySecondMask|=phase;
        clearCacheSchedule();
        cachePendingPhase=phase;cachePendingWindow=window;cachePendingMode=attempt+1;cachePendingReads=2;
        cachePendingAddress=verifiedAddress;
        cacheReadNext=now;cacheReadDeadline=Math.min(expires,now+FormAssistPolicy.formCacheReadWindow(false));
        feedback.cacheProbe(rawManager,rawOld,rawNew,attempt+1,cacheFreshThisScan,now);
        note(AssistFeedback.Step.CACHE_FRESH_REQUESTED);
        return true;
    }
    /** Called only after the original active root was verified as Chrome.
     * A scheduled read never overrides an explicit different window, pack or
     * phase. Use public Android 13+ cache APIs; restore in scan finally.
     * Return null on failure: the entire snapshot is discarded. */
    private boolean recoverFormCache(int pack){
        if(Build.VERSION.SDK_INT<33||verifiedDocument==null||!smart||verifyOnly||(stage!=0&&stage!=2))return false;
        int phase=FormAssistPolicy.formReadbackBit(pack,fillRequestedMask),window=verifiedDocument.getWindowId();
        if(phase==0||window<0)return false;
        int attempt=(formCacheFirstMask&phase)==0?0:(formCacheSecondMask&phase)==0?1:2;
        long now=SystemClock.elapsedRealtime();
        if(cachePendingForm&&cachePendingPhase==phase&&cachePendingWindow==window&&cachePendingReads>0&&now<cacheReadDeadline){
            feedback.formCacheProbe(attempt,cachePendingReads,cacheFreshThisScan,now);
            note(AssistFeedback.Step.FORM_CACHE_RECHECK);return true;
        }
        if(attempt>=2){feedback.formCacheProbe(attempt,0,cacheFreshThisScan,now);return false;}
        SaleCheckpoint checkpoint=new SaleCheckpoint(this);
        if(!FormAssistPolicy.formCacheScheduleAllowed(smart,verifyOnly,pack,stage,fillRequestedMask,
                checkpoint.uncertain(pack)||checkpoint.observed(pack),approved(this,pack),verifiedDocument!=null,attempt,now,expires))return false;
        if(attempt==0)formCacheFirstMask|=phase;else formCacheSecondMask|=phase;
        clearCacheSchedule();
        cachePendingForm=true;cachePendingPhase=phase;cachePendingWindow=window;cachePendingMode=attempt+1;cachePendingReads=2;
        cachePendingAddress=verifiedAddress;
        cacheReadNext=now+FormAssistPolicy.postWriteReadDelay(postWriteScope(pack));
        cacheReadDeadline=Math.min(expires,now+FormAssistPolicy.formCacheReadWindow(true));
        feedback.formCacheProbe(attempt+1,cachePendingReads,cacheFreshThisScan,now);
        note(AssistFeedback.Step.FORM_CACHE_RECHECK);return true;
    }
    private boolean scheduledReadInScope(int pack,int window,long now){
        int phase=cachePendingForm?FormAssistPolicy.formReadbackBit(pack,fillRequestedMask):FormAssistPolicy.treeRecoveryBit(pack,navigationStage);
        boolean stageAllowed=cachePendingForm?(stage==0||stage==2):(stage==0&&fillRequestedMask==0);
        if(Build.VERSION.SDK_INT<33||!FormAssistPolicy.sparseFreshReadAllowed(cachePendingPhase,phase,cachePendingWindow,window,
                cachePendingReads,now,cacheReadDeadline,expires)||!stageAllowed||!smart||verifyOnly){
            clearCacheSchedule();return false;
        }
        return true;
    }
    private boolean scheduledReadPreflight(List<AccessibilityNodeInfo> nodes,String address,int window,int pack,long now){
        int security=nativeSecurityFlags(nodes);
        boolean proofMatches=false;
        if(tlsProof!=null&&tlsProof.verified()){
            AccessibilityNodeInfo web=uniqueWebView(nodes);
            proofMatches=tlsProof.matches(address,window,pack,navigationStage,stage,
                web!=null&&tlsWebView!=null&&tlsWebView.equals(web),now);
        }
        return scheduledDocumentMatches(nodes,window)&&FormAssistPolicy.cacheReadPreflight(cachePendingAddress,address,tlsProof!=null,
            proofMatches,(security&1)!=0,(security&2)!=0);
    }
    private AccessibilityNodeInfo freshScheduledRoot(int window,long now){
        // Keep the API guard local as well as at the scheduling boundary.
        if(Build.VERSION.SDK_INT<33){clearCacheSchedule();return null;}
        int mode=cachePendingMode;
        boolean windowFirst=scheduledPreWriteWindowRoute(window);
        cachePendingReads--;cacheReadNext=now+1500;
        try{
            if(!clearCache()){clearCacheSchedule();note(AssistFeedback.Step.CACHE_FRESH_FAILED);return null;}
            if(mode==2){
                if(!setCacheEnabled(false)){clearCacheSchedule();note(AssistFeedback.Step.CACHE_FRESH_FAILED);return null;}
                cacheDisabledThisScan=true;
            }
            cacheFreshThisScan=true;cacheCaptureDeadline=Math.min(Math.min(expires,cacheReadDeadline),now+FormAssistPolicy.formCacheCaptureWindow(cachePendingForm));
            // A new read-only pair for the exact document that saw a foreign
            // active root uses the exclusive window provider FIRST. If this
            // proof is absent or contradictory, discard the read; no fallback
            // to an unrelated active root and no traversal of another app.
            AccessibilityNodeInfo fresh=windowFirst?freshScopedPreWriteRoot(window,cacheCaptureDeadline):safeActiveRoot(mode==2);
            if(fresh==null&&!windowFirst)fresh=recoverForegroundRoot(FormAssistPolicy.CHROME,false);
            if(fresh==null||fresh.getWindowId()!=window||!FormAssistPolicy.CHROME.equals(value(fresh.getPackageName()))){
                if(fresh!=null)fresh.recycle();
                note(AssistFeedback.Step.CACHE_FRESH_FAILED);return null;
            }
            return fresh;
        }catch(RuntimeException ignored){
            clearCacheSchedule();note(AssistFeedback.Step.CACHE_FRESH_FAILED);return null;
        }
    }
    /** A null child invalidates the entire capture. On the already scoped
     * form read schedule, permit at most two independent root recaptures per
     * requested-field mask using normal cache/prefetch, not a stitched tree.
     * The fresh root must pass the same origin, TLS, row and foreground gates.
     * No readback/command/deadline is inferred from the incomplete capture. */
    private AccessibilityNodeInfo retryMissingFormTree(int window,int pack,ArrayList<AccessibilityNodeInfo> nodes){
        // Keep the API check at the call site as well as the policy gate.
        if(Build.VERSION.SDK_INT<33)return null;
        int phase=FormAssistPolicy.formReadbackBit(pack,fillRequestedMask);
        int attempt=(missingTreeFirstMask&phase)==0?0:(missingTreeSecondMask&phase)==0?1:2;
        long now=SystemClock.elapsedRealtime();
        SaleCheckpoint checkpoint=new SaleCheckpoint(this);
        boolean scoped=Build.VERSION.SDK_INT>=33&&cachePendingForm&&phase!=0&&cachePendingPhase==phase
            &&cachePendingWindow==window&&window>=0&&cachePendingAddress!=null
            &&FormAssistPolicy.official(cachePendingAddress,true);
        boolean authorized=pending==pack&&smart&&!verifyOnly&&(stage==0||stage==2)
            &&(navigationStage==2||navigationStage==3)&&approved(this,pack)
            &&!checkpoint.uncertain(pack)&&!checkpoint.observed(pack);
        if(!FormAssistPolicy.missingFormTreeRetryAllowed(treeLimitReason,nodes.size(),captureNodeLimit,
                scoped,authorized,attempt,now,cacheReadDeadline,expires))return null;
        if(attempt==0)missingTreeFirstMask|=phase;else missingTreeSecondMask|=phase;
        // Never retain a single node from the failed traversal.
        for(AccessibilityNodeInfo node:nodes)node.recycle();
        nodes.clear();scanParents.clear();
        feedback.missingTreeRetryProbe(attempt+1,false,now);
        try{
            if(cacheDisabledThisScan){
                if(!setCacheEnabled(true))return null;
                cacheDisabledThisScan=false;
            }
            if(!clearCache())return null;
            cacheFreshThisScan=true;
            cacheCaptureDeadline=Math.min(Math.min(expires,cacheReadDeadline),
                now+FormAssistPolicy.formCacheCaptureWindow(true));
            AccessibilityNodeInfo fresh=safeActiveRoot(false);
            if(fresh==null)fresh=recoverForegroundRoot(FormAssistPolicy.CHROME,false);
            if(fresh==null)return null;
            if(fresh.getWindowId()!=window||!FormAssistPolicy.CHROME.equals(value(fresh.getPackageName()))){
                fresh.recycle();return null;
            }
            truncated=false;treeLimitReason=0;
            collect(fresh,nodes,0,null);
            long readNow=SystemClock.elapsedRealtime();
            if(truncated||nodes.size()>=captureNodeLimit){
                reportTreeLimit(nodes.size());return null;
            }
            String address=chromeAddress(nodes);
            if(readNow>=cacheReadDeadline||readNow>=expires||pending!=pack||!approved(this,pack)
                    ||!cachePendingAddress.equals(address)||!scheduledReadPreflight(nodes,address,window,pack,readNow)){
                clearCacheSchedule();note(AssistFeedback.Step.CACHE_FRESH_FAILED);return null;
            }
            feedback.clearTreeProbe(readNow);
            feedback.missingTreeRetryProbe(attempt+1,true,readNow);
            return fresh;
        }catch(RuntimeException ignored){return null;}
    }
    private void explainWebRoot(){
        if(!requestExpandedTree())note(webRootIssue);
    }
    private boolean truncated;
    private int captureNodeLimit=FormAssistPolicy.MAX_NODES,treeLimitReason;
    private AccessibilityNodeInfo verifiedDocument;
    static synchronized void arm(int pack,boolean uploadMode) {
        arm(pack,uploadMode,false);
    }
    /** The longer interval applies only to a newly owner-confirmed batch,
     * never extends an existing authorization or changes ZIP validity. */
    private static void arm(int pack,boolean uploadMode,boolean confirmedBatch) {
        if(!FormAssistPolicy.validPack(pack)) return;
        long now=SystemClock.elapsedRealtime(),duration=FormAssistPolicy.assistDuration(confirmedBatch);
        pending=pack;upload=uploadMode;smart=false;verifyOnly=false;reviewQueue=0;resumeReviewMask=0;resumeBatchMask=0;batchMask=0;batchNeedsManager=false;lastBatchReviewed=-1;stage=0;fillRequestedMask=0;formReadbackVerified=false;countChoiceRequested=false;navigationStage=0;loginNavigationPending=false;loginNavigationRecovered=false;resetNavigationRecovery();pickerDeadline=0;pickerNavigationStage=0;expires=now+duration;
        feedback.start(now,duration);
        if(liveService!=null){liveService.resetTlsSession();liveService.scheduleScan();}
    }
    static synchronized void armSmart(int pack){
        if(!FormAssistPolicy.validPack(pack))return;
        arm(pack,true);
        smart=true;
    }
    private static int approvedMask(android.content.Context ctx){
        int mask=0;
        for(int i=0;i<4;i++)if(approved(ctx,i))mask|=1<<i;
        return mask;
    }
    static synchronized boolean armBatch(android.content.Context ctx,int requested,int first){
        SaleCheckpoint state=new SaleCheckpoint(ctx);
        int eligible=BatchSalePolicy.eligible(requested,approvedMask(ctx),state.uncertainMask(),state.observedMask());
        if(!connected||Integer.bitCount(eligible)<2||eligible!=requested||
            !FormAssistPolicy.validPack(first)||(eligible&(1<<first))==0||!state.select(first))return false;
        arm(first,true,true);smart=true;
        batchMask=eligible;
        return true;
    }
    /** Called synchronously by the user's confirmed smart-sale Activity
     * activation. Consume the shared launch budget BEFORE creating the
     * ACTION_VIEW intent. Never renew the consent or replay after failure. */
    static synchronized boolean reserveDirectManagerEntry(android.content.Context ctx,int pack){
        LocalFormAssistService service=liveService;
        if(service==null||pending!=pack)return false;
        SaleCheckpoint state=new SaleCheckpoint(ctx);
        if(!FormAssistPolicy.directManagerEntryAllowed(smart,verifyOnly,pack,state.selected(),
                navigationStage,stage,fillRequestedMask,batchNeedsManager,
                service.homeEntryDispatched||service.homeEntryClosed||service.googleEntryClosed||service.directManagerRequested,
                state.uncertain(pack)||state.observed(pack),approved(ctx,pack),
                connectionState(ctx)==AssistConnectionState.READY,SystemClock.elapsedRealtime(),expires))return false;
        service.homeEntryClosed=true;service.googleEntryClosed=true;service.homeEntryDispatched=true;
        service.directManagerRequested=true;service.clearHomeObservation();
        note(AssistFeedback.Step.DIRECT_MANAGER_ENTRY);
        return true;
    }
    static synchronized void armReview(int pack){
        if(!FormAssistPolicy.validPack(pack))return;
        arm(pack,false);
        verifyOnly=true;
        note(AssistFeedback.Step.REVIEW_WAIT);
    }
    static synchronized boolean armReviewQueue(android.content.Context ctx,int requested){
        int mask=new SaleCheckpoint(ctx).reviewTargets()&requested;
        int first=SaleCheckpoint.firstTarget(mask);
        if(first<0)return false;
        arm(first,false);
        verifyOnly=true;reviewQueue=mask;
        note(AssistFeedback.Step.QUEUE_REVIEW_WAIT);
        return true;
    }
    static synchronized boolean armResumeBatch(android.content.Context ctx,int requestedReviews,int requestedNew){
        SaleCheckpoint state=new SaleCheckpoint(ctx);
        int first=SaleCheckpoint.firstTarget(requestedReviews);
        if(!connected||first<0||!BatchSalePolicy.resumeAdmissible(requestedReviews,requestedNew,
                approvedMask(ctx),state.uncertainMask(),state.observedMask()))return false;
        // Only called from the owner's fresh confirmation. The original arm
        // remains read-only until every requested review is independently seen.
        arm(first,false,true);
        verifyOnly=true;reviewQueue=requestedReviews;resumeReviewMask=requestedReviews;resumeBatchMask=requestedNew;
        note(AssistFeedback.Step.BATCH_RESUME_WAIT);
        return true;
    }
    static synchronized void browserLaunchFailed(){finish(AssistFeedback.Step.BROWSER_LAUNCH_FAILED);}
    static synchronized void disarm(){finish(AssistFeedback.Step.CANCELLED);}
    @Override public void onInterrupt(){finish(AssistFeedback.Step.INTERRUPTED);}
    @Override public void onDestroy(){
        connected=false;
        resetTlsSession();
        scanHandler.removeCallbacks(scanTick);
        if(liveService==this)liveService=null;
        finish(AssistFeedback.Step.CONNECTION_LOST);
        super.onDestroy();
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if(event.getPackageName()!=null)scan(event.getPackageName().toString());
    }
    private AccessibilityNodeInfo safeActiveRoot(boolean noPrefetch){
        try{return noPrefetch&&Build.VERSION.SDK_INT>=33?getRootInActiveWindow(0):getRootInActiveWindow();}
        catch(RuntimeException ignored){return null;}
    }
    /** Recovery only when Android returns no active root. Never override an explicit foreign root.
     * Inspect window metadata only; do not traverse an unrelated application or a background window. */
    private AccessibilityNodeInfo recoverForegroundRoot(String eventPackage,boolean awaitingPicker){
        List<AccessibilityWindowInfo> windows=null;
        try{
            windows=getWindows();
            if(windows==null)return null;
            AccessibilityWindowInfo active=null;int activeCount=0;
            for(AccessibilityWindowInfo w:windows)if(w!=null&&w.isActive()){active=w;activeCount++;}
            if(active==null||!FormAssistPolicy.recoverForegroundWindow(activeCount,
                active.getType()==AccessibilityWindowInfo.TYPE_APPLICATION,active.isFocused()))return null;
            // A window-scoped no-prefetch query can succeed even where the
            // default active-root/prefetch query returns null. All old
            // unique active/focused and package/id checks remain mandatory.
            AccessibilityNodeInfo candidate=null;
            try{candidate=Build.VERSION.SDK_INT>=33?active.getRoot(0):active.getRoot();}catch(RuntimeException ignored){}
            if(candidate==null&&Build.VERSION.SDK_INT>=33&&!cacheDisabledThisScan)
                try{candidate=active.getRoot();}catch(RuntimeException ignored){}
            if(candidate==null)return null;
            String name=value(candidate.getPackageName());
            if(!FormAssistPolicy.matchingWindow(eventPackage==null?name:eventPackage,name,awaitingPicker)
                ||candidate.getWindowId()!=active.getId()){
                candidate.recycle();return null;
            }
            return candidate;
        }catch(RuntimeException ignored){return null;}
        finally{if(windows!=null)for(AccessibilityWindowInfo w:windows)if(w!=null)w.recycle();}
    }
    /** Fresh active-window reads only. Polling never fabricates an event or extends consent. */
    private void scan(String eventPackage) {
        int pack=pending;
        if(busy||!FormAssistPolicy.validPack(pack))return;
        if(navigationStage>0)directManagerRequested=false;
        if(connectionState(this)!=AssistConnectionState.READY){finish(AssistFeedback.Step.CONNECTION_LOST);return;}
        if(SystemClock.elapsedRealtime()>=expires){finish(AssistFeedback.Step.EXPIRED);return;}
        if(!verifyOnly&&!approved(this,pack)){finish(AssistFeedback.Step.ZIP_EXPIRED);return;}
        if(eventPackage!=null && !FormAssistPolicy.matchingWindow(eventPackage,eventPackage,upload&&stage==1)){
            // A foreground change must break an incomplete two-read observation.
            uploadReadback.reset();resetReviewReadback();clearHomeObservation();clearFieldGeometry();clearLogin400Observation();pickerNavigation.clear();return;
        }
        if(visualInFlight){
            if(visualScope!=null&&visualLive(visualScope)){
                if(visualStillForeground(visualScope))return;
                visualInterrupted(visualScope);
            }else visualFailed();
        }
        busy=true;scanSerial++;reviewSeenThisScan=0;editingSeenThisScan=0;nativeRootContradictionThisScan=false;login400SeenThisScan=false;copyrightSeenThisScan=false;unknownSeenThisScan=false;managerSeenThisScan=false;geometrySeenThisScan=false;fieldGeometrySeenThisScan=false;homeSeenThisScan=false;directChooserSeenThisScan=false;formRecoverySeenThisScan=false;pickerFileSeenThisScan=false;pickerNavSeenThisScan=false;uploadReadbackSeenThisScan=false;
        AccessibilityNodeInfo root=null;
        ArrayList<AccessibilityNodeInfo> nodes=new ArrayList<>();
        try {
            root=safeActiveRoot(false);
            if(root==null)root=recoverForegroundRoot(eventPackage,upload&&stage==1);
            if(root==null){clearNavigationObservation();note(AssistFeedback.Step.WINDOW_TRANSITION);return;}
            // Chrome can emit an event before the active window has switched. A mismatched
            // or missing root is never traversed; wait for the next event in the same consent window.
            String name=value(root.getPackageName());
            if(!FormAssistPolicy.matchingWindow(eventPackage==null?name:eventPackage,name,upload&&stage==1)){
                root.recycle();resetTlsProof();clearNavigationObservation();note(AssistFeedback.Step.WINDOW_TRANSITION);return;
            }
            truncated=false;treeLimitReason=0;
            captureNodeLimit=FormAssistPolicy.MAX_NODES;
            if(FormAssistPolicy.CHROME.equals(name)&&smart&&!verifyOnly&&(navigationStage==2||navigationStage==3)){
                SaleCheckpoint captureState=new SaleCheckpoint(this);
                captureNodeLimit=FormAssistPolicy.formCaptureNodeLimit(true,smart,verifyOnly,navigationStage,stage,
                    approved(this,pack),captureState.uncertain(pack)||captureState.observed(pack),SystemClock.elapsedRealtime(),expires);
            }
            scanParents.clear();
            collect(root,nodes,0,null);
            boolean recoveredMissingTree=false;
            if(truncated||nodes.size()>=captureNodeLimit){
                reportTreeLimit(nodes.size());
                root=retryMissingFormTree(root.getWindowId(),pack,nodes);
                if(root==null)return;
                recoveredMissingTree=true;
            }
            feedback.clearTreeProbe(SystemClock.elapsedRealtime());
            // Preflight the existing native address/security before spending a
            // bounded fresh read. A panel opening/closing, absent proof, or
            // different URL must use the existing origin verification path.
            // Every recaptured tree still goes through that path independently.
            if(!recoveredMissingTree&&FormAssistPolicy.CHROME.equals(name)&&cachePendingReads>0){
                long captureNow=SystemClock.elapsedRealtime();
                int window=root.getWindowId();
                // A native panel may have its own window; do not invalidate the
                // original read schedule or count a read while exchanging proof.
                if(tlsProof==null||tlsProof.verified()){
                    String addressBefore=chromeAddress(nodes);
                    // A verified panel can be closing; the prior proof must
                    // match the returned native address and live document.
                    if(addressBefore!=null&&scheduledReadInScope(pack,window,captureNow)){
                        if(cachePendingAddress==null||!cachePendingAddress.equals(addressBefore)&&FormAssistPolicy.official(addressBefore,true)){
                            clearCacheSchedule();
                        }else if(!scheduledDocumentMatches(nodes,window)){
                            // A replacement document cannot use this extra
                            // read-only schedule, even at the identical URL.
                            clearCacheSchedule();note(AssistFeedback.Step.CACHE_FRESH_FAILED);return;
                        }else if(scheduledReadPreflight(nodes,addressBefore,window,pack,captureNow)&&!pendingWindowRecoveryPreflight(pack,window)){
                            if(captureNow<cacheReadNext){
                                holdNativeScheduledObservation(nodes,addressBefore,window,pack,captureNow);
                                return;
                            }
                            for(AccessibilityNodeInfo node:nodes)node.recycle();
                            nodes.clear();scanParents.clear();
                            root=freshScheduledRoot(window,captureNow);
                            if(root==null)return;
                            truncated=false;treeLimitReason=0;collect(root,nodes,0,null);
                            if(truncated||nodes.size()>=captureNodeLimit){
                                reportTreeLimit(nodes.size());
                                root=retryMissingFormTree(window,pack,nodes);
                                if(root==null)return;
                            }
                            if(!addressBefore.equals(chromeAddress(nodes))||!scheduledDocumentMatches(nodes,window)){
                                clearCacheSchedule();note(AssistFeedback.Step.CACHE_FRESH_FAILED);return;
                            }
                        }
                    }
                }
            }
            if(!FormAssistPolicy.CHROME.equals(name)){resetTlsProof();clearNavigationObservation();pick(nodes,pack);return;}
            if(stage==1){
                if(SystemClock.elapsedRealtime()>=pickerDeadline)finish(AssistFeedback.Step.EXPIRED);
                else note(pickerEntryUncertain?AssistFeedback.Step.PICKER_ENTRY_UNCERTAIN:AssistFeedback.Step.PICKER);
                return;
            }
            String address=chromeAddress(nodes);
            long now=SystemClock.elapsedRealtime();
            if(recoverLogin400(root,nodes,address,pack,now))return;
            // Never interact with LINE's login page. A single owner-completed
            // login may recover navigation-only steps (New/type chooser), but
            // never a dispatched write, saved draft edit or upload/picker step.
            // Do not open another login URL, fill credentials or extend consent.
            if(FormAssistPolicy.lineLoginRedirect(address)){
                homeEntryClosed=true;googleEntryClosed=true;clearHomeObservation();
                resetTlsProof();clearNavigationObservation();lastTlsKey=null;tlsAttempts=0;expandedTreeAttempted=false;restoreNormalTree();
                if(FormAssistPolicy.loginNavigationRecoverable(smart,verifyOnly,navigationStage,stage,fillRequestedMask,
                        loginNavigationRecovered,new SaleCheckpoint(this).uncertain(pack),now,expires)){
                    loginNavigationPending=true;
                    note(AssistFeedback.Step.LINE_LOGIN_NAV_WAIT);
                }else if(!verifyOnly&&loginNavigationRecovered){
                    finish(AssistFeedback.Step.LINE_LOGIN_REPEATED);
                }else if(!loginNavigationPending&&FormAssistPolicy.waitForOwnerLogin(verifyOnly,navigationStage,stage))
                    note(AssistFeedback.Step.LINE_LOGIN_WAIT);
                else finish(AssistFeedback.Step.LINE_LOGIN_REQUIRED);
                return;
            }
            if(tlsProof!=null&&tlsProof.expired(now)){finish(tlsMenuPending?AssistFeedback.Step.TLS_MENU_FAILED:AssistFeedback.Step.TLS_REJECTED);return;}
            if(tlsProof!=null&&!tlsProof.verified()){
                if(tlsMenuPending)inspectTlsMenu(nodes,now);
                else inspectTlsPanel(nodes,now);
                return;
            }
            // A proven native new tab can otherwise wait forever for a URL:
            // the launcher restored Chrome, not the official manager. This
            // exception requests only the same fixed official entry as Manual
            // Open. It grants no trust to the eventual web surface.
            if(tlsProof==null&&recoverGoogleLanding(root,nodes,address,pack,now))return;
            if(tlsProof==null&&recoverChromeHome(root,nodes,address,pack,now))return;
            if(address==null){note(tlsProof!=null?AssistFeedback.Step.TLS_RETURN_WAIT:homeEntryDispatched?(directManagerRequested?AssistFeedback.Step.DIRECT_MANAGER_WAIT:AssistFeedback.Step.CHROME_HOME_ENTRY):AssistFeedback.Step.URL_UNAVAILABLE);return;}
            int nativeSecurity=nativeSecurityFlags(nodes);
            boolean secure=(nativeSecurity&1)!=0;
            if((nativeSecurity&2)!=0){finish(AssistFeedback.Step.TLS_REJECTED);return;}
            AccessibilityNodeInfo web=null;
            if(tlsProof!=null){
                web=uniqueWebView(nodes);
                boolean matching=web!=null&&tlsWebView!=null&&tlsWebView.equals(web);
                boolean proved=tlsProof.consume(address,root.getWindowId(),pack,navigationStage,stage,matching,now);
                resetTlsProof();
                if(!proved){finish(AssistFeedback.Step.TLS_REJECTED);return;}
                verifiedPanelThisScan=true;
                secure=true;
            }
            if(!FormAssistPolicy.official(address,secure)){
                if(FormAssistPolicy.needsNativeTlsProof(address)){
                    startTlsPanel(nodes,address,root.getWindowId(),pack,now);
                }else note(FormAssistPolicy.directManagerWait(directManagerRequested,navigationStage)?AssistFeedback.Step.DIRECT_MANAGER_WAIT:AssistFeedback.Step.ORIGIN);
                return;
            }
            // All official form actions are restricted to the one verified top-level
            // document from the same bounded snapshot. No other browser subtree.
            if(web==null)web=uniqueWebView(nodes);
            if(web==null){explainWebRoot();return;}
            verifiedDocument=web;
            verifiedAddress=address;
            ArrayList<AccessibilityNodeInfo> pageNodes=new ArrayList<>();
            for(AccessibilityNodeInfo n:nodes)if(snapshotWithin(n,web)
                &&FormAssistPolicy.CHROME.equals(value(n.getPackageName())))pageNodes.add(n);
            feedback.clearProbe(SystemClock.elapsedRealtime());
            if(loginNavigationPending){
                // Return must first pass the normal trusted origin, TLS, unique
                // document and same pending pack/ZIP checks above. A previous
                // navigation request only opened a screen, never saved an item.
                // Reset the volatile navigation observations once; the next
                // fresh scan must independently classify manager/chooser/details.
                SaleCheckpoint state=new SaleCheckpoint(this);
                if(!FormAssistPolicy.loginNavigationRecoverable(smart,verifyOnly,navigationStage,stage,fillRequestedMask,
                        loginNavigationRecovered,state.uncertain(pack),SystemClock.elapsedRealtime(),expires)
                    ||state.observed(pack)||!approved(this,pack)){
                    finish(AssistFeedback.Step.LINE_LOGIN_REQUIRED);return;
                }
                loginNavigationPending=false;loginNavigationRecovered=true;
                navigationStage=0;resetNavigationRecovery();
                note(AssistFeedback.Step.LINE_LOGIN_NAV_RETURN);
                return;
            }
            if(verifyOnly){
                if(reviewQueue!=0){observeQueue(pageNodes,pack);return;}
                if(verifiedReviewObserved(pageNodes,pack)){
                    if(SystemClock.elapsedRealtime()>=expires){finish(AssistFeedback.Step.EXPIRED);return;}
                    SaleCheckpoint state=new SaleCheckpoint(this);
                    if(!state.observeReview(pack)){finish(AssistFeedback.Step.CHECKPOINT_ERROR);return;}
                    if(batchMask!=0)advanceBatch(state,pack);
                    else finish(AssistFeedback.Step.REVIEW_OBSERVED);
                }else{
                    SaleCheckpoint state=new SaleCheckpoint(this);
                    if(!state.uncertain(pack)||!observeUploadEditor(pageNodes,pack,state))
                        note(state.uncertain(pack)?AssistFeedback.Step.FILE_REVIEW_WAIT:AssistFeedback.Step.REVIEW_WAIT);
                }
                return;
            }
            if(smart){
                if(new SaleCheckpoint(this).observed(pack)){finish(AssistFeedback.Step.REVIEW_OBSERVED);return;}
                int markers=detailMarkers(pageNodes);
                boolean visibleDetails=detailsPage(pageNodes,markers);
                boolean structuralDetails=!visibleDetails&&postTypeStructuralDetails(pageNodes,pack,markers,true);
                boolean details=visibleDetails||structuralDetails;
                boolean stickers=(markers&FormAssistPolicy.EDIT_MARKER)!=0;
                if(FormAssistPolicy.directManagerWait(directManagerRequested,navigationStage)){
                    // Do not fill a stale editor or act on the old chooser
                    // while the explicitly requested manager has not arrived.
                    // navigate() independently proves the manager (including
                    // its existing guarded geometry/visual recovery).
                    if(details||stickers||FormAssistPolicy.partialDetailsSurface(markers)){
                        note(AssistFeedback.Step.DIRECT_MANAGER_WAIT);return;
                    }
                    navigate(pageNodes,pack);return;
                }
                if(batchNeedsManager){
                    // A newly advanced pack starts only on the management page,
                    // never on a previous pack's form even if the fields are blank.
                    if(details||stickers||FormAssistPolicy.partialDetailsSurface(markers)){
                        note(AssistFeedback.Step.BATCH_NEXT);return;
                    }
                    navigate(pageNodes,pack);
                    if(navigationStage>0)batchNeedsManager=false;
                    return;
                }
                if((stage==0||stage==2)&&!details&&!stickers&&FormAssistPolicy.partialDetailsSurface(markers)){
                    if(!recoverFormCache(pack)&&!recoverFormReadback(pack,true)&&!requestExpandedTree()&&!recoverUnknownTree(pack))note(AssistFeedback.Step.FORM_PARTIAL);
                    return;
                }
                if(stage==0&&!details&&!stickers&&navigate(pageNodes,pack))return;
                if(stage==2&&!details&&!stickers&&postTypeReadGate(pack,false,false,false,markers|structuralDetailsMarkers(pageNodes))){
                    feedback.clearFormProbe(SystemClock.elapsedRealtime());
                    if(!recoverFormCache(pack)&&!recoverFormReadback(pack,true))note(AssistFeedback.Step.DETAILS_WAIT);
                    return;
                }
                FormAssistPolicy.SmartAction next=FormAssistPolicy.smartAction(details,stickers,stage==2);
                if(next==FormAssistPolicy.SmartAction.FILL){
                    if(navigationStage==3&&!has(pageNodes,FormAssistPolicy.TITLES[pack])){note(AssistFeedback.Step.DRAFT);return;}
                    fill(pageNodes,pack,structuralDetails);
                }
                else if(next==FormAssistPolicy.SmartAction.UPLOAD)launchPicker(pageNodes,pack);
                else if(stage==2&&details&&!stickers)fill(pageNodes,pack,structuralDetails);
                else if(stage!=2){if(!requestExpandedTree())note(AssistFeedback.Step.PAGE);}
            }else if(upload) launchPicker(pageNodes,pack); else fill(pageNodes,pack);
        } catch(RuntimeException ignored) { finish(AssistFeedback.Step.WINDOW_ERROR); }
        finally {if(!login400SeenThisScan)clearLogin400Observation();restoreCaptureCache();captureNodeLimit=FormAssistPolicy.MAX_NODES;treeLimitReason=0;if(!uploadReadbackSeenThisScan)uploadReadback.reset();clearUnseenReviewReadback();if(!copyrightSeenThisScan)clearCopyrightObservation();if(!fieldGeometrySeenThisScan)clearFieldGeometry();if(!geometrySeenThisScan)clearGeometryObservation();if(!formRecoverySeenThisScan)clearFormObservation();if(!pickerFileSeenThisScan)clearPickerFileObservation();if(!pickerNavSeenThisScan)pickerNavigation.clear();if(!directChooserSeenThisScan)clearDirectChooserObservation();if(!homeSeenThisScan)clearHomeObservation();if(!unknownSeenThisScan)clearUnknownSurfaceObservation();if(!managerSeenThisScan)clearManagerObservation();verifiedDocument=null;verifiedAddress=null;verifiedPanelThisScan=false;scanParents.clear();for(AccessibilityNodeInfo node:nodes)node.recycle();busy=false;}
    }
    /** A launcher can restore an unrelated Google Ads/search tab instead of
     * the official LINE tab (observed on device 200120). No foreign page is
     * ever clicked, filled or read for content; open the fixed official entry
     * once in a separate tab, before any official action, only after two
     * matching native foreground URL observations in this original consent. */
    private static final class Login400Surface {
        final AccessibilityNodeInfo document;
        Login400Surface(AccessibilityNodeInfo doc){document=doc;}
    }
    private Login400Surface login400Surface(List<AccessibilityNodeInfo> nodes){
        AccessibilityNodeInfo web=uniqueWebView(nodes);
        if(web==null)return null;
        int combined=0,codes=0,words=0,editable=0;
        AccessibilityNodeInfo code=null,word=null;
        for(AccessibilityNodeInfo n:nodes)if(snapshotWithin(n,web)){
            // Never read login input values. An editable/password role is a
            // login/form, not an unambiguous terminal error surface.
            if(n.isPassword()||n.isEditable()||textInputRole(n)){editable++;continue;}
            if(!readable(n)||!FormAssistPolicy.CHROME.equals(value(n.getPackageName())))continue;
            String t=value(n.getText()),d=value(n.getContentDescription());
            if(FormAssistPolicy.lineBadRequestMarker(t)||FormAssistPolicy.lineBadRequestMarker(d))combined++;
            if("400".equals(FormAssistPolicy.markerText(t))||"400".equals(FormAssistPolicy.markerText(d))){codes++;code=n;}
            if(FormAssistPolicy.lineBadRequestWords(t)||FormAssistPolicy.lineBadRequestWords(d)){words++;word=n;}
        }
        AccessibilityNodeInfo parent=code==null?null:scanParents.get(code);
        boolean sameParent=parent!=null&&word!=null&&parent.equals(scanParents.get(word))&&snapshotWithin(parent,web)&&!code.equals(word);
        return FormAssistPolicy.lineBadRequestShape(combined,codes,words,sameParent,editable)?new Login400Surface(web):null;
    }
    private boolean freshLogin400(AccessibilityNodeInfo prior,AccessibilityNodeInfo document,String address,int window){
        AccessibilityNodeInfo foreground=recoverForegroundRoot(FormAssistPolicy.CHROME,false);
        if(foreground==null)return false;
        if(!foreground.equals(prior)||foreground.getWindowId()!=window){foreground.recycle();return false;}
        ArrayList<AccessibilityNodeInfo> fresh=new ArrayList<>();
        try{
            scanParents.clear();truncated=false;collect(foreground,fresh,0,null);
            if(truncated||fresh.size()>=captureNodeLimit)return false;
            String current=chromeAddress(fresh);
            Login400Surface error=login400Surface(fresh);
            return address!=null&&address.equals(current)&&FormAssistPolicy.lineLoginRedirect(current)
                &&(nativeSecurityFlags(fresh)&2)==0&&error!=null&&document.equals(error.document)
                &&error.document.getWindowId()==window;
        }finally{for(AccessibilityNodeInfo n:fresh)n.recycle();scanParents.clear();}
    }
    private boolean recoverLogin400(AccessibilityNodeInfo root,List<AccessibilityNodeInfo> nodes,String address,int pack,long now){
        boolean exactHost=FormAssistPolicy.lineLoginRedirect(address);
        // Only this explicitly armed pre-entry path or an exact login host
        // merits inspecting terminal error markers. Never authorize an
        // unknown/truncated host from text, logo or screenshot evidence.
        if(!exactHost&&!directManagerRequested)return false;
        Login400Surface error=login400Surface(nodes);
        if(error==null)return false;
        clearHomeObservation();homeEntryClosed=true;googleEntryClosed=true;
        resetTlsProof();clearNavigationObservation();
        if(!exactHost||(nativeSecurityFlags(nodes)&2)!=0){
            finish(AssistFeedback.Step.LINE_LOGIN_400_UNVERIFIED);return true;
        }
        if(login400RetryUsed){
            if(FormAssistPolicy.line400RetrySettling(true,login400RequestedAt,now,expires))
                note(AssistFeedback.Step.LINE_LOGIN_400_RETRY);
            else finish(AssistFeedback.Step.LINE_LOGIN_400_STOP);
            return true;
        }
        SaleCheckpoint state=new SaleCheckpoint(this);
        if(!smart||verifyOnly||!directManagerRequested||navigationStage!=0||stage!=0||fillRequestedMask!=0
                ||batchNeedsManager||state.selected()!=pack||state.uncertain(pack)||state.observed(pack)||!approved(this,pack)){
            finish(AssistFeedback.Step.LINE_LOGIN_400_STOP);return true;
        }
        int window=root.getWindowId(),doc=error.document.hashCode();
        AccessibilityNodeInfo foreground=recoverForegroundRoot(FormAssistPolicy.CHROME,false);
        boolean active=foreground!=null&&foreground.equals(root)&&foreground.getWindowId()==window&&error.document.getWindowId()==window;
        if(foreground!=null)foreground.recycle();
        if(!active){clearLogin400Observation();note(AssistFeedback.Step.LINE_LOGIN_400_WAIT);return true;}
        login400SeenThisScan=true;
        boolean same=login400Window==window&&login400Pack==pack&&login400Document==doc&&now>=login400Since&&now-login400Since<=10000;
        if(!same){login400Window=window;login400Pack=pack;login400Document=doc;login400Since=now;note(AssistFeedback.Step.LINE_LOGIN_400_WAIT);return true;}
        if(!FormAssistPolicy.line400RetryAllowed(smart,verifyOnly,directManagerRequested,pack,state.selected(),navigationStage,stage,fillRequestedMask,
                batchNeedsManager,false,state.uncertain(pack)||state.observed(pack),approved(this,pack),true,true,active,false,
                true,login400Since,now,expires)){note(AssistFeedback.Step.LINE_LOGIN_400_WAIT);return true;}
        long deadline=expires;
        if(!freshLogin400(root,error.document,address,window)||pending!=pack||expires!=deadline){
            clearLogin400Observation();note(AssistFeedback.Step.LINE_LOGIN_400_WAIT);return true;
        }
        state=new SaleCheckpoint(this);
        if(!FormAssistPolicy.line400RetryAllowed(smart,verifyOnly,directManagerRequested,pack,state.selected(),navigationStage,stage,fillRequestedMask,
                batchNeedsManager,login400RetryUsed,state.uncertain(pack)||state.observed(pack),approved(this,pack),true,true,true,false,
                true,login400Since,SystemClock.elapsedRealtime(),expires)){
            finish(AssistFeedback.Step.LINE_LOGIN_400_STOP);return true;
        }
        // Consume before dispatch; never repeat a failed or uncertain launch.
        // Fixed public manager URL, no query/fragment, no copied OAuth state,
        // no click on the error page, no credential handling; retain the
        // manager gate and the original consent deadline.
        login400RetryUsed=true;login400RequestedAt=SystemClock.elapsedRealtime();clearLogin400Observation();
        lastTlsKey=null;tlsAttempts=0;expandedTreeAttempted=false;restoreNormalTree();
        try{
            android.content.Intent entry=MainActivity.directManagerIntent().addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(entry);
            note(AssistFeedback.Step.LINE_LOGIN_400_RETRY);
            scheduleScan();
        }catch(RuntimeException ignored){finish(AssistFeedback.Step.LINE_LOGIN_400_STOP);}
        return true;
    }
    private boolean recoverGoogleLanding(AccessibilityNodeInfo root,List<AccessibilityNodeInfo> nodes,
            String address,int pack,long now){
        if(!FormAssistPolicy.googleLandingAddress(address)){
            if(address!=null&&!FormAssistPolicy.chromeHomeAddress(address))googleEntryClosed=true;
            return false;
        }
        if(!smart||verifyOnly||stage!=0||navigationStage!=0||fillRequestedMask!=0||batchNeedsManager)return false;
        if(homeEntryDispatched){note(directManagerRequested?AssistFeedback.Step.DIRECT_MANAGER_WAIT:AssistFeedback.Step.CHROME_GOOGLE_ENTRY);return true;}
        SaleCheckpoint state=new SaleCheckpoint(this);
        if(googleEntryClosed||state.uncertain(pack)||state.observed(pack)||!approved(this,pack))return false;
        int window=root.getWindowId();
        if(window<0)return false;
        AccessibilityNodeInfo foreground=recoverForegroundRoot(FormAssistPolicy.CHROME,false);
        boolean sameForeground=foreground!=null&&foreground.equals(root)&&foreground.getWindowId()==window;
        if(foreground!=null)foreground.recycle();
        if(!FormAssistPolicy.googleLandingProof(address,nativeSecurityFlags(nodes),sameForeground))return false;
        homeSeenThisScan=true;
        boolean same=homeWindow==window&&homePack==pack&&address.equals(homeAddress);
        if(!same){
            homeWindow=window;homePack=pack;homeAddress=address;homeSince=now;
            note(AssistFeedback.Step.CHROME_GOOGLE_WAIT);return true;
        }
        if(!FormAssistPolicy.googleEntryAllowed(smart,verifyOnly,pack,navigationStage,stage,fillRequestedMask,
                batchNeedsManager,googleEntryClosed,homeEntryDispatched,state.uncertain(pack)||state.observed(pack),
                approved(this,pack),same,homeAddress,address,homeSince,now,expires)){
            note(AssistFeedback.Step.CHROME_GOOGLE_WAIT);return true;
        }
        long deadline=expires;
        if(!freshGoogleLanding(root,window,address)||pending!=pack||expires!=deadline){
            clearHomeObservation();note(AssistFeedback.Step.CHROME_GOOGLE_WAIT);return true;
        }
        state=new SaleCheckpoint(this);
        if(!FormAssistPolicy.googleEntryAllowed(smart,verifyOnly,pack,navigationStage,stage,fillRequestedMask,
                batchNeedsManager,googleEntryClosed,homeEntryDispatched,state.uncertain(pack)||state.observed(pack),
                approved(this,pack),same,homeAddress,address,homeSince,SystemClock.elapsedRealtime(),expires))return false;
        // Consume BEFORE dispatch. Never replace, close, click or submit the
        // foreign tab. Chrome alone may choose how to honor the new-tab hint.
        homeEntryClosed=true;googleEntryClosed=true;homeEntryDispatched=true;directManagerRequested=true;clearHomeObservation();
        restoreNormalTree();
        try{
            android.content.Intent entry=new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(FormAssistPolicy.MANAGER_ENTRY))
                .setPackage(FormAssistPolicy.CHROME)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(android.provider.Browser.EXTRA_CREATE_NEW_TAB,true);
            startActivity(entry);
            note(AssistFeedback.Step.CHROME_GOOGLE_ENTRY);
        }catch(RuntimeException ignored){finish(AssistFeedback.Step.BROWSER_LAUNCH_FAILED);}
        return true;
    }
    private boolean freshGoogleLanding(AccessibilityNodeInfo previous,int window,String address){
        AccessibilityNodeInfo foreground=recoverForegroundRoot(FormAssistPolicy.CHROME,false);
        if(foreground==null)return false;
        if(!foreground.equals(previous)||foreground.getWindowId()!=window){foreground.recycle();return false;}
        ArrayList<AccessibilityNodeInfo> fresh=new ArrayList<>();
        try{
            truncated=false;collect(foreground,fresh,0,null);
            if(truncated||fresh.size()>=FormAssistPolicy.MAX_NODES)return false;
            String current=chromeAddress(fresh);
            return address.equals(current)&&FormAssistPolicy.googleLandingProof(current,nativeSecurityFlags(fresh),true);
        }finally{for(AccessibilityNodeInfo n:fresh)n.recycle();}
    }
    /** Fixed-purpose, once-per-consent recovery for a native Chrome new tab.
     * Not a web click, not a typed URL, never a login replay or a draft reload. */
    private boolean recoverChromeHome(AccessibilityNodeInfo root,List<AccessibilityNodeInfo> nodes,
            String address,int pack,long now){
        if(!smart||verifyOnly||stage!=0||navigationStage!=0||fillRequestedMask!=0||batchNeedsManager)return false;
        if(!FormAssistPolicy.chromeHomeAddress(address)){
            homeEntryClosed=true;return false;
        }
        int markers=0;boolean focusedInput=false,liveWeb=false,webStructure=false;
        for(AccessibilityNodeInfo n:nodes){
            if(chromeDocument(n)){webStructure=true;if(n.isVisibleToUser())liveWeb=true;}
            if(!nativeChrome(n))continue;
            String id=n.getViewIdResourceName();
            if(n.isFocused()&&(n.isEditable()||"com.android.chrome:id/url_bar".equals(id)))focusedInput=true;
            int marker=FormAssistPolicy.chromeHomeMarker(id);
            markers|=marker;
        }
        // A structural WebView may not paint itself but can have visible content.
        if(webStructure&&!liveWeb)for(AccessibilityNodeInfo n:nodes)if(visible(n)&&inWebTree(n)){liveWeb=true;break;}
        if(liveWeb){homeEntryClosed=true;return false;}
        if(homeEntryClosed&&!homeEntryDispatched)return false;
        if(markers!=3){
            // Android sometimes omits non-interactive NTP structure. One safe
            // expanded read can expose it; no generic unknown URL can navigate.
            if(!homeEntryClosed&&!focusedInput&&requestExpandedTree()){
                note(AssistFeedback.Step.CHROME_HOME_RECHECK);return true;
            }
            return false;
        }
        AccessibilityNodeInfo foreground=recoverForegroundRoot(FormAssistPolicy.CHROME,false);
        boolean sameForeground=foreground!=null&&foreground.equals(root)&&foreground.getWindowId()==root.getWindowId();
        if(foreground!=null)foreground.recycle();
        if(!FormAssistPolicy.chromeHomeSurface(address,markers,focusedInput,false,sameForeground))return false;
        if(homeEntryDispatched){note(directManagerRequested?AssistFeedback.Step.DIRECT_MANAGER_WAIT:AssistFeedback.Step.CHROME_HOME_ENTRY);return true;}
        int window=root.getWindowId();
        if(window<0)return false;
        homeSeenThisScan=true;
        boolean same=homeWindow==window&&homePack==pack&&homeAddress==null;
        if(!same){homeWindow=window;homePack=pack;homeSince=now;homeAddress=null;note(AssistFeedback.Step.CHROME_HOME_WAIT);return true;}
        SaleCheckpoint checkpoint=new SaleCheckpoint(this);
        if(!FormAssistPolicy.chromeHomeEntryAllowed(smart,verifyOnly,pack,navigationStage,stage,fillRequestedMask,
                batchNeedsManager,homeEntryClosed,checkpoint.uncertain(pack)||checkpoint.observed(pack),approved(this,pack),
                same,homeSince,now,expires)){
            note(AssistFeedback.Step.CHROME_HOME_WAIT);return true;
        }
        // Revalidate both marker families, current address/input and active root
        // in a wholly fresh bounded snapshot immediately before dispatch.
        if(!freshChromeHome(root,window)||pending!=pack||!approved(this,pack)||SystemClock.elapsedRealtime()>=expires){
            clearHomeObservation();note(AssistFeedback.Step.CHROME_HOME_RECHECK);return true;
        }
        // Consume BEFORE attempting the Android intent; even a launch failure
        // cannot repeat or extend the user's original authorization.
        homeEntryClosed=true;googleEntryClosed=true;homeEntryDispatched=true;directManagerRequested=true;clearHomeObservation();
        restoreNormalTree();
        try{
            android.content.Intent entry=new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(FormAssistPolicy.MANAGER_ENTRY))
                .setPackage(FormAssistPolicy.CHROME)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(entry);
            note(AssistFeedback.Step.CHROME_HOME_ENTRY);
        }catch(RuntimeException ignored){finish(AssistFeedback.Step.BROWSER_LAUNCH_FAILED);}
        return true;
    }
    private boolean freshChromeHome(AccessibilityNodeInfo previous,int window){
        AccessibilityNodeInfo foreground=recoverForegroundRoot(FormAssistPolicy.CHROME,false);
        if(foreground==null)return false;
        if(!foreground.equals(previous)||foreground.getWindowId()!=window){foreground.recycle();return false;}
        ArrayList<AccessibilityNodeInfo> fresh=new ArrayList<>();
        try{
            // collect() owns all returned nodes; only this separate snapshot
            // contributes to the final pre-dispatch decision.
            truncated=false;collect(foreground,fresh,0,null);
            if(truncated||fresh.size()>=FormAssistPolicy.MAX_NODES)return false;
            int markers=0;boolean focused=false,web=false;
            for(AccessibilityNodeInfo n:fresh){
                if((chromeDocument(n)&&n.isVisibleToUser())||(visible(n)&&inWebTree(n)))web=true;
                if(!nativeChrome(n))continue;
                String id=n.getViewIdResourceName();
                if(n.isFocused()&&(n.isEditable()||"com.android.chrome:id/url_bar".equals(id)))focused=true;
                markers|=FormAssistPolicy.chromeHomeMarker(id);
            }
            return FormAssistPolicy.chromeHomeSurface(chromeAddress(fresh),markers,focused,web,true);
        }finally{for(AccessibilityNodeInfo n:fresh)n.recycle();}
    }
    /** A different, pre-consented pack may start only after exact official review
     * observation of the current dispatched pack. Never re-arm the current pack,
     * extend consent, or click using the previous snapshot. */
    private void advanceBatch(SaleCheckpoint state,int pack){
        int remaining=BatchSalePolicy.remainingAfterReview(batchMask,pack,state.uncertainMask(),
            state.observedMask(),SystemClock.elapsedRealtime(),expires);
        if(remaining<0){finish(AssistFeedback.Step.BATCH_PAUSED);return;}
        if(remaining==0){finish(AssistFeedback.Step.BATCH_REVIEW_DONE);return;}
        int next=BatchSalePolicy.next(remaining,approvedMask(this),state.uncertainMask(),state.observedMask());
        if(next<0||!state.select(next)){finish(AssistFeedback.Step.BATCH_PAUSED);return;}
        if(SystemClock.elapsedRealtime()>=expires){finish(AssistFeedback.Step.EXPIRED);return;}
        batchMask=remaining;batchNeedsManager=true;lastBatchReviewed=pack;pending=next;smart=true;verifyOnly=false;upload=true;
        stage=0;fillRequestedMask=0;formReadbackVerified=false;countChoiceRequested=false;navigationStage=0;resetNavigationRecovery();pickerDeadline=0;pickerNavigationStage=0;
        feedback.clearFormProbe(SystemClock.elapsedRealtime());uploadReadback.reset();resetReviewReadback();pickerEntryUncertain=false;
        note(AssistFeedback.Step.BATCH_NEXT);
        // Existing scan polling will use a fresh official window on the next tick.
    }
    /** Never navigates, clicks or extends consent. Each card must pass the same
     * exact independent check; unresolved packs remain guarded across restarts. */
    private void observeQueue(List<AccessibilityNodeInfo> nodes,int scanPack){
        SaleCheckpoint state=new SaleCheckpoint(this);
        int mask=SaleCheckpoint.reviewTargets(reviewQueue,state.uncertainMask(),state.observedMask());
        int lastMatched=-1;
        boolean newlyEditing=false;
        for(int pack=0;pack<4;pack++){
            if((mask&(1<<pack))==0)continue;
            if(SystemClock.elapsedRealtime()>=expires){finish(AssistFeedback.Step.EXPIRED);return;}
            if(!verifiedReviewObserved(nodes,pack)){
                if(state.ownerExisting(pack)&&!state.observedEditing(pack)&&verifiedOwnerEditingObserved(nodes,pack)){
                    if(SystemClock.elapsedRealtime()>=expires){finish(AssistFeedback.Step.EXPIRED);return;}
                    if(!state.observeEditingCard(pack)){finish(AssistFeedback.Step.CHECKPOINT_ERROR);return;}
                    newlyEditing=true;
                }
                continue;
            }
            if(SystemClock.elapsedRealtime()>=expires){finish(AssistFeedback.Step.EXPIRED);return;}
            if(!state.observeReview(pack)){finish(AssistFeedback.Step.CHECKPOINT_ERROR);return;}
            lastMatched=pack;
        }
        reviewQueue=SaleCheckpoint.reviewTargets(reviewQueue,state.uncertainMask(),state.observedMask());
        if(reviewQueue==0){
            if(resumeBatchMask!=0)advanceResumedBatch(state,lastMatched);
            else finish(AssistFeedback.Step.QUEUE_REVIEW_DONE);
        }else{
            // A timed-out batch may resume on the official sticker editor,
            // not the manager list. Preserve read-only progress/owner notice
            // for the already dispatched pack with the existing strict
            // editor proof and two-read tracker. Do not change pending or
            // consume a new pack based on an upload count.
            if(BatchSalePolicy.queueUploadReadbackAllowed(reviewQueue,scanPack,pending,lastMatched,
                    state.uncertainMask(),state.observedMask(),SystemClock.elapsedRealtime(),expires)
                    &&observeUploadEditor(nodes,scanPack,state))return;
            pending=SaleCheckpoint.firstTarget(reviewQueue);
            note(resumeBatchMask!=0?AssistFeedback.Step.BATCH_RESUME_WAIT:
                newlyEditing||state.observedEditingMask()!=0?AssistFeedback.Step.QUEUE_EDITING_OBSERVED:AssistFeedback.Step.QUEUE_REVIEW_WAIT);
        }
    }
    /** Switch from the read-only queue into the separately pre-consented
     * new packs. Never re-arm, extend the deadline, or reuse this snapshot
     * for a navigation action. A newly proved review card anchors the next scan. */
    private void advanceResumedBatch(SaleCheckpoint state,int lastMatched){
        int next=BatchSalePolicy.resumeNext(resumeReviewMask,resumeBatchMask,approvedMask(this),
            state.uncertainMask(),state.observedMask(),lastMatched,SystemClock.elapsedRealtime(),expires);
        if(next<0||!state.select(next)){finish(AssistFeedback.Step.BATCH_PAUSED);return;}
        if(SystemClock.elapsedRealtime()>=expires){finish(AssistFeedback.Step.EXPIRED);return;}
        batchMask=resumeBatchMask;resumeReviewMask=0;resumeBatchMask=0;reviewQueue=0;
        batchNeedsManager=true;lastBatchReviewed=lastMatched;pending=next;smart=true;verifyOnly=false;upload=true;
        stage=0;fillRequestedMask=0;formReadbackVerified=false;countChoiceRequested=false;
        navigationStage=0;resetNavigationRecovery();pickerDeadline=0;pickerNavigationStage=0;
        feedback.clearFormProbe(SystemClock.elapsedRealtime());uploadReadback.reset();resetReviewReadback();pickerEntryUncertain=false;
        note(AssistFeedback.Step.BATCH_RESUME_NEXT);
        // Next scan must prove the current official manager, the preceding
        // review card where needed, and the next pack's independent eligibility.
    }
    /** Observe exact upload-count text only in a uniquely matched official
     * editing document after a file request. This does not authorize another
     * pack, save, submission, or a repeat upload. */
    private boolean observeUploadEditor(List<AccessibilityNodeInfo> nodes,int pack,SaleCheckpoint state){
        int markers=detailMarkers(nodes),titles=0,editing=0,countNodes=0,count=UploadReadbackPolicy.UNKNOWN;
        boolean other=false,conflict=false;
        AccessibilityNodeInfo countNode=null;
        for(AccessibilityNodeInfo n:nodes)if(readable(n)&&!n.isEditable()){
            if(!webScope(n)||!FormAssistPolicy.CHROME.equals(value(n.getPackageName()))
                    ||n.getWindowId()!=verifiedDocument.getWindowId())return false;
            if(readLabel(n,FormAssistPolicy.TITLES[pack],FormAssistPolicy.TITLES[pack]))titles++;
            if(readLabel(n,"編輯中","Editing"))editing++;
            if(otherCardSeries(n,pack))other=true;
            int shown=UploadReadbackPolicy.nodeCount(value(n.getText()),value(n.getContentDescription()));
            if(shown==UploadReadbackPolicy.CONFLICT)conflict=true;
            else if(shown>=0){countNodes++;count=shown;countNode=n;}
        }
        if(!UploadReadbackPolicy.editorEvidence(pack,(markers&FormAssistPolicy.EDIT_MARKER)!=0,
                detailsPage(nodes,markers)||FormAssistPolicy.partialDetailsSurface(markers),titles,editing,other,countNodes,count,conflict)
                ||!state.uncertain(pack)||state.observed(pack))return false;
        long now=SystemClock.elapsedRealtime();
        if(pending!=pack||now>=expires)return false;
        uploadReadbackSeenThisScan=true;
        if(count==FormAssistPolicy.COUNTS[pack]){
            // The final full-count readback must still belong to the current
            // exact official editor, including after a native-root interruption.
            Rect countBounds=new Rect();countNode.getBoundsInScreen(countBounds);
            if(freshNativeRowSurface(countBounds)!=FormAssistPolicy.NativeLiveGate.PASS
                    ||!countNode.refresh()||!readable(countNode)||!webScope(countNode)
                    ||UploadReadbackPolicy.nodeCount(value(countNode.getText()),value(countNode.getContentDescription()))!=count
                    ||pending!=pack||SystemClock.elapsedRealtime()>=expires){
                uploadReadback.reset();note(AssistFeedback.Step.FILE_UPLOAD_RECHECK);return true;
            }
            now=SystemClock.elapsedRealtime();
        }
        boolean stable=uploadReadback.observe(pack,verifiedDocument.getWindowId(),verifiedAddress,verifiedDocument,countNode,
            UploadReadbackPolicy.fullCount(pack,count),now,expires);
        feedback.uploadProbe(count,FormAssistPolicy.COUNTS[pack],stable,now);
        if(count<FormAssistPolicy.COUNTS[pack]){
            note(AssistFeedback.Step.FILE_UPLOAD_PROGRESS);return true;
        }
        if(!stable){note(AssistFeedback.Step.FILE_UPLOAD_RECHECK);return true;}
        // Only newly confirmed screen evidence is stored; uncertainty remains
        // and only an independently observed review card can advance a batch.
        if(!state.uploadedScreen(pack)){
            if(!state.observeFullUploadScreen(pack)){finish(AssistFeedback.Step.CHECKPOINT_ERROR);return true;}
            Toast.makeText(this,AssistFeedback.Step.FILE_UPLOAD_SCREEN_COMPLETE.message,Toast.LENGTH_LONG).show();
        }
        note(AssistFeedback.Step.FILE_UPLOAD_SCREEN_COMPLETE);
        return true;
    }
    /** Read-only: match one exact title and a review status within the same bounded item card. */
    private static final class ReviewProof {
        final AccessibilityNodeInfo title,scope,status;
        ReviewProof(AccessibilityNodeInfo title,AccessibilityNodeInfo scope,AccessibilityNodeInfo status){this.title=title;this.scope=scope;this.status=status;}
    }
    private ReviewProof reviewProof(List<AccessibilityNodeInfo> nodes,int pack){
        if(!(has(nodes,"項目管理")||has(nodes,"Manage Items")))return null;
        int markers=detailMarkers(nodes);
        if(detailsPage(nodes,markers)||(markers&FormAssistPolicy.EDIT_MARKER)!=0||FormAssistPolicy.partialDetailsSurface(markers))return null;
        AccessibilityNodeInfo title=null;
        for(AccessibilityNodeInfo n:nodes)if(exact(n,FormAssistPolicy.TITLES[pack])){
            if(title!=null)return null;title=n;
        }
        if(title==null)return null;
        // Chrome may expose the complete document but return a null/stale live
        // parent for a flattened card. Use only the original verified snapshot.
        AccessibilityNodeInfo scope=scanParents.get(title);
        for(int level=0;scope!=null&&level<3;level++,scope=scanParents.get(scope)){
            List<AccessibilityNodeInfo> local=snapshotCard(scope,title);
            if(local==null)return null;
            int titles=0,reviews=0,editing=0,previews=chromeActions(local,"預覽","Preview").size();
            boolean other=false;AccessibilityNodeInfo status=null;
            for(AccessibilityNodeInfo n:local){
                if(exact(n,FormAssistPolicy.TITLES[pack]))titles++;
                if(visible(n)&&(FormAssistPolicy.reviewLabel(value(n.getText()))||FormAssistPolicy.reviewLabel(value(n.getContentDescription())))){reviews++;status=n;}
                if(exact(n,"編輯中")||exact(n,"Editing"))editing++;
                if(otherCardSeries(n,pack))other=true;
            }
            if(FormAssistPolicy.reviewCardAllowed(titles,reviews,editing,previews,other))return new ReviewProof(title,scope,status);
            if(other||titles>1||reviews>1||editing>0||previews>1)return null;
        }
        return null;
    }
    /** Read-only distinct evidence: one exact title, Editing and Edit in its
     * own verified manager card; never treat Editing as review or file count. */
    private ReviewProof ownerEditingProof(List<AccessibilityNodeInfo> nodes,int pack){
        if(!(has(nodes,"項目管理")||has(nodes,"Manage Items")))return null;
        int markers=detailMarkers(nodes);
        if(detailsPage(nodes,markers)||(markers&FormAssistPolicy.EDIT_MARKER)!=0||FormAssistPolicy.partialDetailsSurface(markers))return null;
        AccessibilityNodeInfo title=null;
        for(AccessibilityNodeInfo n:nodes)if(exact(n,FormAssistPolicy.TITLES[pack])){
            if(title!=null)return null;title=n;
        }
        if(title==null)return null;
        AccessibilityNodeInfo scope=scanParents.get(title);
        for(int level=0;scope!=null&&level<3;level++,scope=scanParents.get(scope)){
            List<AccessibilityNodeInfo> local=snapshotCard(scope,title);
            if(local==null)return null;
            int titles=0,editing=0,reviews=0,edits=chromeActions(local,"編輯","Edit").size();
            boolean other=false;AccessibilityNodeInfo status=null;
            for(AccessibilityNodeInfo n:local){
                if(exact(n,FormAssistPolicy.TITLES[pack]))titles++;
                if(exact(n,"編輯中")||exact(n,"Editing")){editing++;status=n;}
                if(visible(n)&&(FormAssistPolicy.reviewLabel(value(n.getText()))||FormAssistPolicy.reviewLabel(value(n.getContentDescription()))))reviews++;
                if(otherCardSeries(n,pack))other=true;
            }
            if(FormAssistPolicy.ownerEditingCardAllowed(titles,editing,edits,reviews,other))return new ReviewProof(title,scope,status);
            if(other||titles>1||editing>1||reviews>0||edits>1)return null;
        }
        return null;
    }
    private boolean verifiedOwnerEditingObserved(List<AccessibilityNodeInfo> nodes,int pack){
        if(!FormAssistPolicy.validPack(pack)||verifiedDocument==null||verifiedAddress==null)return false;
        ReviewProof proof=ownerEditingProof(nodes,pack);
        ScopedReadback<AccessibilityNodeInfo> tracker=editingReadback.get(pack);
        if(proof==null){tracker.reset();return false;}
        editingSeenThisScan|=1<<pack;
        long now=SystemClock.elapsedRealtime();
        if(!tracker.observe(pack,verifiedDocument.getWindowId(),verifiedAddress,verifiedDocument,proof.scope,true,now,expires))return false;
        Rect bounds=new Rect();proof.title.getBoundsInScreen(bounds);
        long deadline=Math.min(expires,now+8000);
        if(bounds.isEmpty()||freshNativeRowSurface(bounds)!=FormAssistPolicy.NativeLiveGate.PASS
                ||!proof.title.refresh()||!proof.status.refresh()||!proof.scope.refresh()
                ||!exact(proof.title,FormAssistPolicy.TITLES[pack])
                ||!(exact(proof.status,"編輯中")||exact(proof.status,"Editing"))
                ||!readExactNativeWindow(verifiedDocument.getWindowId(),bounds.centerX(),bounds.centerY(),false,deadline).proven
                ||SystemClock.elapsedRealtime()>=deadline){
            tracker.reset();return false;
        }
        ReviewProof refreshed=ownerEditingProof(nodes,pack);
        if(refreshed==null||!proof.scope.equals(refreshed.scope)||!proof.title.equals(refreshed.title)||!proof.status.equals(refreshed.status)){
            tracker.reset();return false;
        }
        tracker.reset();return true;
    }
    /** Existing pure snapshot check for navigation only. No checkpoint mutation. */
    private boolean reviewObserved(List<AccessibilityNodeInfo> nodes,int pack){return reviewProof(nodes,pack)!=null;}
    /** Persist review-screen evidence only after independent matching scans of
     * the actual same document/card, then current exclusive window and status
     * refresh. Never navigate or accept terms/submit from this read-only path. */
    private boolean verifiedReviewObserved(List<AccessibilityNodeInfo> nodes,int pack){
        if(!FormAssistPolicy.validPack(pack)||verifiedDocument==null||verifiedAddress==null)return false;
        ReviewProof proof=reviewProof(nodes,pack);
        ScopedReadback<AccessibilityNodeInfo> tracker=reviewReadback.get(pack);
        if(proof==null){tracker.reset();return false;}
        reviewSeenThisScan|=1<<pack;
        long now=SystemClock.elapsedRealtime();
        if(!tracker.observe(pack,verifiedDocument.getWindowId(),verifiedAddress,verifiedDocument,proof.scope,true,now,expires))return false;
        Rect bounds=new Rect();proof.title.getBoundsInScreen(bounds);
        long deadline=Math.min(expires,now+8000);
        if(bounds.isEmpty()||freshNativeRowSurface(bounds)!=FormAssistPolicy.NativeLiveGate.PASS
                ||!proof.title.refresh()||!proof.status.refresh()||!proof.scope.refresh()
                ||!exact(proof.title,FormAssistPolicy.TITLES[pack])||!visible(proof.status)
                ||!(FormAssistPolicy.reviewLabel(value(proof.status.getText()))||FormAssistPolicy.reviewLabel(value(proof.status.getContentDescription())))
                ||!readExactNativeWindow(verifiedDocument.getWindowId(),bounds.centerX(),bounds.centerY(),false,deadline).proven
                ||SystemClock.elapsedRealtime()>=deadline){
            tracker.reset();return false;
        }
        ReviewProof refreshed=reviewProof(nodes,pack);
        if(refreshed==null||!proof.scope.equals(refreshed.scope)||!proof.title.equals(refreshed.title)||!proof.status.equals(refreshed.status)){
            tracker.reset();return false;
        }
        tracker.reset();
        return true;
    }

    private static boolean structuralLabel(AccessibilityNodeInfo n,String a,String b){
        return !n.isPassword()&&!n.isEditable()&&(FormAssistPolicy.actionLabel(value(n.getText()),a,b)
            ||FormAssistPolicy.actionLabel(value(n.getContentDescription()),a,b));
    }
    private boolean geometryInside(AccessibilityNodeInfo n,Rect viewport,Rect out){
        n.getBoundsInScreen(out);
        return !out.isEmpty()&&!viewport.isEmpty()&&viewport.contains(out)&&!out.equals(viewport)
            &&webScope(n)&&n.getWindowId()==verifiedDocument.getWindowId()
            &&FormAssistPolicy.CHROME.equals(value(n.getPackageName()))&&!n.isPassword();
    }
    private boolean structuralHeading(AccessibilityNodeInfo n){
        for(AccessibilityNodeInfo cursor=n;cursor!=null;cursor=scanParents.get(cursor)){
            if(cursor.equals(verifiedDocument))return true;
            if(cursor.isClickable()||cursor.isEditable()||(cursor.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0)return false;
        }
        return false;
    }
    /** Do not promote invisible structure to ordinary readable/actionable nodes.
     * Chrome can expose a complete desktop manager with only a handful of
     * nodes flagged visible. For this one navigation-only transition, prove
     * the exact manager heading, both known cards, a single isolated New
     * action and its real geometry. Never coordinate-tap an invisible node.
     * Recheck on a second independent scan plus fresh native window and
     * exact control identities, then request ONE semantic New (no mutation).
     * A rejected request may be observed but is never replayed. */
    private boolean recoverManagerGeometry(List<AccessibilityNodeInfo> nodes,int pack,int visibleNodes){
        if(verifiedDocument==null||navigationStage!=0||stage!=0||fillRequestedMask!=0||!smart||verifyOnly
                ||visibleNodes<=0||visibleNodes>nodes.size()/4)return false;
        Rect viewport=new Rect();verifiedDocument.getBoundsInScreen(viewport);
        int headings=0,markers=0,unresolved=0;
        boolean existing=false,chooser=false;
        AccessibilityNodeInfo heading=null,traffic=null,military=null;
        ArrayList<AccessibilityNodeInfo> controls=new ArrayList<>(),labels=new ArrayList<>();
        for(AccessibilityNodeInfo n:nodes){
            if(n.isPassword())return false;
            if(!n.isEditable()){
                String t=value(n.getText()),d=value(n.getContentDescription());
                markers|=FormAssistPolicy.detailMarker(t)|FormAssistPolicy.detailMarker(d);
                existing|=FormAssistPolicy.possibleExistingSeries(pack,t)||FormAssistPolicy.possibleExistingSeries(pack,d);
                chooser|=structuralLabel(n,"選擇商品類型","Select item type");
                Rect bounds=new Rect();
                if(structuralLabel(n,"項目管理","Manage Items")&&structuralHeading(n)){
                    headings++;if(geometryInside(n,viewport,bounds))heading=n;
                }
                if((FormAssistPolicy.knownTraffic(t)||FormAssistPolicy.knownTraffic(d))&&geometryInside(n,viewport,bounds))traffic=n;
                if((FormAssistPolicy.knownMilitary(t)||FormAssistPolicy.knownMilitary(d))&&geometryInside(n,viewport,bounds))military=n;
            }
            if(!structuralLabel(n,"新增","New"))continue;
            AccessibilityNodeInfo control=null;
            for(AccessibilityNodeInfo cursor=n;cursor!=null&&webScope(cursor);cursor=scanParents.get(cursor)){
                if(cursor.isEditable()||cursor.isPassword()||cursor.equals(verifiedDocument))break;
                if(cursor.isClickable()||(cursor.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0){
                    if(cursor.isEnabled()&&cursor.isClickable()&&(cursor.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0)control=cursor;
                    break;
                }
            }
            if(control==null){unresolved++;continue;}
            if(!controls.contains(control)){controls.add(control);labels.add(n);}
        }
        boolean incompatible=chooser||unresolved!=0||FormAssistPolicy.partialDetailsSurface(markers)
            ||(markers&FormAssistPolicy.EDIT_MARKER)!=0;
        AccessibilityNodeInfo target=controls.size()==1?controls.get(0):null,label=controls.size()==1?labels.get(0):null;
        Rect targetBounds=new Rect(),labelBounds=new Rect();
        boolean geometry=target!=null&&heading!=null&&traffic!=null&&military!=null
            &&!traffic.equals(military)&&!heading.equals(traffic)&&!heading.equals(military)
            &&geometryInside(target,viewport,targetBounds)&&geometryInside(label,viewport,labelBounds)&&targetBounds.contains(labelBounds);
        int subtree=0,conflicts=0;
        if(target!=null)for(AccessibilityNodeInfo n:nodes)if(snapshotWithin(n,target)){
            subtree++;
            if(n.isEditable()||n.isPassword()||(!n.equals(target)&&(n.isClickable()||(n.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0)))conflicts++;
            for(String t:new String[]{value(n.getText()),value(n.getContentDescription())})
                if(!FormAssistPolicy.actionDecoration(t,"新增","New")&&!FormAssistPolicy.actionLabel(t,"新增","New"))conflicts++;
        }
        geometry=geometry&&subtree>=1&&subtree<=8&&conflicts==0;
        boolean evidence=FormAssistPolicy.managerGeometryEvidence(nodes.size(),visibleNodes,headings,traffic!=null,military!=null,
            controls.size(),existing,incompatible,geometry);
        long now=SystemClock.elapsedRealtime();
        feedback.geometryProbe(headings,traffic!=null,military!=null,controls.size(),existing,incompatible,geometry,evidence,now);
        if(!evidence)return false;
        // Do not advance another pack on structural evidence alone: its
        // prior review card must also independently pass the usual visible proof.
        SaleCheckpoint checkpoint=new SaleCheckpoint(this);
        boolean batchReady=!batchNeedsManager||(FormAssistPolicy.validPack(lastBatchReviewed)
            &&checkpoint.observed(lastBatchReviewed)&&reviewObserved(nodes,lastBatchReviewed));
        if(!batchReady)return false;
        int window=target.getWindowId(),x=labelBounds.centerX(),y=labelBounds.centerY(),competing=0;
        for(AccessibilityNodeInfo n:scanParents.keySet())if(!n.equals(target)&&n.isEnabled()
            &&(n.isClickable()||n.isEditable()||(n.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0)){
            Rect bounds=new Rect();n.getBoundsInScreen(bounds);if(bounds.contains(x,y))competing++;
        }
        if(proveTapWindow(window,x,y,competing,1,subtree,conflicts)!=null){
            note(AssistFeedback.Step.MANAGER_GEOMETRY_BLOCKED);return true;
        }
        geometrySeenThisScan=true;
        boolean same=geometryWindow==window&&geometryPack==pack&&geometryControl==target.hashCode()&&geometryBounds.equals(targetBounds);
        if(!same){
            geometryWindow=window;geometryPack=pack;geometryControl=target.hashCode();geometryBounds.set(targetBounds);geometrySince=now;
            note(AssistFeedback.Step.MANAGER_GEOMETRY_WAIT);return true;
        }
        if(!FormAssistPolicy.managerGeometryAllowed(evidence,smart,verifyOnly,pack,navigationStage,stage,fillRequestedMask,
                checkpoint.uncertain(pack)||checkpoint.observed(pack),approved(this,pack),batchReady,
                same,geometrySince,now,expires)){
            note(AssistFeedback.Step.MANAGER_GEOMETRY_WAIT);return true;
        }
        // Refresh the exact semantic evidence rather than trust the old
        // isVisibleToUser flags. Bounds and semantic identity must not change.
        Rect refreshed=new Rect();
        if(!verifiedDocument.refresh()||!target.refresh()||(!target.equals(label)&&!label.refresh())
            ||!heading.refresh()||!traffic.refresh()||!military.refresh()
            ||!target.isEnabled()||!target.isClickable()||target.isEditable()||target.isPassword()
            ||(target.getActions()&AccessibilityNodeInfo.ACTION_CLICK)==0
            ||!structuralLabel(label,"新增","New")||!structuralLabel(heading,"項目管理","Manage Items")
            ||!(FormAssistPolicy.knownTraffic(value(traffic.getText()))||FormAssistPolicy.knownTraffic(value(traffic.getContentDescription())))
            ||!(FormAssistPolicy.knownMilitary(value(military.getText()))||FormAssistPolicy.knownMilitary(value(military.getContentDescription())))){
            clearGeometryObservation();note(AssistFeedback.Step.MANAGER_GEOMETRY_BLOCKED);return true;
        }
        verifiedDocument.getBoundsInScreen(refreshed);
        if(!viewport.equals(refreshed)||!geometryInside(target,viewport,refreshed)||!targetBounds.equals(refreshed)
            ||!geometryInside(label,viewport,refreshed)||!labelBounds.equals(refreshed)
            ||!geometryInside(heading,viewport,refreshed)||!geometryInside(traffic,viewport,refreshed)||!geometryInside(military,viewport,refreshed)
            ||proveTapWindow(window,x,y,competing,1,subtree,conflicts)!=null
            ||pending!=pack||!approved(this,pack)||SystemClock.elapsedRealtime()>=expires
            ||new SaleCheckpoint(this).uncertain(pack)||new SaleCheckpoint(this).observed(pack)
            ||navigationStage!=0||stage!=0||fillRequestedMask!=0||!smart||verifyOnly){
            clearGeometryObservation();note(AssistFeedback.Step.MANAGER_GEOMETRY_BLOCKED);return true;
        }
        navigationStage=1;resetNavigationRecovery();navigationRetries=1;
        navigationRequestedAt=SystemClock.elapsedRealtime();clearGeometryObservation();
        note(AssistFeedback.Step.MANAGER_GEOMETRY_REQUESTED);
        // No physical tap, no hidden editable/action replay, no Save/Submit.
        if(!target.performAction(AccessibilityNodeInfo.ACTION_CLICK))note(AssistFeedback.Step.MANAGER_GEOMETRY_REJECTED);
        return true;
    }
    // One optional, on-device, two-frame visual fallback; at most one fresh
    // restart on interrupted foreground proof, never a repeated gesture.
    // It only opens the unsaved New page; all later writes/ZIP actions still
    // require their independent semantic proofs. No screenshot or OCR text is
    // saved, logged, transmitted, or exposed to MainActivity.
    private static final class VisualScope {
        final int window,pack;
        final String address;
        final Rect bounds,viewport;
        final long deadline;
        VisualManagerProof.Evidence first,second;
        long firstAt,secondAt;
        VisualScope(int window,int pack,String address,Rect bounds,Rect viewport,long deadline){
            this.window=window;this.pack=pack;this.address=address;this.bounds=new Rect(bounds);
            this.viewport=new Rect(viewport);this.deadline=deadline;
        }
    }
    private VisualScope visualScope;
    private boolean visualAttempted,visualInFlight;
    private int visualAttempts,visualRetryWindow=-1;
    private String visualRetryAddress;
    private void visualGate(AssistFeedback.VisualGate gate){
        feedback.visualGate(gate,visualAttempts,SystemClock.elapsedRealtime());
    }
    private void clearVisualScope(){visualScope=null;visualInFlight=false;}
    private boolean visualEligible(int pack){
        SaleCheckpoint state=new SaleCheckpoint(this);
        return connected&&pending==pack&&VisualManagerProof.eligible(smart,verifyOnly,pack,navigationStage,stage,
            fillRequestedMask,state.uncertain(pack)||state.observed(pack),approved(this,pack),batchNeedsManager,
            SystemClock.elapsedRealtime(),expires);
    }
    private boolean visualLive(VisualScope scope){
        return visualScope==scope&&visualEligible(scope.pack)&&SystemClock.elapsedRealtime()<scope.deadline;
    }
    private boolean visualReadyForTls(String address,int window,int pack,long now){
        VisualScope s=visualScope;
        return s!=null&&s.second!=null&&s.window==window&&s.pack==pack&&s.address.equals(address)
            &&visualLive(s)&&VisualManagerProof.stable(s.first,s.second,s.firstAt,s.secondAt,now,expires);
    }
    private void visualFailed(){
        clearVisualScope();visualGate(AssistFeedback.VisualGate.REJECTED);note(AssistFeedback.Step.VISUAL_BLOCKED);
    }
    private void visualInterrupted(VisualScope scope){
        if(visualScope!=scope||scope==null)return;
        long now=SystemClock.elapsedRealtime();
        if(!VisualManagerProof.retryInterrupted(visualLive(scope),scope.pack==pending,visualAttempts,now,expires)){
            visualFailed();return;
        }
        // No old image, bounds, evidence or gesture survives this transition.
        // Restart requires the same official address/window and ALL ordinary
        // preflight checks, with fresh frames, under the original expiry.
        visualRetryWindow=scope.window;visualRetryAddress=scope.address;
        clearVisualScope();visualAttempted=false;
        visualGate(AssistFeedback.VisualGate.INTERRUPTED);
        note(AssistFeedback.Step.VISUAL_RETRY_WAIT);
    }
    private boolean visualFrameReady(VisualScope scope){
        if(visualScope!=scope)return false;
        if(!visualLive(scope)){visualFailed();return false;}
        if(!visualStillForeground(scope)){visualInterrupted(scope);return false;}
        return true;
    }
    /** A fresh native URL, unique foreground app, exact default-display window,
     * and absence of overlays intersecting the document. Never use a global
     * screen capture or a background window. The original ordinary scan
     * provides TLS and unique document proof, and repeats it before the tap. */
    private Rect visualWindow(int id,String address,Rect viewport){
        if(Build.VERSION.SDK_INT<34||!VisualManagerProof.managerAddress(address)||viewport.isEmpty())return null;
        List<AccessibilityWindowInfo> windows=getWindows();
        if(windows==null)return null;
        AccessibilityNodeInfo root=null;
        List<AccessibilityNodeInfo> bars=null;
        try{
            AccessibilityWindowInfo own=null;
            for(AccessibilityWindowInfo w:windows)if(w!=null&&w.getId()==id){
                if(own!=null)return null;own=w;
            }
            if(own==null||own.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION
                ||own.getDisplayId()!=android.view.Display.DEFAULT_DISPLAY||!own.isActive()||!own.isFocused())return null;
            Rect bounds=new Rect();own.getBoundsInScreen(bounds);
            if(!bounds.contains(viewport)||viewport.width()<320||viewport.height()<300
                ||(long)bounds.width()*bounds.height()>4000000L)return null;
            Region ownRegion=new Region();own.getRegionInScreen(ownRegion);
            Region absent=new Region(viewport);absent.op(ownRegion,Region.Op.DIFFERENCE);
            if(!absent.isEmpty())return null;
            for(AccessibilityWindowInfo w:windows)if(w!=null&&w.getId()!=id&&w.getDisplayId()==own.getDisplayId()){
                if(w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION&&(w.isActive()||w.isFocused()))return null;
                if(w.getLayer()>=own.getLayer()){
                    Region overlap=new Region();w.getRegionInScreen(overlap);
                    if(overlap.op(viewport,Region.Op.INTERSECT))return null;
                }
            }
            root=getRootInActiveWindow();
            if(root==null||root.getWindowId()!=id||!FormAssistPolicy.CHROME.equals(value(root.getPackageName())))return null;
            bars=root.findAccessibilityNodeInfosByViewId("com.android.chrome:id/url_bar");
            if(bars==null||bars.size()!=1)return null;
            AccessibilityNodeInfo bar=bars.get(0);
            if(!nativeChrome(bar)||bar.isFocused()||bar.getWindowId()!=id
                ||!address.equals(VisualManagerProof.nativeBarAddress(value(bar.getText()),value(bar.getContentDescription()))))return null;
            // Reject any native security warning on the fresh foreground, even
            // when the address text has not changed.
            for(String securityId:new String[]{"security_button","location_bar_status_icon","location_bar_status_icon_view",
                    "location_bar_status","location_bar_icon","location_bar_verbose_status"}){
                List<AccessibilityNodeInfo> security=root.findAccessibilityNodeInfosByViewId("com.android.chrome:id/"+securityId);
                if(security!=null)try{
                    for(AccessibilityNodeInfo n:security)if(nativeChrome(n)&&negativeTls(n))return null;
                }finally{for(AccessibilityNodeInfo n:security)n.recycle();}
            }
            return bounds;
        }catch(RuntimeException ignored){return null;}
        finally{
            if(bars!=null)for(AccessibilityNodeInfo bar:bars)bar.recycle();
            if(root!=null)root.recycle();
            for(AccessibilityWindowInfo w:windows)if(w!=null)w.recycle();
        }
    }
    private boolean visualStillForeground(VisualScope scope){
        if(!visualLive(scope))return false;
        Rect bounds=visualWindow(scope.window,scope.address,scope.viewport);
        return bounds!=null&&bounds.equals(scope.bounds);
    }
    private boolean recoverVisualManager(int total,int visible,int pack){
        if(Build.VERSION.SDK_INT<34){visualGate(AssistFeedback.VisualGate.API);return false;}
        if(!visualEligible(pack)||verifiedDocument==null){if(visualAttempts==0)visualGate(AssistFeedback.VisualGate.SCOPE);return false;}
        VisualManagerProof.AddressGate addressGate=VisualManagerProof.addressGate(verifiedAddress);
        if(addressGate!=VisualManagerProof.AddressGate.ALLOWED){
            switch(addressGate){
                case ORIGIN_ONLY:visualGate(AssistFeedback.VisualGate.ADDRESS_ORIGIN);break;
                case OTHER_PATH:visualGate(AssistFeedback.VisualGate.ADDRESS_PATH);break;
                case QUERY:visualGate(AssistFeedback.VisualGate.ADDRESS_QUERY);break;
                case FRAGMENT:visualGate(AssistFeedback.VisualGate.ADDRESS_FRAGMENT);break;
                default:visualGate(AssistFeedback.VisualGate.ADDRESS_UNTRUSTED);break;
            }
            return false;
        }
        if(!FormAssistPolicy.sparseCacheEvidence(total,visible,false,false,false)){visualGate(AssistFeedback.VisualGate.NOT_SPARSE);return false;}
        int window=verifiedDocument.getWindowId();Rect viewport=new Rect();verifiedDocument.getBoundsInScreen(viewport);
        long now=SystemClock.elapsedRealtime();
        if(visualScope!=null&&visualScope.second!=null){
            VisualScope s=visualScope;
            if(!visualFrameReady(s))return false;
            boolean stable=visualReadyForTls(verifiedAddress,window,pack,now)&&viewport.equals(s.viewport);
            if(!stable){visualFailed();return false;}
            int x=viewport.left+(s.second.l+s.second.r)/2,y=viewport.top+(s.second.t+s.second.b)/2;
            if(!viewport.contains(x,y)){visualFailed();return false;}
            // Consume both proofs before a single point derived from OCR.
            // The original consent and independently re-proven TLS are still
            // required; no semantic fallback may replay this gesture.
            clearVisualScope();navigationStage=1;resetNavigationRecovery();navigationRetries=1;
            navigationRequestedAt=SystemClock.elapsedRealtime();
            Path p=new Path();p.moveTo(x,y);
            visualGate(AssistFeedback.VisualGate.DISPATCHED);
            note(AssistFeedback.Step.VISUAL_NEW_REQUESTED);
            boolean requested=dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p,0,65)).build(),null,null);
            if(!requested)note(AssistFeedback.Step.VISUAL_BLOCKED);
            return true;
        }
        if(visualAttempted||visualAttempts>=2){visualGate(AssistFeedback.VisualGate.EXHAUSTED);return false;}
        if(visualRetryAddress!=null&&(!visualRetryAddress.equals(verifiedAddress)||visualRetryWindow!=window)){
            visualGate(AssistFeedback.VisualGate.RETRY_SCOPE);return false;
        }
        Rect bounds=visualWindow(window,verifiedAddress,viewport);
        if(bounds==null){visualGate(AssistFeedback.VisualGate.WINDOW);return false;}
        visualAttempted=true;visualInFlight=true;visualAttempts++;
        visualGate(AssistFeedback.VisualGate.CAPTURE);
        VisualScope scope=new VisualScope(window,pack,verifiedAddress,bounds,viewport,Math.min(expires,now+26000));
        visualScope=scope;
        note(AssistFeedback.Step.VISUAL_WAIT);
        captureVisualFrame(scope,false);
        scanHandler.postDelayed(()->{if(visualScope==scope&&visualInFlight){visualFailed();scheduleScan();}},26000);
        return true;
    }
    private void captureVisualFrame(VisualScope scope,boolean second){
        if(Build.VERSION.SDK_INT<34||!visualFrameReady(scope))return;
        try{
            takeScreenshotOfWindow(scope.window,getMainExecutor(),new TakeScreenshotCallback(){
                @Override public void onFailure(int errorCode){
                    if(visualScope==scope){if(visualFrameReady(scope))visualFailed();scheduleScan();}
                }
                @Override public void onSuccess(ScreenshotResult result){
                    HardwareBuffer buffer=result.getHardwareBuffer();
                    Bitmap wrapped=null,software=null,scaled=null;
                    TextRecognizer recognizer=null;boolean issued=false;
                    try{
                        if(!visualFrameReady(scope))return;
                        wrapped=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                        if(wrapped==null||wrapped.getWidth()!=scope.bounds.width()||wrapped.getHeight()!=scope.bounds.height())return;
                        int left=scope.viewport.left-scope.bounds.left,top=scope.viewport.top-scope.bounds.top;
                        int w=scope.viewport.width(),h=scope.viewport.height();
                        // Draw only the verified document into software memory.
                        int factor=(long)w*h*4<=8000000L?2:1;
                        scaled=Bitmap.createBitmap(w*factor,h*factor,Bitmap.Config.ARGB_8888);
                        software=wrapped.copy(Bitmap.Config.ARGB_8888,false);
                        if(software==null)return;
                        android.graphics.Canvas canvas=new android.graphics.Canvas(scaled);
                        canvas.drawBitmap(software,new Rect(left,top,left+w,top+h),new Rect(0,0,w*factor,h*factor),
                            new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
                        recognizer=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
                        final TextRecognizer client=recognizer;final Bitmap input=scaled;
                        client.process(InputImage.fromBitmap(input,0)).addOnCompleteListener(getMainExecutor(),task->{
                            try{
                                if(visualScope!=scope)return;
                                if(!visualFrameReady(scope))return;
                                if(!task.isSuccessful()){visualFailed();return;}
                                ArrayList<VisualManagerProof.Line> lines=new ArrayList<>();
                                Rect suspect=null;int suspects=0,exactNew=0;
                                for(Text.TextBlock block:task.getResult().getTextBlocks())for(Text.Line line:block.getLines()){
                                    appendVisualLine(lines,line.getText(),line.getBoundingBox(),factor);
                                    if(VisualManagerProof.suspiciousNewDuplicate(line.getText())){
                                        suspects++;suspect=line.getBoundingBox();
                                    }
                                    if(VisualManagerProof.newLabel(line.getText()))exactNew++;
                                    // Combined rows may contain individual exact action labels;
                                    // never duplicate a line already recognized as a token.
                                    if(!VisualManagerProof.actionToken(line.getText())&&!VisualManagerProof.suspiciousNewDuplicate(line.getText()))
                                        for(Text.Element element:line.getElements())if(VisualManagerProof.actionToken(element.getText())){
                                            appendVisualLine(lines,element.getText(),element.getBoundingBox(),factor);
                                            if(VisualManagerProof.newLabel(element.getText()))exactNew++;
                                        }
                                }
                                if(suspects>0){
                                    if(suspects!=1||exactNew!=0||suspect==null){visualFailed();return;}
                                    final Rect completeBox=new Rect(suspect);
                                    // An isolated second recognition of the WHOLE label is
                                    // mandatory. Duplicate-looking text alone grants nothing.
                                    VisualOcrRefinement.confirmNew(input,completeBox).addOnCompleteListener(getMainExecutor(),refined->{
                                        try{
                                            if(visualScope!=scope)return;
                                            if(!visualFrameReady(scope))return;
                                            if(!refined.isSuccessful()||!Boolean.TRUE.equals(refined.getResult())){
                                                visualFailed();return;
                                            }
                                            for(int i=lines.size()-1;i>=0;i--)
                                                if(VisualManagerProof.suspiciousNewDuplicate(lines.get(i).text))lines.remove(i);
                                            appendVisualLine(lines,"新增",completeBox,factor);
                                            finishVisualEvidence(scope,second,lines,w,h);
                                        }catch(RuntimeException ignored){if(visualScope==scope)visualFailed();}
                                        finally{if((visualScope==scope&&!visualInFlight)||visualScope==null)scheduleScan();}
                                    });
                                }else finishVisualEvidence(scope,second,lines,w,h);
                            }catch(RuntimeException ignored){if(visualScope==scope)visualFailed();}
                            finally{input.recycle();client.close();if((visualScope==scope&&!visualInFlight)||visualScope==null)scheduleScan();}
                        });
                        issued=true;
                    }catch(RuntimeException ignored){}
                    finally{
                        if(software!=null)software.recycle();
                        if(wrapped!=null)wrapped.recycle();
                        buffer.close();
                        if(!issued){
                            if(scaled!=null)scaled.recycle();
                            if(recognizer!=null)recognizer.close();
                            if(visualScope==scope){visualFailed();scheduleScan();}
                        }
                    }
                }
            });
        }catch(RuntimeException ignored){if(visualScope==scope){visualFailed();scheduleScan();}}
    }
    private void finishVisualEvidence(VisualScope scope,boolean second,List<VisualManagerProof.Line> lines,int w,int h){
        VisualManagerProof.Evidence evidence=VisualManagerProof.classify(lines,w,h);
        long now=SystemClock.elapsedRealtime();
        feedback.visualProbe(evidence.headings,evidence.old,evidence.adds,evidence.previews,
            evidence.pages,evidence.footers,evidence.conflicts,second?2:1,evidence.valid,now);
        if(!evidence.valid){visualFailed();return;}
        if(!second){scope.first=evidence;scope.firstAt=now;
            scanHandler.postDelayed(()->captureVisualFrame(scope,true),900);
        }else{
            scope.second=evidence;scope.secondAt=now;visualInFlight=false;
            if(!VisualManagerProof.stable(scope.first,evidence,scope.firstAt,now,now,expires))visualFailed();
            else {visualGate(AssistFeedback.VisualGate.PROVED);note(AssistFeedback.Step.VISUAL_PROVED);}
        }
    }
    private static void appendVisualLine(List<VisualManagerProof.Line> lines,String text,Rect box,int scale){
        if(box!=null&&lines.size()<=800)
            lines.add(new VisualManagerProof.Line(text,box.left/scale,box.top/scale,
                (box.right+scale-1)/scale,(box.bottom+scale-1)/scale));
    }
    private boolean navigate(List<AccessibilityNodeInfo> nodes,int pack){
        // This is a deny-only guard for the initial/uncertain manager entry.
        // Include under-reported structural nodes within the trusted document;
        // no positive action proof is inferred from a fragmented title.
        for(AccessibilityNodeInfo n:nodes){
            if(n.isPassword()||n.isEditable())continue;
            if(FormAssistPolicy.existingSeriesBlocksSmartEntry(pack,navigationStage,stage,false,false,
                    value(n.getText()),value(n.getContentDescription()))){
                finish(AssistFeedback.Step.EXISTING_DRAFT);return true;
            }
        }
        boolean managerLabel=hasReadableLabel(nodes,"項目管理","Manage Items");
        int managerTitles=unlinkedPageTitles(nodes,"項目管理","Manage Items");
        boolean traffic=false,military=false,search=false,filterSticker=false,filterEmoji=false,filterTheme=false;
        int visibleNodes=0,previewLabels=0;
        for(AccessibilityNodeInfo n:nodes)if(readable(n)){
            visibleNodes++;
            if(readLabel(n,"預覽","Preview"))previewLabels++;
            for(String label:new String[]{value(n.getText()),value(n.getContentDescription()),Build.VERSION.SDK_INT>=26?value(n.getHintText()):""}){
                traffic|=FormAssistPolicy.knownTraffic(label);military|=FormAssistPolicy.knownMilitary(label);
                search|=FormAssistPolicy.actionLabel(label,"搜尋","Search");
                filterSticker|=FormAssistPolicy.actionLabel(label,"貼圖","Stickers");
                filterEmoji|=FormAssistPolicy.actionLabel(label,"表情貼","Emoji");
                filterTheme|=FormAssistPolicy.actionLabel(label,"主題","Themes");
            }
        }
        List<AccessibilityNodeInfo> newActions=chromeActions(nodes,"新增","New");
        AccessibilityNodeInfo chooser=resolveTypeChooser(nodes);
        // Some Chrome versions flatten the heading and action group into separate
        // branches. Only a unique non-action page title, absence of the actual
        // management title, three distinct exact web actions and no edit fields
        // may independently identify this standalone chooser.
        AccessibilityNodeInfo flatSticker=uniqueChromeAction(nodes,"貼圖","Stickers");
        AccessibilityNodeInfo flatEmoji=uniqueChromeAction(nodes,"表情貼","Emoji");
        AccessibilityNodeInfo flatTheme=uniqueChromeAction(nodes,"主題","Themes");
        boolean three=flatSticker!=null&&flatEmoji!=null&&flatTheme!=null
            &&!flatSticker.equals(flatEmoji)&&!flatSticker.equals(flatTheme)&&!flatEmoji.equals(flatTheme);
        boolean editable=false;
        for(AccessibilityNodeInfo n:nodes)if(visible(n)&&n.isEditable()){editable=true;break;}
        int chooserTitles=unlinkedPageTitles(nodes,"新增","New")+unlinkedPageTitles(nodes,"選擇商品類型","Select item type");
        boolean standalone=FormAssistPolicy.standaloneChooser(navigationStage,chooserTitles,
            managerTitles,three,editable);
        if(standalone)chooser=flatSticker;
        boolean actualChooser=chooser!=null;
        boolean type=actualChooser||hasReadableLabel(nodes,"選擇商品類型","Select item type");
        boolean managerBody=FormAssistPolicy.managerSurface(managerTitles,managerLabel,traffic,military,
            filterSticker&&filterEmoji&&filterTheme,search,type,false);
        boolean manager=managerBody;
        boolean existing=hasReadableLabel(nodes,FormAssistPolicy.TITLES[pack],FormAssistPolicy.SERIES[pack]);
        int pageMarkers=detailMarkers(nodes);
        feedback.pageProbe(nodes.size(),visibleNodes,managerLabel,managerTitles,traffic,military,newActions.size(),chooserTitles,pageMarkers,SystemClock.elapsedRealtime());
        if(postTypeReadGate(pack,managerBody,type,existing,pageMarkers|structuralDetailsMarkers(nodes))){
            feedback.clearFormProbe(SystemClock.elapsedRealtime());
            postTypeStructuralDetails(nodes,pack,pageMarkers,true);
            // A populated-looking tree can still be stale. Reuse the two
            // existing form-cache strategies under the same pack/URL/window,
            // never retry New/Sticker or broaden action authority.
            if(!recoverFormCache(pack)&&!recoverFormReadback(pack,true)&&!requestExpandedTree()&&!recoverUnknownTree(pack))
                note(AssistFeedback.Step.DETAILS_WAIT);
            return true;
        }
        if(!managerBody&&!type&&!existing&&recoverManagerGeometry(nodes,pack,visibleNodes))return true;
        if(!managerBody&&!type&&!existing&&newActions.isEmpty()&&!editable&&detailMarkers(nodes)==0
                &&recoverVisualManager(nodes.size(),visibleNodes,pack))return true;
        if(recoverSparseCache(nodes,pack,visibleNodes,managerBody,type,existing))return true;
        if((batchNeedsManager&&!managerBody)||(FormAssistPolicy.directManagerWait(directManagerRequested,navigationStage)&&(!managerBody||type))){
            if(!requestExpandedTree()&&!recoverUnknownTree(pack))
                note(batchNeedsManager?AssistFeedback.Step.BATCH_NEXT:AssistFeedback.Step.DIRECT_MANAGER_WAIT);
            return true;
        }
        // Without materialized items, "not found" is not evidence that the
        // target does not exist. Block both initial New and its fallback.
        if(managerBody&&!type&&!existing&&(navigationStage==0||navigationStage==1)){
            int evidence=FormAssistPolicy.managerListEvidence(traffic,military,previewLabels);
            // Older products can move below the visible list after a batch
            // item completes. The exact independently observed preceding card
            // is also known list evidence, but never a stale checkpoint alone.
            if(evidence==0&&batchNeedsManager&&FormAssistPolicy.validPack(lastBatchReviewed)){
                SaleCheckpoint checkpoint=new SaleCheckpoint(this);
                boolean priorCard=checkpoint.observed(lastBatchReviewed)&&reviewObserved(nodes,lastBatchReviewed);
                evidence=BatchSalePolicy.reviewedManagerEvidence(lastBatchReviewed,pack,managerTitles,previewLabels,priorCard);
            }
            if(!stableManagerList(pack,evidence)){
                clearNavigationObservation();
                if(evidence>0||(!requestExpandedTree()&&!recoverUnknownTree(pack)))note(AssistFeedback.Step.MANAGER_LOADING);
                return true;
            }
        }
        boolean chooserHeading=actualChooser;
        if(Build.VERSION.SDK_INT>=28&&type){
            int headings=0;
            for(AccessibilityNodeInfo n:nodes)if(n.isHeading()&&webScope(n)&&
                readLabel(n,"選擇商品類型","Select item type"))headings++;
            chooserHeading=chooserHeading||headings==1;
        }
        FormAssistPolicy.Navigation action=FormAssistPolicy.navigation(manager,type,existing,false,false,navigationStage,chooserHeading);
        if(standalone&&!existing&&(navigationStage==0||navigationStage==1))action=FormAssistPolicy.Navigation.STICKER_TYPE;
        // Independently verified standalone chooser, including a fresh arm
        // resuming on this screen. Use ONE guarded gesture as the type choice
        // instead of a semantic click followed by a delayed physical retry.
        if(action==FormAssistPolicy.Navigation.STICKER_TYPE&&standalone&&chooser!=null
                &&(navigationStage==0||navigationStage==1)){
            return navigateDirectChooser(chooser,nodes,pack,existing);
        }
        if(action==FormAssistPolicy.Navigation.EXISTING){
            // Existing draft content may have been uploaded elsewhere. An
            // ordinary smart arm never authorizes entering/editing that draft.
            // The owner can inspect the official manager without a write or
            // picker request. Never infer a review receipt from its presence.
            finish(AssistFeedback.Step.EXISTING_DRAFT);return true;
        }
        if(action==FormAssistPolicy.Navigation.WAIT){
            if(!manager&&!type&&!existing&&(requestExpandedTree()||recoverUnknownTree(pack)))return true;
            if(navigationStage>0){
                // A click being accepted by Android does not prove the page changed.
                // Confirm the exact prior page twice before one bounded navigation retry.
                AccessibilityNodeInfo again=navigationStage==1&&managerBody&&!type&&newActions.size()==1?newActions.get(0):
                    navigationStage==2&&standalone&&!managerBody?chooser:null;
                if(again!=null&&!existing&&stage==0){
                    long now=SystemClock.elapsedRealtime();
                    int window=again.getWindowId();
                    if(navigationConfirmedAt==0||navigationConfirmedWindow!=window){
                        navigationConfirmedAt=now;navigationConfirmedWindow=window;
                    }
                    if(FormAssistPolicy.navigationRetryAllowed(navigationStage,managerBody,standalone,existing,navigationRetries,
                            navigationRequestedAt,navigationConfirmedAt,now,expires)){
                        if(!approved(this,pack)){finish(AssistFeedback.Step.ZIP_EXPIRED);return true;}
                        if(navigationGuardUntil==0)navigationGuardUntil=Math.min(expires,now+12000);
                        if(now>=navigationGuardUntil){finish(navigationGuardFailure==null?AssistFeedback.Step.NAV_TAP_WINDOW:navigationGuardFailure);return true;}
                        navigationRetries++;clearNavigationObservation();
                        note(navigationStage==1?AssistFeedback.Step.NEW_RETRY:AssistFeedback.Step.TYPE_RETRY);
                        AssistFeedback.Step failure=navigationTap(again,nodes,pack,navigationStage,false);
                        if(failure==null){
                            navigationRequestedAt=SystemClock.elapsedRealtime();
                            navigationGuardUntil=0;navigationGuardFailure=null;
                        }else if(FormAssistPolicy.navigationProofRetryAllowed(
                            failure==AssistFeedback.Step.NAV_TAP_WINDOW||failure==AssistFeedback.Step.NAV_TAP_OVERLAP||failure==AssistFeedback.Step.NAV_TAP_STALE,
                            false,SystemClock.elapsedRealtime(),navigationGuardUntil,expires)){
                            // No gesture was dispatched. Only re-observe fresh evidence, not another click.
                            navigationRetries=0;navigationGuardFailure=failure;note(failure);
                        }else finish(failure);
                        return true;
                    }
                    if(navigationRetries>0){
                        if(now-navigationRequestedAt>=12000&&now-navigationConfirmedAt>=1500)
                            finish(navigationStage==1?AssistFeedback.Step.NEW_RETRY_EXHAUSTED:AssistFeedback.Step.TYPE_RETRY_EXHAUSTED);
                        else note(navigationStage==1?AssistFeedback.Step.NEW_TAP_REQUESTED:AssistFeedback.Step.TYPE_TAP_REQUESTED);
                    }else if(navigationGuardFailure!=null){
                        if(now>=navigationGuardUntil)finish(navigationGuardFailure);
                        else note(navigationGuardFailure);
                    }else note(navigationStage==1?AssistFeedback.Step.NEW_STILL_MANAGER:AssistFeedback.Step.TYPE_STILL_CHOOSER);
                }else{
                    clearNavigationObservation();
                    note(navigationStage==1?AssistFeedback.Step.CHOOSER_WAIT:
                        navigationStage==2?AssistFeedback.Step.DETAILS_WAIT:AssistFeedback.Step.NAV_WAIT);
                }
                return true;
            }
            return false;
        }
        // Exact unique action; a single labelled web control may wrap a text child.
        AccessibilityNodeInfo target=action==FormAssistPolicy.Navigation.NEW
            ?(newActions.size()==1?newActions.get(0):null):(actualChooser?chooser:(chooserHeading?uniqueChromeAction(nodes,"貼圖","Stickers"):null));
        if(target==null){if(!requestExpandedTree())note(AssistFeedback.Step.NEW_BUTTON);return true;}
        if(!approved(this,pack)){finish(AssistFeedback.Step.ZIP_EXPIRED);return true;}
        if(SystemClock.elapsedRealtime()>=expires){finish(AssistFeedback.Step.EXPIRED);return true;}
        directChooserGuardUntil=0;clearDirectChooserObservation();
        navigationStage=action==FormAssistPolicy.Navigation.NEW?1:2;
        resetNavigationRecovery();navigationRequestedAt=SystemClock.elapsedRealtime();
        note(action==FormAssistPolicy.Navigation.NEW?AssistFeedback.Step.NEW_REQUESTED:AssistFeedback.Step.TYPE_REQUESTED);
        if(!target.performAction(AccessibilityNodeInfo.ACTION_CLICK)){
            // A false result is not proof that the page remained unchanged.
            // Keep the pending navigation phase; never repeat the semantic click.
            // A later fresh snapshot may observe the destination, or use the
            // existing one-shot guarded fallback on the same proven prior page.
            SaleCheckpoint state=new SaleCheckpoint(this);
            if(FormAssistPolicy.rejectedNavigationMayObserve(action,smart,verifyOnly,stage,fillRequestedMask,
                    state.uncertain(pack)||state.observed(pack),SystemClock.elapsedRealtime(),expires))
                note(AssistFeedback.Step.NAV_ACTION_REJECTED);
            else finish(AssistFeedback.Step.ACTION_FAILED);
        }
        return true;
    }
    /** A standalone type screen with three exact options and one unlinked
     * page heading has already been independently identified by navigate().
     * Observe it again in the same Chrome window/phase before using one
     * point-proven gesture. Retry only reading/proving, never a dispatched tap. */
    private boolean navigateDirectChooser(AccessibilityNodeInfo target,List<AccessibilityNodeInfo> nodes,int pack,boolean existing){
        long now=SystemClock.elapsedRealtime();
        SaleCheckpoint checkpoint=new SaleCheckpoint(this);
        if(!FormAssistPolicy.directChooserEligible(true,existing,smart,verifyOnly,navigationStage,stage,fillRequestedMask,
                navigationRetries,batchNeedsManager,checkpoint.uncertain(pack)||checkpoint.observed(pack),approved(this,pack),now,expires)){
            note(AssistFeedback.Step.CHOOSER_DIRECT_WAIT);return true;
        }
        int window=target.getWindowId(),phase=navigationStage;
        if(window<0){note(AssistFeedback.Step.CHOOSER_DIRECT_WAIT);return true;}
        directChooserSeenThisScan=true;
        if(directChooserGuardUntil!=0&&now>=directChooserGuardUntil){finish(AssistFeedback.Step.CHOOSER_PROOF_TIMEOUT);return true;}
        boolean same=directChooserWindow==window&&directChooserPhase==phase;
        if(!same){directChooserWindow=window;directChooserPhase=phase;directChooserSince=now;}
        if(!FormAssistPolicy.directChooserStable(same,directChooserSince,now,expires)){
            note(AssistFeedback.Step.CHOOSER_DIRECT_WAIT);return true;
        }
        if(directChooserGuardUntil==0)directChooserGuardUntil=Math.min(expires,now+20000);
        if(now>=directChooserGuardUntil){finish(AssistFeedback.Step.CHOOSER_PROOF_TIMEOUT);return true;}
        AssistFeedback.Step failure=navigationTap(target,nodes,pack,2,true);
        if(failure==null){directChooserGuardUntil=0;clearDirectChooserObservation();return true;}
        // navigationTap consumes the phase before dispatching. Even if Android
        // rejects a dispatch, never send a second gesture for this choice.
        boolean dispatched=navigationStage==2;
        if(FormAssistPolicy.navigationProofRetryAllowed(
                failure==AssistFeedback.Step.NAV_TAP_WINDOW||failure==AssistFeedback.Step.NAV_TAP_OVERLAP||failure==AssistFeedback.Step.NAV_TAP_STALE,
                dispatched,SystemClock.elapsedRealtime(),directChooserGuardUntil,expires)){
            clearDirectChooserObservation();note(failure);
        }else finish(failure);
        return true;
    }
    /** One bounded fallback for a semantic navigation request that did not
     * leave the same independently verified page. Never tap a fixed coordinate:
     * derive a point only from the live, exact, unique web control and its label.
     * A touched point must be unobscured inside the foreground Chrome document.
     * No fallback is available for edit, form input, upload, picker or submission. */
    private AssistFeedback.Step navigationTap(AccessibilityNodeInfo target,List<AccessibilityNodeInfo> nodes,int pack,int nav,boolean directChooser){
        int fromPhase=navigationStage;
        if(Build.VERSION.SDK_INT<24||stage!=0||!smart||verifyOnly||pending!=pack||fillRequestedMask!=0
            ||!FormAssistPolicy.navigationTapPhase(nav,fromPhase,navigationRetries,directChooser)||SystemClock.elapsedRealtime()>=expires
            ||!webScope(target)||!visible(target)||target.isEditable()||!target.isClickable()
            ||(target.getActions()&AccessibilityNodeInfo.ACTION_CLICK)==0||verifiedDocument==null)return AssistFeedback.Step.NAV_TAP_BLOCKED;
        AccessibilityServiceInfo info=getServiceInfo();
        if(info==null||(info.getCapabilities()&AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES)==0)return AssistFeedback.Step.NAV_TAP_CAPABILITY;
        String a=nav==1?"新增":"貼圖",b=nav==1?"New":"Stickers";
        Rect targetBounds=new Rect(),documentBounds=new Rect();
        target.getBoundsInScreen(targetBounds);verifiedDocument.getBoundsInScreen(documentBounds);
        if(targetBounds.isEmpty()||documentBounds.isEmpty()||!documentBounds.contains(targetBounds)
            ||targetBounds.equals(documentBounds))return AssistFeedback.Step.NAV_TAP_BOUNDS;
        AccessibilityNodeInfo label=null;
        int conflicting=0,subtreeCount=0;
        for(AccessibilityNodeInfo n:nodes)if(snapshotWithin(n,target)){
            if(++subtreeCount>8||n.isEditable()||n.isPassword())return AssistFeedback.Step.NAV_TAP_AMBIGUOUS;
            if(!n.equals(target)&&(n.isClickable()||(n.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0))return AssistFeedback.Step.NAV_TAP_AMBIGUOUS;
            for(String t:new String[]{value(n.getText()),value(n.getContentDescription())})
                if(!FormAssistPolicy.actionLabel(t,a,b)&&!FormAssistPolicy.actionDecoration(t,a,b))conflicting++;
            if(readLabel(n,a,b)&&(label==null||n.equals(target)))label=n;
        }
        if(label==null||conflicting!=0)return AssistFeedback.Step.NAV_TAP_AMBIGUOUS;
        Rect labelBounds=new Rect();label.getBoundsInScreen(labelBounds);
        if(labelBounds.isEmpty()||!targetBounds.contains(labelBounds))return AssistFeedback.Step.NAV_TAP_BOUNDS;
        int x=labelBounds.centerX(),y=labelBounds.centerY();
        if(!targetBounds.contains(x,y)||!documentBounds.contains(x,y))return AssistFeedback.Step.NAV_TAP_BOUNDS;
        // Reject competing enabled web/native actions or editable controls at the
        // actual point, even if their labels do not match the desired action.
        int competing=0;
        for(AccessibilityNodeInfo n:scanParents.keySet())if(!n.equals(target)&&visible(n)&&
            (n.isClickable()||n.isEditable()||(n.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0)){
            Rect bounds=new Rect();n.getBoundsInScreen(bounds);
            if(bounds.contains(x,y))competing++;
        }
        AssistFeedback.Step windowFailure=proveTapWindow(target.getWindowId(),x,y,competing,nav,subtreeCount,conflicting);
        if(windowFailure!=null)return windowFailure;
        // Check refreshed identities and geometry before dispatch; never reuse the
        // previous scan's coordinates or perform an unverified retry.
        if(!target.refresh()||!visible(target)||target.isEditable()||!target.isClickable()||
            (target.getActions()&AccessibilityNodeInfo.ACTION_CLICK)==0)return AssistFeedback.Step.NAV_TAP_STALE;
        Rect refreshed=new Rect();target.getBoundsInScreen(refreshed);
        if(!targetBounds.equals(refreshed)||(!label.equals(target)&&!label.refresh())||!readLabel(label,a,b))return AssistFeedback.Step.NAV_TAP_STALE;
        label.getBoundsInScreen(refreshed);
        if(!labelBounds.equals(refreshed)||!approved(this,pack)||pending!=pack||navigationStage!=fromPhase
            ||SystemClock.elapsedRealtime()>=expires)return AssistFeedback.Step.NAV_TAP_STALE;
        // Re-prove the exact same foreground and touchable point after refreshing
        // the control. The live active root must still be the original Chrome window.
        windowFailure=proveTapWindow(target.getWindowId(),x,y,competing,nav,subtreeCount,conflicting);
        if(windowFailure!=null)return windowFailure;
        SaleCheckpoint checkpoint=new SaleCheckpoint(this);
        if(!approved(this,pack)||pending!=pack||navigationStage!=fromPhase
            ||!FormAssistPolicy.navigationTapPhase(nav,fromPhase,navigationRetries,directChooser)
            ||checkpoint.uncertain(pack)||checkpoint.observed(pack)||fillRequestedMask!=0||SystemClock.elapsedRealtime()>=expires)
            return AssistFeedback.Step.NAV_TAP_STALE;
        // The sole touch is a short tap on the proven label. Completion is merely
        // dispatch evidence; subsequent scans must independently prove the next page.
        Path path=new Path();path.moveTo(x,y);
        GestureDescription gesture=new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path,0,65)).build();
        if(directChooser){
            // Consume BEFORE the only gesture, just as the semantic path does.
            navigationStage=2;resetNavigationRecovery();navigationRetries=1;
            navigationRequestedAt=SystemClock.elapsedRealtime();
            note(AssistFeedback.Step.CHOOSER_DIRECT_REQUESTED);
        }else note(nav==1?AssistFeedback.Step.NEW_TAP_REQUESTED:AssistFeedback.Step.TYPE_TAP_REQUESTED);
        return dispatchGesture(gesture,null,null)?null:AssistFeedback.Step.NAV_TAP_BLOCKED;
    }
    /** Android exposes active (touch or input focus) and input-focused window state
     * separately. Prove the same Chrome root, unique target application window,
     * no other active/focused application on its display and the exact touchable
     * point. Non-overlapping system windows cannot invalidate the Chrome proof.
     * No window title, bounds or private contents are retained in diagnostics. */
    private AssistFeedback.Step proveTapWindow(int id,int x,int y,int competing,int nav,int subtreeCount,int conflicting){
        return proveTapWindow(id,x,y,competing,nav,subtreeCount,conflicting,false);
    }
    private AssistFeedback.Step proveTapWindow(int id,int x,int y,int competing,int nav,int subtreeCount,int conflicting,boolean nativeForm){
        List<AccessibilityWindowInfo> windows=getWindows();
        if(windows==null){feedback.windowProbe(0,0,false,false,false,false,false,false,0,0,competing,nav,subtreeCount,conflicting,false,SystemClock.elapsedRealtime());return AssistFeedback.Step.NAV_TAP_WINDOW;}
        int matches=0,otherApps=0,overlays=0;
        boolean app=false,display=false,active=false,focused=false,rootMatches=false,point=false;
        AccessibilityWindowInfo own=null;
        try{
            for(AccessibilityWindowInfo w:windows)if(w!=null&&w.getId()==id){matches++;own=w;}
            if(matches==1&&own!=null){
                app=own.getType()==AccessibilityWindowInfo.TYPE_APPLICATION;
                display=Build.VERSION.SDK_INT<30||own.getDisplayId()==android.view.Display.DEFAULT_DISPLAY;
                active=own.isActive();focused=own.isFocused();
                point=touchablePoint(own,x,y);
                // A root with the matching window id and Chrome identity is required
                // even if WindowInfo flags disagree during an Android transition.
                AccessibilityNodeInfo root=nativeForm&&verifiedDocument!=null&&verifiedDocument.getWindowId()==id
                    ?currentNativeRootAt(x,y,Math.min(expires,SystemClock.elapsedRealtime()+4500)):getRootInActiveWindow();
                // Never override an explicit foreign root. The stronger scoped
                // native form route owns its own fallback and negative proofs.
                if(root==null&&!nativeForm&&active&&focused)root=recoverForegroundRoot(FormAssistPolicy.CHROME,false);
                try{
                    rootMatches=root!=null&&root.getWindowId()==id
                        &&FormAssistPolicy.CHROME.equals(value(root.getPackageName()));
                }finally{if(root!=null)root.recycle();}
                for(AccessibilityWindowInfo w:windows)if(w!=null&&w.getId()!=id
                    &&(Build.VERSION.SDK_INT<30||w.getDisplayId()==own.getDisplayId())){
                    if(w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION&&(w.isActive()||w.isFocused()))otherApps++;
                    if(w.getLayer()>=own.getLayer()&&touchablePoint(w,x,y))overlays++;
                }
            }
            boolean allowed=FormAssistPolicy.navigationWindowAllowed(nav,matches,app,display,active,focused,rootMatches,point,
                otherApps,competing,overlays,subtreeCount,conflicting);
            feedback.windowProbe(windows.size(),matches,app,display,active,focused,rootMatches,point,
                otherApps,overlays,competing,nav,subtreeCount,conflicting,allowed,SystemClock.elapsedRealtime());
            if(!allowed)
                return competing>0||overlays>0?AssistFeedback.Step.NAV_TAP_OVERLAP:AssistFeedback.Step.NAV_TAP_WINDOW;
            return null;
        }finally{for(AccessibilityWindowInfo w:windows)if(w!=null)w.recycle();}
    }
    private static boolean touchablePoint(AccessibilityWindowInfo window,int x,int y){
        if(Build.VERSION.SDK_INT>=30){
            Region region=new Region();window.getRegionInScreen(region);return region.contains(x,y);
        }
        Rect bounds=new Rect();window.getBoundsInScreen(bounds);return bounds.contains(x,y);
    }
    /** Non-action title in the verified page snapshot, never a clickable sidebar link. */
    private int unlinkedPageTitles(List<AccessibilityNodeInfo> nodes,String a,String b){
        int count=0;
        for(AccessibilityNodeInfo n:nodes)if(readLabel(n,a,b)){
            boolean clean=true,document=false;
            AccessibilityNodeInfo cursor=n;
            for(int depth=0;cursor!=null&&depth<=FormAssistPolicy.MAX_DEPTH;depth++,cursor=scanParents.get(cursor)){
                if(chromeDocument(cursor)){document=true;break;}
                if(cursor.isClickable()||cursor.isEditable()||(cursor.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0){clean=false;break;}
            }
            if(clean&&document)count++;
        }
        return count;
    }
    /** The real chooser has a non-action 新增 heading and three sibling choices.
     * It is distinguishable from the management filter only inside a small complete scope.
     * Require stage 1 (we already requested New), unique web actions, no other actions,
     * and an unlinked title; never click the sidebar or infer a chooser by coordinates. */
    private AccessibilityNodeInfo resolveTypeChooser(List<AccessibilityNodeInfo> nodes){
        if(navigationStage!=1)return null;
        AccessibilityNodeInfo result=null;
        for(AccessibilityNodeInfo stickers:chromeActions(nodes,"貼圖","Stickers")){
            AccessibilityNodeInfo scope=stickers.getParent();
            try{
                for(int depth=0;scope!=null&&depth<5;depth++){
                    ArrayList<AccessibilityNodeInfo> local=new ArrayList<>();
                    try{
                        if(!collectCard(AccessibilityNodeInfo.obtain(scope),local,0))break;
                        AccessibilityNodeInfo localSticker=uniqueChromeAction(local,"貼圖","Stickers");
                        AccessibilityNodeInfo emoji=uniqueChromeAction(local,"表情貼","Emoji");
                        AccessibilityNodeInfo themes=uniqueChromeAction(local,"主題","Themes");
                        if(localSticker!=null&&localSticker.equals(stickers)&&emoji!=null&&themes!=null
                            &&!stickers.equals(emoji)&&!stickers.equals(themes)&&!emoji.equals(themes)){
                            int titles=0,otherActions=0;
                            for(AccessibilityNodeInfo n:local)if(visible(n)){
                                if(readLabel(n,"新增","New")&&unlinkedTitle(n,scope))titles++;
                                if((n.isClickable()||(n.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0||n.isEditable())
                                    &&!n.equals(stickers)&&!n.equals(emoji)&&!n.equals(themes))otherActions++;
                            }
                            if(FormAssistPolicy.actualChooserAllowed(navigationStage,true,titles,otherActions)){
                                if(result!=null&&!result.equals(stickers))return null;
                                result=stickers;break;
                            }
                            if(titles>1||otherActions>0)break;
                        }
                    }finally{for(AccessibilityNodeInfo n:local)n.recycle();}
                    AccessibilityNodeInfo parent=scope.getParent();scope.recycle();scope=parent;
                }
            }finally{if(scope!=null)scope.recycle();}
        }
        return result;
    }
    private static boolean unlinkedTitle(AccessibilityNodeInfo node,AccessibilityNodeInfo scope){
        if(!inWebTree(node))return false;
        AccessibilityNodeInfo cursor=AccessibilityNodeInfo.obtain(node);
        try{
            for(int depth=0;cursor!=null&&depth<=6;depth++){
                if(cursor.isClickable()||cursor.isEditable()||(cursor.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0)return false;
                if(cursor.equals(scope))return true;
                AccessibilityNodeInfo parent=cursor.getParent();cursor.recycle();cursor=parent;
            }
            return false;
        }finally{if(cursor!=null)cursor.recycle();}
    }
    /** Match a single title and a unique Edit action inside its own small card.
     * Never pick an Edit button from the management page globally. */
    private AccessibilityNodeInfo uniqueDraftEdit(List<AccessibilityNodeInfo> nodes,int pack){
        AccessibilityNodeInfo title=null;
        for(AccessibilityNodeInfo n:nodes)if(readLabel(n,FormAssistPolicy.TITLES[pack],FormAssistPolicy.TITLES[pack])){
            if(title!=null)return null;
            title=n;
        }
        if(title==null)return null;
        AccessibilityNodeInfo scope=scanParents.get(title);
        for(int level=0;scope!=null&&level<3;level++,scope=scanParents.get(scope)){
            List<AccessibilityNodeInfo> local=snapshotCard(scope,title);
            if(local==null)return null;
            List<AccessibilityNodeInfo> editActions=chromeActions(local,"編輯","Edit");
            int titles=0,editing=0,edits=editActions.size();
            boolean other=false;
            AccessibilityNodeInfo target=edits==1?editActions.get(0):null;
            for(AccessibilityNodeInfo n:local){
                if(readLabel(n,FormAssistPolicy.TITLES[pack],FormAssistPolicy.TITLES[pack]))titles++;
                if(readLabel(n,"編輯中","Editing"))editing++;
                if(otherCardSeries(n,pack))other=true;
            }
            if(FormAssistPolicy.draftCardAllowed(titles,editing,edits,other)&&target!=null)
                return AccessibilityNodeInfo.obtain(target);
            if(other||titles>1||editing>1||edits>1)return null;
        }
        return null;
    }

    /** Borrow the original nodes; the outer scan owns and recycles them.
     * Reject any out-of-document, mixed-window, editable or password card. */
    private List<AccessibilityNodeInfo> snapshotCard(AccessibilityNodeInfo scope,AccessibilityNodeInfo title){
        List<AccessibilityNodeInfo> local=VerifiedCardScope.select(scanParents,verifiedDocument,scope,title);
        if(local==null)return null;
        for(AccessibilityNodeInfo n:local)if(!webScope(n)
            ||!FormAssistPolicy.CHROME.equals(value(n.getPackageName()))
            ||n.getWindowId()!=title.getWindowId()||n.isEditable()||n.isPassword())return null;
        return local;
    }

    private static boolean otherCardSeries(AccessibilityNodeInfo n,int pack){
        if(!readable(n))return false;
        for(int i=0;i<FormAssistPolicy.TITLES.length;i++)
            if(i!=pack&&readLabel(n,FormAssistPolicy.TITLES[i],FormAssistPolicy.SERIES[i]))return true;
        for(String label:new String[]{value(n.getText()),value(n.getContentDescription())})
            if(FormAssistPolicy.knownTraffic(label)||FormAssistPolicy.knownMilitary(label))return true;
        return false;
    }

    private boolean collectCard(AccessibilityNodeInfo n,List<AccessibilityNodeInfo> out,int depth){
        if(n==null)return false;
        if(depth>6||out.size()>=48){n.recycle();return false;}
        out.add(n);
        for(int i=0;i<n.getChildCount();i++)if(!collectCard(n.getChild(i),out,depth+1))return false;
        return true;
    }
    private void reportTreeLimit(int nodes){
        if(treeLimitReason==0&&nodes>=captureNodeLimit)treeLimitReason=1;
        feedback.treeProbe(nodes,captureNodeLimit,treeLimitReason,cacheFreshThisScan,SystemClock.elapsedRealtime());
        note(AssistFeedback.Step.TREE_LIMIT);
    }
    private void collect(AccessibilityNodeInfo root,List<AccessibilityNodeInfo> out,int depth,AccessibilityNodeInfo parent){
        if(root==null)return;
        if(depth>FormAssistPolicy.MAX_DEPTH||out.size()>=captureNodeLimit
            ||(cacheFreshThisScan&&SystemClock.elapsedRealtime()>=cacheCaptureDeadline)){
            if(depth>FormAssistPolicy.MAX_DEPTH)treeLimitReason|=2;
            if(out.size()>=captureNodeLimit)treeLimitReason|=1;
            if(cacheFreshThisScan&&SystemClock.elapsedRealtime()>=cacheCaptureDeadline)treeLimitReason|=8;
            truncated=true;root.recycle();return;
        }
        out.add(root);scanParents.put(root,parent);
        for(int i=0;i<root.getChildCount();i++){
            if(out.size()>=captureNodeLimit||(cacheFreshThisScan&&SystemClock.elapsedRealtime()>=cacheCaptureDeadline)){
                if(out.size()>=captureNodeLimit)treeLimitReason|=1;
                else treeLimitReason|=8;
                truncated=true;break;
            }
            AccessibilityNodeInfo child=cacheDisabledThisScan&&Build.VERSION.SDK_INT>=33?root.getChild(i,0):root.getChild(i);
            if(child==null){truncated=true;treeLimitReason|=4;continue;}
            collect(child,out,depth+1,root);
        }
    }
    private static String value(CharSequence v){return v==null?"":v.toString();}
    private static boolean visible(AccessibilityNodeInfo n){return n.isVisibleToUser()&&n.isEnabled()&&!n.isPassword();}
    private static boolean nativeChrome(AccessibilityNodeInfo n){
        return visible(n)&&FormAssistPolicy.CHROME.equals(value(n.getPackageName()))&&!inWebTree(n);
    }
    private static boolean statusId(String id){
        return "com.android.chrome:id/security_button".equals(id)
            ||"com.android.chrome:id/location_bar_status_icon".equals(id)
            ||"com.android.chrome:id/location_bar_status_icon_view".equals(id)
            ||"com.android.chrome:id/location_bar_status".equals(id)
            ||"com.android.chrome:id/location_bar_icon".equals(id);
    }
    private static int nativeSecurityFlags(List<AccessibilityNodeInfo> nodes){
        int flags=0;
        for(AccessibilityNodeInfo n:nodes){
            String id=n.getViewIdResourceName();
            if(!statusId(id)&&!"com.android.chrome:id/location_bar_verbose_status".equals(id))continue;
            if(!nativeChrome(n))continue;
            if(positiveTls(n))flags|=1;
            if(negativeTls(n))flags|=2;
        }
        return flags;
    }
    private static boolean positiveTls(AccessibilityNodeInfo n){
        return FormAssistPolicy.secureLabel(value(n.getText()))||FormAssistPolicy.secureLabel(value(n.getContentDescription()));
    }
    private static boolean negativeTls(AccessibilityNodeInfo n){
        return FormAssistPolicy.insecureLabel(value(n.getText()))||FormAssistPolicy.insecureLabel(value(n.getContentDescription()));
    }
    private static boolean isWithin(AccessibilityNodeInfo node,AccessibilityNodeInfo ancestor,int max){
        AccessibilityNodeInfo next=AccessibilityNodeInfo.obtain(node);
        try{
            for(int i=0;next!=null&&i<=max;i++){
                if(next.equals(ancestor))return true;
                AccessibilityNodeInfo parent=next.getParent();next.recycle();next=parent;
            }
            return false;
        }finally{if(next!=null)next.recycle();}
    }
    private static boolean clickableNative(AccessibilityNodeInfo n){
        return nativeChrome(n)&&n.isClickable()&&!n.isEditable()&&(n.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0;
    }
    private boolean snapshotWithin(AccessibilityNodeInfo node,AccessibilityNodeInfo ancestor){
        for(int i=0;node!=null&&i<=FormAssistPolicy.MAX_DEPTH;i++,node=scanParents.get(node)){
            if(node.equals(ancestor))return true;
        }
        return false;
    }
    private static boolean chromeDocument(AccessibilityNodeInfo n){
        return FormAssistPolicy.CHROME.equals(value(n.getPackageName()))&&"android.webkit.WebView".equals(value(n.getClassName()));
    }
    private AccessibilityNodeInfo uniqueWebView(List<AccessibilityNodeInfo> nodes){
        // The document root is structural and need not itself be enabled or
        // visible. Only roots with actual visible Chrome descendants qualify.
        ArrayList<AccessibilityNodeInfo> roots=new ArrayList<>();
        boolean seenDocument=false;int documentCount=0;
        for(AccessibilityNodeInfo n:nodes)if(chromeDocument(n)){
            seenDocument=true;
            if(++documentCount>32){webRootIssue=AssistFeedback.Step.TLS_WEBVIEW_MULTIPLE;return null;}
            boolean live=false;
            for(AccessibilityNodeInfo leaf:nodes)if(leaf!=n&&visible(leaf)
                &&FormAssistPolicy.CHROME.equals(value(leaf.getPackageName()))
                &&(leaf.isClickable()||leaf.isEditable()||!value(leaf.getText()).isEmpty()||!value(leaf.getContentDescription()).isEmpty())
                &&snapshotWithin(leaf,n)){live=true;break;}
            if(!FormAssistPolicy.liveWebContainer(true,true,live))continue;
            boolean nested=false;
            for(int i=0;i<roots.size();i++){
                AccessibilityNodeInfo prior=roots.get(i);
                if(snapshotWithin(n,prior)){nested=true;break;}
                if(snapshotWithin(prior,n)){roots.remove(i);i--;}
            }
            if(!nested)roots.add(n);
        }
        if(FormAssistPolicy.uniqueDocumentScope(roots.size()))return roots.get(0);
        webRootIssue=roots.size()>1?AssistFeedback.Step.TLS_WEBVIEW_MULTIPLE:
            seenDocument?AssistFeedback.Step.TLS_WEBVIEW_INACTIVE:AssistFeedback.Step.TLS_WEBVIEW_ABSENT;
        return null;
    }
    private static boolean menuScope(AccessibilityNodeInfo n){
        return belongsTo(n,"com.android.chrome:id/app_menu_list");
    }
    private static boolean siteControls(AccessibilityNodeInfo n){
        return FormAssistPolicy.siteControlsLabel(value(n.getText()))||FormAssistPolicy.siteControlsLabel(value(n.getContentDescription()));
    }
    // Resolve one actual native control. Nested native status views represent the
    // same button; never treat independent controls or arbitrary web labels as equivalent.
    private static List<AccessibilityNodeInfo> tlsControls(List<AccessibilityNodeInfo> nodes,boolean menu){
        ArrayList<AccessibilityNodeInfo> controls=new ArrayList<>();
        for(AccessibilityNodeInfo n:nodes){
            if(!clickableNative(n)||"com.android.chrome:id/app_menu_list".equals(n.getViewIdResourceName()))continue;
            boolean recognized=menu?menuScope(n)&&siteControls(n):statusId(n.getViewIdResourceName());
            if(!recognized&&menu&&menuScope(n)){
                // A label may be a static child of the click target. Only an explicit
                // native menu scope or a known status view can authorize its parent.
                for(AccessibilityNodeInfo label:nodes){
                    if(label.equals(n)||!siteControls(label)||!nativeChrome(label)||!isWithin(label,n,3))continue;
                    if(menu&&menuScope(n)&&menuScope(label))recognized=true;
                }
            }
            if(!recognized)continue;
            boolean covered=false;
            for(int i=0;i<controls.size();i++){
                AccessibilityNodeInfo current=controls.get(i);
                boolean same=n.equals(current),child=!same&&isWithin(n,current,5),parent=!same&&isWithin(current,n,5);
                if(FormAssistPolicy.nativeControlRelation(same,child,parent)){
                    if(child)controls.set(i,n);
                    covered=true;break;
                }
            }
            if(!covered)controls.add(n);
        }
        return controls;
    }
    private void startTlsPanel(List<AccessibilityNodeInfo> nodes,String address,int window,int pack,long now){
        List<AccessibilityNodeInfo> controls=tlsControls(nodes,false);
        if(controls.size()>1){note(AssistFeedback.Step.TLS_CONTROL_AMBIGUOUS);return;}
        AccessibilityNodeInfo web=uniqueWebView(nodes);
        if(web==null){explainWebRoot();return;}
        AccessibilityNodeInfo control=controls.size()==1?controls.get(0):null;
        boolean menu=false;
        if(control==null){
            // Chrome also exposes Site controls through its own overflow menu.
            // Do not open the menu unless its native button is unique.
            for(AccessibilityNodeInfo n:nodes)if(clickableNative(n)&&"com.android.chrome:id/menu_button".equals(n.getViewIdResourceName())){
                if(control!=null){note(AssistFeedback.Step.TLS_CONTROL_AMBIGUOUS);return;}
                control=n;menu=true;
            }
        }
        String key=address+"|"+window+"|"+pack+"|"+navigationStage+"|"+stage+"|"+fillRequestedMask;
        if(!key.equals(lastTlsKey)){lastTlsKey=key;tlsAttempts=0;}
        if(control==null||tlsAttempts>=(visualReadyForTls(address,window,pack,now)?3:2)||now>=expires){note(AssistFeedback.Step.TLS_CONTROL_MISSING);return;}
        tlsAttempts++;
        tlsProof=new NativeTlsProof(address,window,pack,navigationStage,stage,now,expires);
        tlsMenuPending=menu;
        tlsWebView=AccessibilityNodeInfo.obtain(web);
        note(menu?AssistFeedback.Step.TLS_MENU_WAIT:AssistFeedback.Step.TLS_PANEL_WAIT);
        if(!control.performAction(AccessibilityNodeInfo.ACTION_CLICK)){finish(AssistFeedback.Step.TLS_REJECTED);}
    }
    private void inspectTlsMenu(List<AccessibilityNodeInfo> nodes,long now){
        List<AccessibilityNodeInfo> controls=tlsControls(nodes,true);
        if(controls.size()>1){finish(AssistFeedback.Step.TLS_MENU_FAILED);return;}
        if(controls.isEmpty()){note(AssistFeedback.Step.TLS_MENU_WAIT);return;}
        if(now>=expires||tlsProof.expired(now)){finish(AssistFeedback.Step.TLS_MENU_FAILED);return;}
        tlsMenuPending=false;
        note(AssistFeedback.Step.TLS_PANEL_WAIT);
        if(!controls.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK))finish(AssistFeedback.Step.TLS_MENU_FAILED);
    }
    private static boolean belongsTo(AccessibilityNodeInfo node,String id){
        AccessibilityNodeInfo parent=AccessibilityNodeInfo.obtain(node);
        try{
            for(int i=0;parent!=null&&i<8;i++){
                if(id.equals(parent.getViewIdResourceName()))return true;
                AccessibilityNodeInfo next=parent.getParent();parent.recycle();parent=next;
            }
            return false;
        }finally{if(parent!=null)parent.recycle();}
    }
    private void inspectTlsPanel(List<AccessibilityNodeInfo> nodes,long now){
        int headers=0,rows=0,positives=0,negatives=0,closes=0;
        AccessibilityNodeInfo close=null;
        for(AccessibilityNodeInfo n:nodes){
            String id=n.getViewIdResourceName();
            if(id==null||!id.startsWith("com.android.chrome:id/page_info_")||!nativeChrome(n))continue;
            if("com.android.chrome:id/page_info_url".equals(id)||"com.android.chrome:id/page_info_truncated_url".equals(id)){
                String header=FormAssistPolicy.originAddress(value(n.getText()),value(n.getContentDescription()));
                if(!FormAssistPolicy.official(header,true)){finish(AssistFeedback.Step.TLS_REJECTED);return;}
                headers++;
            }
            if("com.android.chrome:id/page_info_connection_row".equals(id)){
                rows++;
                if(positiveTls(n))positives++;
            }
            if("com.android.chrome:id/page_info_row_title".equals(id)&&belongsTo(n,"com.android.chrome:id/page_info_connection_row")&&positiveTls(n)){
                // A parent may repeat exactly the same title as its child. Count this
                // only once when the single native row itself already exposes it.
                boolean inherited=false;
                for(AccessibilityNodeInfo row:nodes)if("com.android.chrome:id/page_info_connection_row".equals(row.getViewIdResourceName())
                    &&nativeChrome(row)&&positiveTls(row)&&isWithin(n,row,8)){inherited=true;break;}
                if(!inherited)positives++;
            }
            if(negativeTls(n))negatives++;
            if("com.android.chrome:id/page_info_close".equals(id)&&n.isClickable()&&(n.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0){close=n;closes++;}
        }
        if(negatives>0||headers>2||rows>1||positives>1||closes>1){finish(AssistFeedback.Step.TLS_REJECTED);return;}
        if(!FormAssistPolicy.nativePanelAllowed(headers,rows,positives,negatives)){note(AssistFeedback.Step.TLS_PANEL_WAIT);return;}
        if(now>=expires||!tlsProof.verify(now)){finish(AssistFeedback.Step.TLS_REJECTED);return;}
        // Close only a positively identified native page info panel. No web actions.
        if(!(close!=null?close.performAction(AccessibilityNodeInfo.ACTION_CLICK):performGlobalAction(GLOBAL_ACTION_BACK))){
            finish(AssistFeedback.Step.TLS_REJECTED);return;
        }
        note(AssistFeedback.Step.TLS_RETURN_WAIT);
    }
    private static String chromeAddress(List<AccessibilityNodeInfo> nodes){
        AccessibilityNodeInfo bar=null;
        for(AccessibilityNodeInfo n:nodes)if(nativeChrome(n)&&"com.android.chrome:id/url_bar".equals(n.getViewIdResourceName())){
            if(bar!=null||n.isFocused()||!FormAssistPolicy.CHROME.equals(value(n.getPackageName())))return null;
            bar=n;
        }
        return bar==null?null:VisualManagerProof.nativeBarAddress(value(bar.getText()),value(bar.getContentDescription()));
    }
    private static boolean exact(AccessibilityNodeInfo n,String s){
        return visible(n)&&(s.equals(value(n.getText()))||s.equals(value(n.getContentDescription())));
    }
    private static boolean has(List<AccessibilityNodeInfo> nodes,String s){
        for(AccessibilityNodeInfo n:nodes)if(exact(n,s))return true;return false;
    }
    /** Read-only semantic evidence does not imply an enabled action. These
     * nodes are the complete, verified official Chrome document snapshot only. */
    private static boolean readable(AccessibilityNodeInfo n){return n.isVisibleToUser()&&!n.isPassword();}
    private static int detailMarkers(List<AccessibilityNodeInfo> nodes){
        int markers=0;
        for(AccessibilityNodeInfo n:nodes)if(readable(n)&&!n.isEditable()){
            markers|=FormAssistPolicy.detailMarker(value(n.getText()));
            markers|=FormAssistPolicy.detailMarker(value(n.getContentDescription()));
        }
        return markers;
    }
    private int structuralDetailsMarkers(List<AccessibilityNodeInfo> nodes){
        int markers=0;
        for(AccessibilityNodeInfo n:nodes)if(!n.isEditable()&&!n.isPassword()&&webScope(n)){
            markers|=FormAssistPolicy.detailMarker(value(n.getText()));
            markers|=FormAssistPolicy.detailMarker(value(n.getContentDescription()));
        }
        return markers;
    }
    private boolean postTypeReadGate(int pack,boolean manager,boolean chooser,boolean existing,int markers){
        if(verifiedDocument==null||verifiedAddress==null||navigationStage!=2||!smart||verifyOnly)return false;
        SaleCheckpoint state=new SaleCheckpoint(this);
        return FormAssistPolicy.postTypeReadAllowed(smart,verifyOnly,pack,navigationStage,stage,fillRequestedMask,
            approved(this,pack),state.uncertain(pack)||state.observed(pack),!batchNeedsManager,
            FormAssistPolicy.official(verifiedAddress,true),manager,chooser,existing,
            (markers&FormAssistPolicy.EDIT_MARKER)!=0,navigationRequestedAt,SystemClock.elapsedRealtime(),expires);
    }
    private boolean postTypeStructuralDetails(List<AccessibilityNodeInfo> nodes,int pack,int visibleMarkers,boolean report){
        if(!postTypeReadGate(pack,false,false,false,visibleMarkers))return false;
        int raw=structuralDetailsMarkers(nodes),roles=0,auxiliary=0;
        for(AccessibilityNodeInfo n:nodes){
            if(n.isPassword())return false;
            if(textInputRole(n)){roles++;if(auxiliaryDetailsRole(n,nodes))auxiliary++;}
        }
        boolean candidate=FormAssistPolicy.postTypeStructuralCandidate(true,visibleMarkers,raw,roles,auxiliary);
        if(report)feedback.postTypeProbe(visibleMarkers,raw,roles,auxiliary,candidate,cacheFreshThisScan,SystemClock.elapsedRealtime());
        return candidate;
    }
    private boolean detailsPage(List<AccessibilityNodeInfo> nodes,int markers){
        if(FormAssistPolicy.detailsSurface(markers,false))return true;
        if((markers&(FormAssistPolicy.TYPE_MARKER|FormAssistPolicy.SALES_MARKER))==0)return false;
        List<AccessibilityNodeInfo> titles=fieldMatches(nodes,0),descriptions=fieldMatches(nodes,1);
        boolean pair=titles.size()==1&&descriptions.size()==1&&!titles.get(0).equals(descriptions.get(0));
        return FormAssistPolicy.detailsSurface(markers,pair);
    }
    private List<AccessibilityNodeInfo> fieldMatches(List<AccessibilityNodeInfo> nodes,int type){
        List<AccessibilityNodeInfo> result=nativeFieldMatches(nodes,type);
        if(type==2&&result.isEmpty()&&smart&&!verifyOnly){
            GeometryField rights=copyrightGeometry(nodes);
            if(rights!=null)return java.util.Collections.singletonList(rights.input);
        }
        return result;
    }
    private List<AccessibilityNodeInfo> nativeFieldMatches(List<AccessibilityNodeInfo> nodes,int type){
        ArrayList<AccessibilityNodeInfo> result=new ArrayList<>();
        int titleLabels=0,descriptionLabels=0,editables=0;
        for(AccessibilityNodeInfo n:nodes)if(readable(n)){
            if(n.isEditable()){if(!auxiliaryDetailsRole(n,nodes))editables++;continue;}
            String text=value(n.getText()),description=value(n.getContentDescription());
            if(FormAssistPolicy.matchField(text,0)||FormAssistPolicy.matchField(description,0))titleLabels++;
            if(FormAssistPolicy.matchField(text,1)||FormAssistPolicy.matchField(description,1))descriptionLabels++;
        }
        for(AccessibilityNodeInfo n:nodes){
            // The caller has already scoped these original nodes to the unique verified document.
            // A separate live parent query may omit flattened Chrome nodes; never use it to broaden scope.
            if(!visible(n)||!webScope(n)||!n.isEditable()||(n.getActions()&AccessibilityNodeInfo.ACTION_SET_TEXT)==0
                ||auxiliaryDetailsRole(n,nodes))continue;
            String hint=Build.VERSION.SDK_INT>=26?value(n.getHintText()):"";
            String linkedText="",linkedDescription="";
            AccessibilityNodeInfo label=n.getLabeledBy();
            try{
                int index=label==null?-1:nodes.indexOf(label);
                if(index>=0){
                    AccessibilityNodeInfo original=nodes.get(index);
                    if(webScope(original)&&original.getWindowId()==n.getWindowId()&&readable(original)&&!original.isEditable()){
                        linkedText=value(original.getText());linkedDescription=value(original.getContentDescription());
                    }
                }
            }finally{if(label!=null)label.recycle();}
            String[] metadata={hint,value(n.getContentDescription()),linkedText,linkedDescription};
            boolean compatible=FormAssistPolicy.fieldMetadataAllowsRow(type,metadata);
            if(!FormAssistPolicy.fieldLabelsAllowed(type,metadata)&&!(compatible&&scopedFieldRow(n,type))
                &&!FormAssistPolicy.fieldShapeAllowed(type,editables,titleLabels,descriptionLabels,compatible,
                    n.isMultiLine(),n.getMaxTextLength(),type<2&&n.getMaxTextLength()==-1&&scopedFieldCounter(n,type)))continue;
            if(!result.contains(n))result.add(n);
        }
        return result;
    }
    /** A coherent original verified snapshot already contains the parent map.
     * Do not ask Chrome for a different, possibly flattened live subtree.
     * One editable, one label/counter, no conflicting field or foreign window. */
    private List<AccessibilityNodeInfo> fieldScope(AccessibilityNodeInfo input,AccessibilityNodeInfo scope){
        if(verifiedDocument==null)return null;
        List<AccessibilityNodeInfo> local=VerifiedCardScope.selectBounded(scanParents,verifiedDocument,scope,input,8,64,false);
        if(local==null)return null;
        for(AccessibilityNodeInfo n:local)if(!webScope(n)||!FormAssistPolicy.CHROME.equals(value(n.getPackageName()))
                ||n.getWindowId()!=input.getWindowId()||n.isPassword())return null;
        return local;
    }
    private boolean scopedFieldCounter(AccessibilityNodeInfo input,int type){
        int max=type==0?40:160,length=current(input).length();
        AccessibilityNodeInfo scope=scanParents.get(input);
        for(int depth=0;scope!=null&&depth<6;scope=scanParents.get(scope),depth++){
            List<AccessibilityNodeInfo> local=fieldScope(input,scope);
            if(local==null)return false;
            int editables=0,counters=0,conflicts=0;
            for(AccessibilityNodeInfo n:local){
                if(n.isEditable()){editables++;continue;}
                if(!readable(n))continue;
                String text=value(n.getText()),description=value(n.getContentDescription());
                if(FormAssistPolicy.fieldCounter(text,length,max)||FormAssistPolicy.fieldCounter(description,length,max))counters++;
                if(FormAssistPolicy.matchField(text,1-type)||FormAssistPolicy.matchField(description,1-type)
                        ||FormAssistPolicy.matchField(text,2)||FormAssistPolicy.matchField(description,2))conflicts++;
            }
            if(editables==1&&counters==1&&conflicts==0)return true;
            if(editables>1||counters>1||conflicts>0)return false;
        }
        return false;
    }
    private boolean scopedFieldRow(AccessibilityNodeInfo input,int type){
        AccessibilityNodeInfo scope=scanParents.get(input);
        for(int depth=0;scope!=null&&depth<7;scope=scanParents.get(scope),depth++){
            List<AccessibilityNodeInfo> local=fieldScope(input,scope);
            if(local==null)return false;
            int editables=0,labels=0,conflicts=0;
            for(AccessibilityNodeInfo n:local){
                if(n.isEditable()){editables++;continue;}
                if(!readable(n))continue;
                String text=value(n.getText()),description=value(n.getContentDescription());
                if(FormAssistPolicy.matchField(text,type)||FormAssistPolicy.matchField(description,type))labels++;
                for(int other=0;other<3;other++)if(other!=type
                    &&(FormAssistPolicy.matchField(text,other)||FormAssistPolicy.matchField(description,other)))conflicts++;
            }
            if(FormAssistPolicy.fieldRowAllowed(true,editables,labels,conflicts))return true;
            if(editables>1||labels>1||conflicts>0)return false;
        }
        return false;
    }
    /** A readback may disappear in one Chrome accessibility-tree mode. Re-read
     * only once per pack/requested-field mask; no write or deadline extension. */
    private boolean recoverFormReadback(int pack,boolean waiting){
        if(verifiedDocument==null||!smart||verifyOnly||!waiting)return false;
        int phase=FormAssistPolicy.formReadbackBit(pack,fillRequestedMask);
        if(phase==0||(formRecoveryMask&phase)!=0)return false;
        int window=verifiedDocument.getWindowId();
        if(window<0)return false;
        long now=SystemClock.elapsedRealtime();
        formRecoverySeenThisScan=true;
        boolean same=formRecoveryWindow==window&&formRecoveryPhase==phase;
        if(!same){formRecoveryWindow=window;formRecoveryPhase=phase;formRecoverySince=now;return false;}
        SaleCheckpoint checkpoint=new SaleCheckpoint(this);
        if(!FormAssistPolicy.formReadbackRecoveryAllowed(smart,verifyOnly,pack,stage,fillRequestedMask,
                checkpoint.uncertain(pack)||checkpoint.observed(pack),approved(this,pack),formRecoveryMask,waiting,same,
                formRecoverySince,now,expires))return false;
        formRecoveryMask|=phase;clearFormObservation();
        try{
            AccessibilityServiceInfo info=getServiceInfo();
            if(info==null)return false;
            boolean expanded=(info.flags&AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS)!=0;
            if(expanded)info.flags&=~AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            else info.flags|=AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            setServiceInfo(info);expandedTreeActive=!expanded;expandedTreeAttempted=true;
            note(AssistFeedback.Step.FILL_TREE_RECHECK);return true;
        }catch(RuntimeException ignored){return false;}
    }
    private static String current(AccessibilityNodeInfo n){
        if(Build.VERSION.SDK_INT>=26 && n.isShowingHintText())return "";
        return value(n.getText());
    }
    private static final class GeometryField {
        final AccessibilityNodeInfo input,label,counter;
        final Rect box,labelBox,counterBox;
        final int pairedKey;
        GeometryField(AccessibilityNodeInfo i,AccessibilityNodeInfo l,AccessibilityNodeInfo c,Rect b,Rect lb,Rect cb){
            this(i,l,c,b,lb,cb,0);
        }
        GeometryField(AccessibilityNodeInfo i,AccessibilityNodeInfo l,AccessibilityNodeInfo c,Rect b,Rect lb,Rect cb,int proofKey){
            input=i;label=l;counter=c;box=new Rect(b);labelBox=new Rect(lb);counterBox=new Rect(cb);pairedKey=proofKey;
        }
        int key(){return pairedKey!=0?java.util.Objects.hash(input,box,pairedKey):java.util.Objects.hash(input,label,counter,box,labelBox,counterBox);}
    }
    private boolean exactFieldMetadata(AccessibilityNodeInfo n,int type,List<AccessibilityNodeInfo> nodes){
        String hint=Build.VERSION.SDK_INT>=26?value(n.getHintText()):"",lt="",ld="";
        AccessibilityNodeInfo linked=n.getLabeledBy();
        try{
            if(linked!=null){
                int index=nodes.indexOf(linked);
                if(index<0)return false;
                AccessibilityNodeInfo original=nodes.get(index);
                if(!webScope(original)||original.isPassword()||original.isEditable()||original.getWindowId()!=n.getWindowId())return false;
                lt=value(original.getText());ld=value(original.getContentDescription());
            }
        }finally{if(linked!=null)linked.recycle();}
        return FormAssistPolicy.fieldMetadataAllowsRow(type,hint,value(n.getContentDescription()),lt,ld);
    }
    /** The complete desktop form includes two unrelated rights-declaration
     * inputs further down. An independently identified one is only excluded
     * from the three-field matcher. It can never become a write candidate.
     * Unknown/conflicting metadata or a shared row remains a blocker. */
    private boolean auxiliaryDetailsRole(AccessibilityNodeInfo input,List<AccessibilityNodeInfo> nodes){
        if(verifiedDocument==null||!smart||verifyOnly||(navigationStage!=2&&navigationStage!=3)
            ||!textInputRole(input)||!webScope(input)||input.isPassword()||input.getWindowId()!=verifiedDocument.getWindowId()
            ||!FormAssistPolicy.CHROME.equals(value(input.getPackageName())))return false;
        int nativeMax=input.getMaxTextLength();
        if(nativeMax!=-1&&nativeMax!=255&&nativeMax!=2000)return false;
        String hint=Build.VERSION.SDK_INT>=26?value(input.getHintText()):"",lt="",ld="";
        AccessibilityNodeInfo linked=input.getLabeledBy();
        try{
            if(linked!=null){
                int k=nodes.indexOf(linked);
                if(k<0)return false;
                AccessibilityNodeInfo label=nodes.get(k);
                if(!webScope(label)||label.isPassword()||label.isEditable()||label.getWindowId()!=input.getWindowId())return false;
                lt=value(label.getText());ld=value(label.getContentDescription());
            }
        }finally{if(linked!=null)linked.recycle();}
        String[] metadata={hint,value(input.getContentDescription()),lt,ld};
        for(int kind=1;kind<=2;kind++){
            if(!FormAssistPolicy.auxiliaryMetadataCompatible(kind,metadata))continue;
            boolean exactMetadata=false;
            for(String label:metadata)if(FormAssistPolicy.auxiliaryFormKind(label)==kind)exactMetadata=true;
            int max=input.getMaxTextLength();
            if(FormAssistPolicy.auxiliaryFormProof(kind,true,exactMetadata,max,input.isMultiLine(),0,0,0,0))return true;
            if(max!=-1&&max!=FormAssistPolicy.auxiliaryFormMax(kind))continue;
            // Exact bounded row proof may also identify a non-visible lower
            // field. It is read-only classification, not a visibility grant.
            AccessibilityNodeInfo scope=scanParents.get(input);
            for(int depth=0;scope!=null&&depth<7;scope=scanParents.get(scope),depth++){
                List<AccessibilityNodeInfo> local=fieldScope(input,scope);
                if(local==null)break;
                int roles=0,labels=0,counters=0,conflicts=0;
                for(AccessibilityNodeInfo n:local){
                    if(textInputRole(n)){roles++;continue;}
                    String t=value(n.getText()),d=value(n.getContentDescription());int a=FormAssistPolicy.auxiliaryFormKind(t),b=FormAssistPolicy.auxiliaryFormKind(d);
                    if(a==kind||b==kind)labels++;
                    if((a!=0&&a!=kind)||(b!=0&&b!=kind))conflicts++;
                    for(int type=0;type<3;type++)if(FormAssistPolicy.matchField(t,type)||FormAssistPolicy.matchField(d,type))conflicts++;
                    if(exactCounter(n,current(input).length(),FormAssistPolicy.auxiliaryFormMax(kind)))counters++;
                }
                if(FormAssistPolicy.auxiliaryFormProof(kind,true,exactMetadata,max,input.isMultiLine(),roles,labels,counters,conflicts))return true;
                if(roles>1||conflicts!=0||labels>4||counters>4)break;
            }
        }
        return false;
    }
    private boolean longDetailsPair(List<AccessibilityNodeInfo> nodes,int roles){
        return FormAssistPolicy.longFormPairAllowed(smart,verifyOnly,navigationStage,structuralDetailsMarkers(nodes),roles);
    }
    // Exact native row proof is independent of geometry. A hidden structural
    // role may only be revealed; ACTION_SET_TEXT still needs a visible, exact,
    // refreshed writable field in the same live official Chrome document.
    private static final class NativeRowField {
        final AccessibilityNodeInfo input,scope;
        final int proof,mode;
        NativeRowField(AccessibilityNodeInfo i,AccessibilityNodeInfo s,int p,int m){input=i;scope=s;proof=p;mode=m;}
        int key(){return java.util.Objects.hash(input,scope,proof,mode);}
    }
    private static boolean counterPart(AccessibilityNodeInfo n,int number,boolean limit){
        return !textInputRole(n)&&!n.isPassword()&&!n.isClickable()
            &&(FormAssistPolicy.splitCounterPart(value(n.getText()),number,limit)
                ||FormAssistPolicy.splitCounterPart(value(n.getContentDescription()),number,limit));
    }
    // Chrome can expose the number and '/maximum' in separate sibling
    // nodes. Only the exact pair under a common parent INSIDE this row counts.
    private int splitCounterKey(List<AccessibilityNodeInfo> local,int length,int max){
        AccessibilityNodeInfo currentPart=null,limitPart=null;
        int currents=0,limits=0;
        for(AccessibilityNodeInfo n:local){
            if(counterPart(n,length,false)){currents++;currentPart=n;}
            if(counterPart(n,max,true)){limits++;limitPart=n;}
        }
        if(currentPart==null||limitPart==null)return 0;
        AccessibilityNodeInfo parent=scanParents.get(currentPart);
        if(!FormAssistPolicy.splitCounterAllowed(currents,limits,parent!=null&&local.contains(parent)
            &&parent.equals(scanParents.get(limitPart)),!currentPart.equals(limitPart)))return 0;
        int key=java.util.Objects.hash(currentPart,limitPart,parent,length,max);
        return key==0?1:key;
    }
    private boolean linkedScopedLabel(AccessibilityNodeInfo input,int type,List<AccessibilityNodeInfo> local){
        AccessibilityNodeInfo linked=input.getLabeledBy();
        try{
            if(linked==null)return false;
            int index=local.indexOf(linked);
            return index>=0&&exactFormLabel(local.get(index),type)&&webScope(local.get(index))
                &&local.get(index).getWindowId()==input.getWindowId();
        }finally{if(linked!=null)linked.recycle();}
    }
    // Second, independent association of a missing row: geometry is
    // corroboration of an exact bounded native label, not a selection by
    // field position. The input must be live-visible; no hidden write.
    private int missingRowAssociationKey(AccessibilityNodeInfo input,int type,List<AccessibilityNodeInfo> nodes,
            List<AccessibilityNodeInfo> local,int roles,int labels,int counters,int conflicts){
        Rect viewport=new Rect(),ib=new Rect();verifiedDocument.getBoundsInScreen(viewport);
        if(!writableInput(input)||!geometryInside(input,viewport,ib))return 0;
        boolean linked=linkedScopedLabel(input,type,local);
        int aligned=0,foreign=0,overlap=0,key=0;
        for(AccessibilityNodeInfo n:nodes){
            if(n.equals(input))continue;
            Rect b=new Rect();
            if(!geometryInside(n,viewport,b))continue;
            if(textInputRole(n)){
                if(Rect.intersects(ib,b))overlap++;
                continue;
            }
            boolean same=FormAssistPolicy.pairedRowLabel(b.left,b.top,b.right,b.bottom,ib.left,ib.top,ib.right,ib.bottom);
            if(!same)continue;
            if(exactFormLabel(n,type)){
                if(!local.contains(n))foreign++;
                else {aligned++;key+=java.util.Objects.hash(n,b,1);}
            }else {
                for(int other=0;other<3;other++)if(other!=type&&exactFormLabel(n,other))foreign++;
                if(FormAssistPolicy.auxiliaryFormKind(value(n.getText()))!=0
                    ||FormAssistPolicy.auxiliaryFormKind(value(n.getContentDescription()))!=0)foreign++;
            }
        }
        if(!FormAssistPolicy.missingRowAssociationAllowed(type,true,input.isMultiLine(),input.getMaxTextLength(),
            roles,labels,counters,conflicts,linked,aligned,foreign,overlap))return 0;
        int proof=java.util.Objects.hash(key,ib,linked,aligned,roles,labels);
        return proof==0?1:proof;
    }
    private NativeRowField nativeRowField(AccessibilityNodeInfo input,int type,List<AccessibilityNodeInfo> nodes,boolean alternate){
        if(!textInputRole(input)||!input.isEnabled()||!webScope(input)||input.getWindowId()!=verifiedDocument.getWindowId()
                ||!FormAssistPolicy.CHROME.equals(value(input.getPackageName()))||!exactFieldMetadata(input,type,nodes))return null;
        int max=type==0?40:type==1?160:50,length=current(input).length();
        if(length>max)return null;
        AccessibilityNodeInfo scope=scanParents.get(input);
        for(int depth=0;scope!=null&&depth<7;scope=scanParents.get(scope),depth++){
            List<AccessibilityNodeInfo> local=fieldScope(input,scope);
            if(local==null)break;
            int roles=0,labels=0,counters=0,conflicts=0,proof=0;
            for(AccessibilityNodeInfo n:local){
                if(textInputRole(n)){roles++;continue;}
                boolean own=exactFormLabel(n,type);
                if(own){labels++;proof+=java.util.Objects.hash(n,1);}
                for(int other=0;other<3;other++)if(other!=type&&exactFormLabel(n,other))conflicts++;
                if(FormAssistPolicy.auxiliaryFormKind(value(n.getText()))!=0||FormAssistPolicy.auxiliaryFormKind(value(n.getContentDescription()))!=0)conflicts++;
                if(exactCounter(n,length,max)){counters++;proof+=java.util.Objects.hash(n,2);}
                for(int other:new int[]{40,160,50,255,2000})if(other!=max&&exactCounter(n,length,other))conflicts++;
            }
            if(FormAssistPolicy.scopedNativeRowAllowed(type,true,input.isMultiLine(),input.getMaxTextLength(),roles,labels,counters,conflicts))
                return new NativeRowField(input,scope,java.util.Objects.hash(proof,roles,labels,counters,input.isMultiLine(),input.getMaxTextLength(),length),0);
            if(alternate&&roles==1&&labels>0&&counters==0&&conflicts==0){
                for(int other:new int[]{40,160,50,255,2000})if(other!=max&&splitCounterKey(local,length,other)!=0)conflicts++;
                int split=splitCounterKey(local,length,max);
                if(split!=0&&FormAssistPolicy.scopedNativeRowAllowed(type,true,input.isMultiLine(),input.getMaxTextLength(),roles,labels,1,conflicts))
                    return new NativeRowField(input,scope,java.util.Objects.hash(proof,roles,labels,split,input.isMultiLine(),input.getMaxTextLength(),length),1);
                int association=missingRowAssociationKey(input,type,nodes,local,roles,labels,counters,conflicts);
                if(association!=0)return new NativeRowField(input,scope,java.util.Objects.hash(proof,association,length),2);
            }
            if(roles>1||labels>4||counters>4||conflicts!=0)break;
        }
        return null;
    }
    // An extra role cannot be silently treated as an auxiliary just because
    // its full row proof failed. Any exact target metadata, target limit or
    // target evidence in an exclusive bounded row blocks the full-set route.
    // A role whose own row could not even be inspected is also a blocker.
    private boolean unassignedTargetEvidence(AccessibilityNodeInfo input,List<AccessibilityNodeInfo> nodes){
        if(!webScope(input)||input.isPassword()||input.getWindowId()!=verifiedDocument.getWindowId()
            ||!FormAssistPolicy.CHROME.equals(value(input.getPackageName())))return true;
        if(FormAssistPolicy.targetFieldLimit(input.getMaxTextLength())
            ||FormAssistPolicy.targetFieldMetadata(Build.VERSION.SDK_INT>=26?value(input.getHintText()):"",value(input.getContentDescription())))return true;
        AccessibilityNodeInfo linked=input.getLabeledBy();
        try{
            if(linked!=null){
                int index=nodes.indexOf(linked);
                if(index<0)return true;
                AccessibilityNodeInfo label=nodes.get(index);
                if(!webScope(label)||label.isEditable()||label.isPassword()||label.getWindowId()!=input.getWindowId()
                    ||FormAssistPolicy.targetFieldMetadata(value(label.getText()),value(label.getContentDescription())))return true;
            }
        }finally{if(linked!=null)linked.recycle();}
        boolean inspected=false;
        AccessibilityNodeInfo scope=scanParents.get(input);
        for(int depth=0;scope!=null&&depth<7;scope=scanParents.get(scope),depth++){
            List<AccessibilityNodeInfo> local=fieldScope(input,scope);
            if(local==null)break;
            int roles=0;
            for(AccessibilityNodeInfo n:local)if(textInputRole(n))roles++;
            if(roles!=1)break;
            inspected=true;
            for(AccessibilityNodeInfo n:local)if(!textInputRole(n)){
                if(FormAssistPolicy.targetFieldMetadata(value(n.getText()),value(n.getContentDescription())))return true;
                for(int max:new int[]{40,160,50})if(exactCounter(n,current(input).length(),max))return true;
            }
            for(int max:new int[]{40,160,50})if(splitCounterKey(local,current(input).length(),max)!=0)return true;
        }
        return !inspected;
    }
    private NativeRowField[] nativeRowFields(List<AccessibilityNodeInfo> nodes,boolean report){
        if(verifiedDocument==null||!smart||verifyOnly||batchNeedsManager)return null;
        ArrayList<AccessibilityNodeInfo> inputs=new ArrayList<>();
        int total=0,excluded=0;
        for(AccessibilityNodeInfo n:nodes){
            if(n.isPassword())return null;
            if(textInputRole(n)){
                total++;
                if(auxiliaryDetailsRole(n,nodes))excluded++;else inputs.add(n);
            }
        }
        int roles=inputs.size();
        // Full new-form markers are required. More than three unresolved roles
        // may only be inspected on the verified post-type handoff; this never
        // grants the ordinary geometry or partial native route.
        if(total>5||excluded>2||roles<2||roles>5||!longDetailsPair(nodes,roles))return null;
        int visibleMarkers=detailMarkers(nodes),raw=structuralDetailsMarkers(nodes);
        boolean postType=FormAssistPolicy.postTypeStructuralCandidate(postTypeReadGate(pending,false,false,false,visibleMarkers|raw),
            visibleMarkers,raw,total,excluded);
        if(roles>3&&!postType)return null;
        NativeRowField[] result=new NativeRowField[3];
        int proven=0,actionable=0,ambiguous=0;
        for(int type=0;type<3;type++){
            for(AccessibilityNodeInfo input:inputs){
                NativeRowField f=nativeRowField(input,type,nodes,false);
                if(f==null)continue;
                if(result[type]!=null){ambiguous|=1<<type;break;}
                result[type]=f;
            }
            if(result[type]!=null){proven|=1<<type;if(nativeRowVisible(result[type]))actionable|=1<<type;}
        }
        for(int i=0;i<3;i++)for(int j=0;j<i;j++)if(result[i]!=null&&result[j]!=null&&result[i].input.equals(result[j].input))ambiguous|=(1<<i)|(1<<j);
        int strict=proven,alternateMode=0,alternateMask=0;
        for(int type=0;type<3;type++)if(FormAssistPolicy.missingRowRecoveryAllowed(postType,roles,strict,ambiguous,type)){
            NativeRowField alternative=null;
            for(AccessibilityNodeInfo input:inputs){
                boolean assigned=false;
                for(NativeRowField f:result)if(f!=null&&f.input.equals(input))assigned=true;
                NativeRowField f=nativeRowField(input,type,nodes,true);
                if(f==null)continue;
                if(assigned||alternative!=null){ambiguous|=1<<type;break;}
                alternative=f;
            }
            if(alternative!=null&&ambiguous==0){
                result[type]=alternative;proven|=1<<type;alternateMask=1<<type;alternateMode=alternative.mode;
                if(nativeRowVisible(alternative))actionable|=1<<type;
            }
        }
        int unassigned=0,unassignedConflict=0;
        if(roles>3)for(AccessibilityNodeInfo input:inputs){
            boolean assigned=false;
            for(NativeRowField f:result)if(f!=null&&f.input.equals(input))assigned=true;
            if(!assigned){unassigned++;if(unassignedTargetEvidence(input,nodes))unassignedConflict++;}
        }
        boolean ready=FormAssistPolicy.nativeRowProofSetAllowed(total,excluded,proven,ambiguous,unassignedConflict);
        if(report){
            feedback.nativeRowProbe(roles,proven,actionable,ambiguous,SystemClock.elapsedRealtime());
            feedback.missingRowProbe(strict,alternateMask,alternateMode,proven,actionable,SystemClock.elapsedRealtime());
            if(roles>3)feedback.nativeExcessProbe(total,excluded,unassigned,unassignedConflict,ready,SystemClock.elapsedRealtime());
        }
        return ready?result:null;
    }
    private boolean nativeRowVisible(NativeRowField f){
        return f!=null&&writableInput(f.input)&&nativeRowCenterVisible(f);
    }
    private boolean nativeRowCenterVisible(NativeRowField f){
        if(f==null||!visible(f.input)||verifiedDocument==null)return false;
        Rect box=new Rect(),viewport=new Rect();f.input.getBoundsInScreen(box);verifiedDocument.getBoundsInScreen(viewport);
        return FormAssistPolicy.scopedNativeCenter(box.left,box.top,box.right,box.bottom,viewport.left,viewport.top,viewport.right,viewport.bottom);
    }
    private boolean stableNativeRows(NativeRowField[] rows,int pack){
        int window=verifiedDocument.getWindowId(),key=java.util.Objects.hash(0x524f5753,verifiedAddress);
        for(NativeRowField f:rows)key=31*key+(f==null?0:f.key());
        long now=SystemClock.elapsedRealtime();fieldGeometrySeenThisScan=true;
        boolean same=FormAssistPolicy.nativeRowFreshPair(nativeGeometryScope(window,pack,verifiedAddress,verifiedDocument)
            &&fieldGeometryKey==key,fieldGeometrySince,now);
        if(!same){
            fieldGeometryWindow=window;fieldGeometryPack=pack;fieldGeometryMask=fillRequestedMask;fieldGeometryKey=key;fieldGeometrySince=now;
            fieldGeometryNative=true;fieldGeometryStage=stage;fieldGeometryAddress=verifiedAddress;fieldGeometryDocument=verifiedDocument.hashCode();
            return false;
        }
        SaleCheckpoint state=new SaleCheckpoint(this);
        return FormAssistPolicy.fieldGeometryStable(smart,verifyOnly,true,same,pack,stage,state.uncertain(pack)||state.observed(pack),
            approved(this,pack),fieldGeometrySince,now,expires);
    }
    private FormAssistPolicy.NativeLiveGate refreshNativeRows(NativeRowField[] prior,List<AccessibilityNodeInfo> nodes,
            FormAssistPolicy.NativeLiveGate liveDocument){
        // The original document handle is only a snapshot identity/scope.
        // The independently obtained and refreshed native shell document
        // must already have passed; no stale handle refresh can authorize rows.
        if(verifiedDocument==null)return FormAssistPolicy.NativeLiveGate.DOCUMENT;
        if(liveDocument!=FormAssistPolicy.NativeLiveGate.PASS)return liveDocument;
        ArrayList<Integer> roleLengths=new ArrayList<>();
        java.util.HashSet<AccessibilityNodeInfo> exclusiveScopes=new java.util.HashSet<>();
        for(AccessibilityNodeInfo input:nodes)if(textInputRole(input)){
            roleLengths.add(current(input).length());
            AccessibilityNodeInfo scope=scanParents.get(input);
            for(int depth=0;scope!=null&&depth<7;scope=scanParents.get(scope),depth++){
                List<AccessibilityNodeInfo> local=fieldScope(input,scope);
                if(local==null)break;
                int roles=0;for(AccessibilityNodeInfo n:local)if(textInputRole(n))roles++;
                if(roles!=1)break;
                exclusiveScopes.addAll(local);
            }
        }
        for(AccessibilityNodeInfo n:nodes){
            boolean evidence=textInputRole(n)||exactFormLabel(n,0)||exactFormLabel(n,1)||exactFormLabel(n,2)
                ||FormAssistPolicy.detailMarker(value(n.getText()))!=0||FormAssistPolicy.detailMarker(value(n.getContentDescription()))!=0
                ||FormAssistPolicy.auxiliaryFormKind(value(n.getText()))!=0||FormAssistPolicy.auxiliaryFormKind(value(n.getContentDescription()))!=0;
            if(exactCounter(n,0,255)||exactCounter(n,0,2000))evidence=true;
            if(roleLengths.size()>=3&&!evidence){
                boolean part=false;
                for(int max:new int[]{40,160,50,255,2000})if(counterPart(n,max,true))part=true;
                for(int length:roleLengths)if(counterPart(n,length,false))part=true;
                evidence=FormAssistPolicy.nativeSplitRefreshCandidate(exclusiveScopes.contains(n),part);
            }
            if(!evidence&&roleLengths.size()>3&&(value(n.getText()).contains("/")||value(n.getContentDescription()).contains("/")))
                for(int length:roleLengths)for(int max:new int[]{40,160,50,255,2000})
                    if(exactCounter(n,length,max))evidence=true;
            for(int i=0;i<3;i++)if(prior[i]!=null){
                int max=i==0?40:i==1?160:50;
                if(exactCounter(n,current(prior[i].input).length(),max)||n.equals(prior[i].scope))evidence=true;
            }
            if(evidence&&!n.refresh())return reproveNativeRows(prior);
        }
        // Reconstruct all target and auxiliary proofs, not just the next
        // field. A changed current value/counter is a NEW observation only.
        NativeRowField[] fresh=nativeRowFields(nodes,false);
        if(fresh==null)return FormAssistPolicy.NativeLiveGate.ROW_SET;
        for(int i=0;i<3;i++)if((prior[i]==null)!=(fresh[i]==null)||prior[i]!=null&&
            (!prior[i].input.equals(fresh[i].input)||!prior[i].scope.equals(fresh[i].scope)||prior[i].key()!=fresh[i].key()))
                return FormAssistPolicy.NativeLiveGate.ROW_CHANGED;
        return FormAssistPolicy.NativeLiveGate.PASS;
    }
    /** Chrome can invalidate a non-actionable label/counter handle even
     * when the underlying official form still exists. Do not retry that
     * handle, loosen a row proof, or treat the original snapshot as current.
     * Independently rebuild the WHOLE document with fresh child queries,
     * require all original row identities/proofs and values to match, and
     * refresh the actual input handles before returning to the normal gate. */
    private FormAssistPolicy.NativeLiveGate reproveNativeRows(NativeRowField[] prior){
        final int pack=pending;
        final int requested=fillRequestedMask;
        final int originalStage=stage;
        final AccessibilityNodeInfo document=verifiedDocument;
        final String address=verifiedAddress;
        final long deadline=Math.min(expires,SystemClock.elapsedRealtime()+8000);
        FormAssistPolicy.NativeLiveGate gate=reproveNativeRowsOnce(prior,deadline,false);
        // A missing child in a cache-disabled snapshot is not evidence of a
        // changed row. Discard that entire capture before trying the ordinary
        // Android child provider. Only this one specific failure can retry.
        SaleCheckpoint state=new SaleCheckpoint(this);
        if(Build.VERSION.SDK_INT>=33&&NativeRowCapture.retryAllowed(
                gate==FormAssistPolicy.NativeLiveGate.EVIDENCE_MISSING_CHILD,
                !cacheDisabledThisScan, !nativeRootContradictionThisScan,
                document!=null&&document==verifiedDocument&&address!=null&&address.equals(verifiedAddress),
                pending==pack&&fillRequestedMask==requested&&stage==originalStage
                    &&smart&&!verifyOnly&&approved(this,pack)&&!state.uncertain(pack)&&!state.observed(pack),
                SystemClock.elapsedRealtime(),deadline)){
            try{
                // The failed nodes are recycled in reproveNativeRowsOnce.
                // Clear the normal cache before independently obtaining a
                // new same-window root. Never splice the two captures.
                if(!clearCache())return FormAssistPolicy.NativeLiveGate.EVIDENCE_TREE;
            }catch(RuntimeException ignored){return FormAssistPolicy.NativeLiveGate.EVIDENCE_TREE;}
            return reproveNativeRowsOnce(prior,deadline,true);
        }
        return gate;
    }
    private FormAssistPolicy.NativeLiveGate reproveNativeRowsOnce(NativeRowField[] prior,long deadline,boolean normalCache){
        AccessibilityNodeInfo document=verifiedDocument;
        if(document==null||verifiedAddress==null)return FormAssistPolicy.NativeLiveGate.DOCUMENT;
        int window=document.getWindowId();
        Rect viewport=new Rect();document.getBoundsInScreen(viewport);
        Rect anchor=nativeRowProofAnchor(prior);
        if(viewport.isEmpty())return FormAssistPolicy.NativeLiveGate.DOCUMENT;
        int x=viewport.centerX(),y=viewport.centerY();
        if(anchor!=null&&FormAssistPolicy.nativeShellAnchorAllowed(anchor.left,anchor.top,anchor.right,anchor.bottom,
                viewport.left,viewport.top,viewport.right,viewport.bottom)){x=anchor.centerX();y=anchor.centerY();}
        if(SystemClock.elapsedRealtime()>=deadline)return FormAssistPolicy.NativeLiveGate.EVIDENCE_TREE;
        AccessibilityNodeInfo root=currentNativeRootAt(x,y,deadline);
        if(root==null)return FormAssistPolicy.NativeLiveGate.ROOT;
        ArrayList<AccessibilityNodeInfo> all=new ArrayList<>();
        java.util.IdentityHashMap<AccessibilityNodeInfo,AccessibilityNodeInfo> parents=
            new java.util.IdentityHashMap<>(scanParents);
        AssistFeedback.Step previousRootIssue=webRootIssue;
        int previousLimit=captureNodeLimit;
        boolean disabledHere=false;
        try{
            // The live root was obtained using the working foreground route.
            // Disable the cache only for the independent descendant capture,
            // not for the initial foreground-root retrieval.
            if(!normalCache&&Build.VERSION.SDK_INT>=33&&!cacheDisabledThisScan){
                if(!setCacheEnabled(false))return FormAssistPolicy.NativeLiveGate.EVIDENCE_TREE;
                disabledHere=true;cacheDisabledThisScan=true;
            }
            scanParents.clear();captureNodeLimit=FormAssistPolicy.MAX_FORM_NODES;
            if(!sameNativeChromeWindow(root,window)||!root.refresh())
                return FormAssistPolicy.NativeLiveGate.EVIDENCE_TREE;
            NativeRowCapture.Result captured=NativeRowCapture.capture(root,all,scanParents,
                FormAssistPolicy.MAX_FORM_NODES,FormAssistPolicy.MAX_DEPTH,
                new NativeRowCapture.Access<AccessibilityNodeInfo>(){
                    @Override public boolean current(){return SystemClock.elapsedRealtime()<deadline;}
                    @Override public boolean inScope(AccessibilityNodeInfo n){return sameNativeChromeWindow(n,window);}
                    @Override public int childCount(AccessibilityNodeInfo n){return n.getChildCount();}
                    @Override public AccessibilityNodeInfo child(AccessibilityNodeInfo n,int i){
                        return !normalCache&&Build.VERSION.SDK_INT>=33?n.getChild(i,0):n.getChild(i);
                    }
                });
            if(captured==NativeRowCapture.Result.MISSING_CHILD)
                return FormAssistPolicy.NativeLiveGate.EVIDENCE_MISSING_CHILD;
            if(captured!=NativeRowCapture.Result.COMPLETE)
                return FormAssistPolicy.NativeLiveGate.EVIDENCE_TREE;
            if(Build.VERSION.SDK_INT>=33&&disabledHere){
                if(!setCacheEnabled(true))return FormAssistPolicy.NativeLiveGate.EVIDENCE_TREE;
                cacheDisabledThisScan=false;disabledHere=false;
            }
            AccessibilityNodeInfo web=uniqueWebView(all);
            int documents=0;boolean blocked=false;
            for(AccessibilityNodeInfo n:all){
                if(chromeDocument(n))documents++;
                String id=n.getViewIdResourceName();
                if(id!=null&&nativeChrome(n)&&(id.startsWith("com.android.chrome:id/page_info_")
                        ||"com.android.chrome:id/app_menu_list".equals(id)))blocked=true;
            }
            Rect bounds=new Rect();
            boolean sameDocument=web!=null&&web.equals(document)&&web.refresh()
                &&sameNativeChromeWindow(web,window)&&chromeDocument(web);
            if(sameDocument)web.getBoundsInScreen(bounds);
            if(!FormAssistPolicy.liveNativeShellAllowed(true,documents,
                    sameDocument&&viewport.equals(bounds)&&!bounds.isEmpty()?1:0,verifiedAddress,chromeAddress(all),
                    nativeSecurityFlags(all),verifiedPanelThisScan,blocked,SystemClock.elapsedRealtime(),deadline))
                return FormAssistPolicy.NativeLiveGate.ADDRESS;
            verifiedDocument=web;
            ArrayList<AccessibilityNodeInfo> page=new ArrayList<>();
            for(AccessibilityNodeInfo n:all)if(snapshotWithin(n,web))page.add(n);
            int markers=detailMarkers(page);
            if((markers&FormAssistPolicy.EDIT_MARKER)!=0||
                    !detailsPage(page,markers)&&!postTypeStructuralDetails(page,pending,markers,false))
                return FormAssistPolicy.NativeLiveGate.ROW_SET;
            NativeRowField[] fresh=nativeRowFields(page,false);
            if(fresh==null)return FormAssistPolicy.NativeLiveGate.ROW_SET;
            for(int i=0;i<3;i++){
                if((prior[i]==null)!=(fresh[i]==null))return FormAssistPolicy.NativeLiveGate.ROW_CHANGED;
                if(prior[i]==null)continue;
                NativeRowField old=prior[i],now=fresh[i];
                if(!old.input.equals(now.input)||!old.scope.equals(now.scope)||old.key()!=now.key()
                        ||!current(old.input).equals(current(now.input)))
                    return FormAssistPolicy.NativeLiveGate.ROW_CHANGED;
                // Independently proven current row, plus the actual original
                // target handle refreshed. Never write via a stale handle.
                String expected=current(now.input);Rect freshBox=new Rect(),liveBox=new Rect();
                now.input.getBoundsInScreen(freshBox);
                boolean freshVisible=nativeRowVisible(now),freshWritable=writableInput(now.input);
                if(!old.input.refresh())return FormAssistPolicy.NativeLiveGate.EVIDENCE_TARGET;
                old.input.getBoundsInScreen(liveBox);
                if(!FormAssistPolicy.nativeRowReproofAllowed(
                        sameNativeChromeWindow(old.input,window)&&textInputRole(old.input),
                        expected.equals(current(old.input)),freshBox.equals(liveBox),
                        freshVisible==nativeRowVisible(old)&&freshWritable==writableInput(old.input),
                        SystemClock.elapsedRealtime(),deadline))
                    return FormAssistPolicy.NativeLiveGate.ROW_CHANGED;
            }
            if(!readExactNativeWindow(window,x,y,false,deadline).proven)
                return FormAssistPolicy.NativeLiveGate.WINDOW;
            return SystemClock.elapsedRealtime()<deadline?
                FormAssistPolicy.NativeLiveGate.PASS:FormAssistPolicy.NativeLiveGate.EVIDENCE_TREE;
        }catch(RuntimeException ignored){return FormAssistPolicy.NativeLiveGate.EVIDENCE_TREE;}
        finally{
            if(Build.VERSION.SDK_INT>=33&&disabledHere){
                try{if(setCacheEnabled(true))cacheDisabledThisScan=false;}catch(RuntimeException ignored){}
            }
            verifiedDocument=document;webRootIssue=previousRootIssue;captureNodeLimit=previousLimit;
            if(all.isEmpty())root.recycle();
            for(AccessibilityNodeInfo n:all)n.recycle();
            scanParents.clear();scanParents.putAll(parents);
        }
    }
    /** Capture only the current native browser shell. Never stitch stale
     * nodes from the prior form capture or traverse a second web document.
     * The already verified document is re-proved by exact node identity;
     * the current same-identity WebView is refreshed independently, with
     * unchanged nonempty viewport bounds. This brackets the original row
     * evidence refresh; neither the stale document nor a shell-only proof
     * can authorize a write. All shell nodes are recycled. */
    private boolean collectNativeShell(AccessibilityNodeInfo node,List<AccessibilityNodeInfo> shell,
            int window,int depth,long deadline){
        if(node==null)return false;
        shell.add(node);
        if(shell.size()>400||depth>32||SystemClock.elapsedRealtime()>=deadline
                ||node.getWindowId()!=window||!FormAssistPolicy.CHROME.equals(value(node.getPackageName())))return false;
        // Treat every top-level WebView as opaque, including hidden ones.
        // The caller requires one and only one exact verified document.
        if(chromeDocument(node))return true;
        int count=node.getChildCount();
        for(int i=0;i<count;i++){
            if(shell.size()>=400||SystemClock.elapsedRealtime()>=deadline)return false;
            AccessibilityNodeInfo child=cacheDisabledThisScan&&Build.VERSION.SDK_INT>=33?node.getChild(i,0):node.getChild(i);
            if(!collectNativeShell(child,shell,window,depth+1,deadline))return false;
        }
        return node.getChildCount()==count;
    }
    private FormAssistPolicy.NativeLiveGate readNativeRowShell(AccessibilityNodeInfo root,int window,
            Rect snapshotBounds,long outerDeadline){
        ArrayList<AccessibilityNodeInfo> shell=new ArrayList<>();
        int documents=0,matchingDocuments=0,security=0;
        int sameIdentity=0,freshDocument=0,matchingBounds=0;
        boolean complete=false,blocked=false,addressMatch=false;
        try{
            if(root.getWindowId()!=window||!FormAssistPolicy.CHROME.equals(value(root.getPackageName()))){
                return FormAssistPolicy.NativeLiveGate.ROOT;
            }
            long deadline=Math.min(outerDeadline,SystemClock.elapsedRealtime()+3000);
            if(!root.refresh()||!collectNativeShell(root,shell,window,0,deadline))
                return FormAssistPolicy.NativeLiveGate.ADDRESS;
            // Refresh only current visible native controls, not hidden or
            // replaced status nodes retained in the previous full snapshot.
            for(AccessibilityNodeInfo n:shell){
                if(chromeDocument(n)){
                    documents++;
                    boolean same=n.equals(verifiedDocument)&&n.getWindowId()==window;
                    if(same)sameIdentity++;
                    boolean refreshed=same&&n.refresh()&&chromeDocument(n)&&n.getWindowId()==window
                        &&FormAssistPolicy.CHROME.equals(value(n.getPackageName()));
                    if(refreshed)freshDocument++;
                    Rect freshBounds=new Rect();if(refreshed)n.getBoundsInScreen(freshBounds);
                    boolean bounds=refreshed&&!snapshotBounds.isEmpty()&&!freshBounds.isEmpty()
                        &&snapshotBounds.equals(freshBounds);
                    if(bounds)matchingBounds++;
                    if(FormAssistPolicy.liveNativeDocumentMatch(same,refreshed,bounds))matchingDocuments++;
                    continue;
                }
                String id=n.getViewIdResourceName();
                if(nativeChrome(n)&&("com.android.chrome:id/url_bar".equals(id)||statusId(id)
                        ||"com.android.chrome:id/location_bar_verbose_status".equals(id))){
                    if(!n.refresh()||!nativeChrome(n)||n.getWindowId()!=window)
                        return FormAssistPolicy.NativeLiveGate.ADDRESS;
                }
                if(nativeChrome(n)&&id!=null&&(id.startsWith("com.android.chrome:id/page_info_")
                        ||"com.android.chrome:id/app_menu_list".equals(id)))blocked=true;
            }
            if(SystemClock.elapsedRealtime()>=deadline)return FormAssistPolicy.NativeLiveGate.ADDRESS;
            complete=true;
            String current=chromeAddress(shell);
            addressMatch=verifiedAddress.equals(current);
            security=nativeSecurityFlags(shell);
            if(documents==1&&sameIdentity==1&&matchingDocuments!=1)
                return FormAssistPolicy.NativeLiveGate.DOCUMENT;
            if(!FormAssistPolicy.liveNativeShellAllowed(complete,documents,matchingDocuments,verifiedAddress,current,
                    security,verifiedPanelThisScan,blocked,SystemClock.elapsedRealtime(),expires))
                return FormAssistPolicy.NativeLiveGate.ADDRESS;
            return FormAssistPolicy.NativeLiveGate.PASS;
        }catch(RuntimeException ignored){return FormAssistPolicy.NativeLiveGate.ADDRESS;}
        finally{
            feedback.nativeShellProbe(shell.size(),complete,documents,matchingDocuments,addressMatch,security,
                    verifiedPanelThisScan,blocked,SystemClock.elapsedRealtime());
            feedback.nativeDocumentProbe(sameIdentity,freshDocument,matchingBounds,SystemClock.elapsedRealtime());
            // Root ownership stays with the caller; only recycle its shell children.
            for(int i=1;i<shell.size();i++)shell.get(i).recycle();
        }
    }
    private boolean sameNativeChromeWindow(AccessibilityNodeInfo root,int window){
        return root!=null&&root.getWindowId()==window&&FormAssistPolicy.CHROME.equals(value(root.getPackageName()));
    }
    private static final class NativeRootRead {
        boolean returned,contradiction,refreshed;
        AccessibilityNodeInfo root;
    }
    private static final class NativeWindowRead {
        boolean proven,returned,refreshed,contradiction,normalWindow,defaultDisplayFallback;
        boolean standardActive,alternateActive,postWriteOrder,defaultPrimary,allDisplayList;
        int routesAttempted,routesReturned,routesRefreshed;
        int metadataWindows,metadataMatches,metadataOtherApps,metadataOverlays,metadataActiveApps;
        boolean metadataApp,metadataDisplay,metadataActive,metadataFocused,metadataPoint,metadataTopology;
        AccessibilityNodeInfo root;
    }
    /** Treat provider failure as unavailable, not as a write permit. */
    private NativeRootRead checkNativeRoot(AccessibilityNodeInfo candidate,int window,long deadline,boolean refresh){
        NativeRootRead result=new NativeRootRead();result.returned=candidate!=null;
        if(candidate==null)return result;
        try{
            if(!sameNativeChromeWindow(candidate,window)){result.contradiction=true;return result;}
            if(refresh&&!candidate.refresh())return result;
            if(!sameNativeChromeWindow(candidate,window)){result.contradiction=true;return result;}
            result.refreshed=refresh;
            if(SystemClock.elapsedRealtime()<deadline){result.root=candidate;candidate=null;}
            return result;
        }catch(RuntimeException ignored){return result;}
        finally{if(candidate!=null)candidate.recycle();}
    }
    private NativeRootRead queryActiveNativeRoot(int window,boolean noPrefetch,long deadline,boolean refresh){
        if(SystemClock.elapsedRealtime()>=deadline)return new NativeRootRead();
        return checkNativeRoot(safeActiveRoot(noPrefetch),window,deadline,refresh);
    }
    private NativeRootRead queryWindowNativeRoot(AccessibilityWindowInfo own,int window,boolean noPrefetch,long deadline){
        if(SystemClock.elapsedRealtime()>=deadline)return new NativeRootRead();
        try{
            AccessibilityNodeInfo candidate=noPrefetch&&Build.VERSION.SDK_INT>=33?own.getRoot(0):own.getRoot();
            return checkNativeRoot(candidate,window,deadline,true);
        }catch(RuntimeException ignored){return new NativeRootRead();}
    }
    /** The all-display API may temporarily be unavailable even in an ordinary
     * single-display session. Never infer this from a stale form/root. Query
     * DisplayManager independently on both sides of the default-window list. */
    private boolean singleCurrentDefaultDisplay(){
        try{
            android.hardware.display.DisplayManager manager=(android.hardware.display.DisplayManager)getSystemService(DISPLAY_SERVICE);
            if(manager==null)return false;
            android.view.Display[] displays=manager.getDisplays();
            return displays!=null&&displays.length==1&&displays[0]!=null
                &&displays[0].isValid()&&displays[0].getDisplayId()==android.view.Display.DEFAULT_DISPLAY;
        }catch(RuntimeException ignored){return false;}
    }
    /** Independent current window metadata, including competing displays. */
    private NativeWindowRead readExactNativeWindow(int window,int x,int y,boolean requestRoot,long deadline){
        return readExactNativeWindow(window,x,y,requestRoot,deadline,false);
    }
    private NativeWindowRead readExactNativeWindow(int window,int x,int y,boolean requestRoot,long deadline,boolean requireAllDisplays){
        return readExactNativeWindow(window,x,y,requestRoot,deadline,requireAllDisplays,false);
    }
    private NativeWindowRead readExactNativeWindow(int window,int x,int y,boolean requestRoot,long deadline,
            boolean requireAllDisplays,boolean scopedPreWriteRead){
        NativeWindowRead result=new NativeWindowRead();
        ArrayList<AccessibilityWindowInfo> windows=new ArrayList<>();
        try{
            if(SystemClock.elapsedRealtime()>=deadline)return result;
            // Record the same-dispatch intention even if the window metadata
            // rejects the request before any root provider can be queried.
            boolean sameDispatchedDocument=postWriteScope(pending);
            result.postWriteOrder=postWriteRootPreference.ordinaryFirst(sameDispatchedDocument,scanSerial);
            if(Build.VERSION.SDK_INT>=30){
                // Android's default list is the ordinary foreground provider.
                // On a verified single default display use it first after a
                // write, bracketing the list with independent topology checks.
                // No nonempty conflicting list is replaced by another API.
                boolean singleBefore=singleCurrentDefaultDisplay();
                if(!requireAllDisplays&&FormAssistPolicy.nativeDefaultWindowPrimaryAllowed(
                        sameDispatchedDocument||scopedPreWriteRead||preWriteWindowRouteCurrent(),singleBefore,
                        SystemClock.elapsedRealtime(),deadline)){
                    List<AccessibilityWindowInfo> list=null;
                    try{list=getWindows();}catch(RuntimeException ignored){}
                    if(list!=null)windows.addAll(list);
                    if(!windows.isEmpty()){
                        result.defaultPrimary=true;result.metadataWindows=windows.size();
                        result.metadataTopology=singleCurrentDefaultDisplay();
                        if(!FormAssistPolicy.nativeDefaultWindowListAllowed(singleBefore,
                                result.metadataTopology,true,SystemClock.elapsedRealtime(),deadline))return result;
                    }
                }
                if(windows.isEmpty()){
                android.util.SparseArray<List<AccessibilityWindowInfo>> all=null;
                try{all=getWindowsOnAllDisplays();}catch(RuntimeException ignored){}
                if(all!=null)for(int i=0;i<all.size();i++){
                    List<AccessibilityWindowInfo> list=all.valueAt(i);if(list!=null)windows.addAll(list);
                }
                result.allDisplayList=!windows.isEmpty();
                if(result.allDisplayList)result.metadataTopology=singleBefore&&singleCurrentDefaultDisplay();
                // Only an unavailable/empty all-display result may use the
                // default-only API, and only on a proved single default display.
                // An independent all-display proof may never use that fallback.
                if(windows.isEmpty()){
                    if(requireAllDisplays)return result;
                    boolean before=singleCurrentDefaultDisplay();
                    if(!before)return result;
                    List<AccessibilityWindowInfo> list=getWindows();
                    if(list!=null)windows.addAll(list);
                    if(!FormAssistPolicy.nativeDefaultWindowFallbackAllowed(true,before,
                            singleCurrentDefaultDisplay(),!windows.isEmpty(),SystemClock.elapsedRealtime(),deadline))return result;
                    result.defaultDisplayFallback=true;result.metadataTopology=true;
                }
                }
            }else{List<AccessibilityWindowInfo> list=getWindows();if(list!=null)windows.addAll(list);}
            result.metadataWindows=windows.size();
            AccessibilityWindowInfo own=null;int matches=0,otherApps=0,overlays=0;
            for(AccessibilityWindowInfo w:windows)if(w!=null){
                if(w.getId()==window){matches++;own=w;}
                if(w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION&&(w.isActive()||w.isFocused()))result.metadataActiveApps++;
            }
            result.metadataMatches=matches;
            if(own==null||matches!=1)return result;
            boolean display=Build.VERSION.SDK_INT<30||own.getDisplayId()==android.view.Display.DEFAULT_DISPLAY;
            for(AccessibilityWindowInfo w:windows)if(w!=null&&w!=own){
                if(w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION&&(w.isActive()||w.isFocused()))otherApps++;
                if((Build.VERSION.SDK_INT<30||w.getDisplayId()==own.getDisplayId())&&w.getLayer()>=own.getLayer()&&touchablePoint(w,x,y))overlays++;
            }
            result.metadataApp=own.getType()==AccessibilityWindowInfo.TYPE_APPLICATION;
            result.metadataDisplay=display;result.metadataActive=own.isActive();result.metadataFocused=own.isFocused();
            result.metadataPoint=touchablePoint(own,x,y);result.metadataOtherApps=otherApps;result.metadataOverlays=overlays;
            // Recheck topology after inspecting the returned list as well.
            if(result.defaultPrimary||result.defaultDisplayFallback){
                result.metadataTopology=singleCurrentDefaultDisplay();
                if(!result.metadataTopology)return result;
            }
            result.proven=FormAssistPolicy.scopedNativeWindowRootAllowed(matches,result.metadataApp,
                display,result.metadataActive,result.metadataFocused,result.metadataPoint,otherApps,overlays,SystemClock.elapsedRealtime(),deadline);
            if(!result.proven||!requestRoot)return result;
            // Keep the proof of exclusive foreground, but use the same normal
            // active provider as the complete independent scan FIRST after a
            // dispatched write. No extra root queries or relaxed refresh gates.
            final AccessibilityWindowInfo provenWindow=own;
            NativeRootRoutes.Result<AccessibilityNodeInfo> reads=NativeRootRoutes.read(
                result.proven,result.postWriteOrder,Build.VERSION.SDK_INT>=33,
                SystemClock::elapsedRealtime,deadline,route->{
                    NativeRootRead read;
                    switch(route){
                        case STANDARD_ACTIVE: read=queryActiveNativeRoot(window,false,deadline,true);break;
                        case ACTIVE_NO_PREFETCH: read=queryActiveNativeRoot(window,true,deadline,true);break;
                        case WINDOW_NO_PREFETCH: read=queryWindowNativeRoot(provenWindow,window,true,deadline);break;
                        case WINDOW_STANDARD: read=queryWindowNativeRoot(provenWindow,window,false,deadline);break;
                        default: throw new IllegalStateException();
                    }
                    return new NativeRootRoutes.Read<>(read.root,read.returned,read.refreshed,read.contradiction);
                });
            // Never query another root on the contradictory scan. Record only a
            // per-dispatch provider preference; the next full official scan
            // must independently re-establish exact document, scope and both
            // exclusive foreground proofs before reading or advancing a row.
            postWriteRootPreference.observe(sameDispatchedDocument,result.proven,scanSerial,reads);
            result.root=reads.root;result.contradiction=reads.contradiction;
            result.routesAttempted=reads.attempted;result.routesReturned=reads.returned;
            result.routesRefreshed=reads.refreshed;
            int windowsMask=(1<<NativeRootRoutes.Route.WINDOW_NO_PREFETCH.ordinal())
                |(1<<NativeRootRoutes.Route.WINDOW_STANDARD.ordinal());
            result.returned=(reads.returned&windowsMask)!=0;
            result.refreshed=(reads.refreshed&windowsMask)!=0;
            result.normalWindow=reads.attempted(NativeRootRoutes.Route.WINDOW_STANDARD);
            result.standardActive=reads.accepted==NativeRootRoutes.Route.STANDARD_ACTIVE;
            result.alternateActive=result.standardActive||reads.accepted==NativeRootRoutes.Route.ACTIVE_NO_PREFETCH;
            return result;
        }catch(RuntimeException ignored){result.proven=false;if(result.root!=null){result.root.recycle();result.root=null;}return result;}
        finally{for(AccessibilityWindowInfo w:windows)if(w!=null)w.recycle();}
    }
    /** Either real list provider may temporarily omit the original id,
     * before OR after a dispatch. Never replace that negative result in the
     * same scan. One cache clear and two later independent probes per phase. */
    private NativeWindowRead recoverMissingFormWindow(NativeWindowRead failed,int window,int x,int y,long deadline,boolean scheduled){
        if(Build.VERSION.SDK_INT<33||failed.metadataMatches!=0||failed.metadataWindows<=0)return failed;
        int pack=pending,bit=FormAssistPolicy.formReadbackBit(pack,0);
        boolean post=!scheduled&&postWriteScope(pack);
        boolean pre=!post&&preWriteEligible(pack,scheduled)
            &&(scheduled?scheduledPreWriteWindowRoute(window):verifiedDocument!=null&&verifiedDocument.getWindowId()==window);
        if(!pre&&!post)return failed;
        PostWriteWindowRetry retry=post?postWriteWindowRetry:preWriteWindowRetry;
        long now=SystemClock.elapsedRealtime();SaleCheckpoint state=new SaleCheckpoint(this);
        boolean used=retry.used()||pre&&(preWriteWindowRecoveryUsedMask&bit)!=0;
        if(!FormAssistPolicy.formWindowMetadataRetryAllowed(post||pre,used,failed.defaultPrimary,failed.allDisplayList,
                failed.metadataTopology&&singleCurrentDefaultDisplay(),failed.metadataWindows,failed.metadataMatches,
                failed.routesAttempted,failed.contradiction||nativeRootContradictionThisScan,cacheDisabledThisScan,
                approved(this,pack),state.uncertain(pack)||state.observed(pack),now,deadline,expires))return failed;
        if(pre&&!scheduled)rememberPreWriteRoute(x,y,false);
        if(pre&&!(scheduled?scheduledPreWriteWindowRoute(window):preWriteWindowRouteCurrent()))return failed;
        if(pre)preWriteWindowRecoveryUsedMask|=bit;
        retry.consume();
        boolean cleared=false,waiting=false;
        try{
            // When the complete scoped recapture already cleared the cache,
            // do not clear it twice within this scan.
            cleared=cacheFreshThisScan||clearCache();
            if(cleared&&singleCurrentDefaultDisplay()&&(post?postWriteScope(pack):
                    scheduled?scheduledPreWriteWindowRoute(window):preWriteWindowRouteCurrent()))
                waiting=retry.arm(SystemClock.elapsedRealtime(),expires,scanSerial);
        }catch(RuntimeException ignored){}
        feedback.nativeFormMissingWindowProbe(post,failed.defaultPrimary,failed.allDisplayList,cleared,waiting,0,
                false,false,false,false,SystemClock.elapsedRealtime());
        return failed;
    }
    /** Live same-document scope only: new active root is a synchronization
     * probe, never write evidence. Both current metadata providers must
     * independently prove the original exclusive foreground before a fresh
     * root, and the caller still brackets and rechecks the shell/rows. */
    private NativeWindowRead resumeMissingFormWindow(int window,int x,int y,long deadline,boolean post){
        NativeWindowRead result=new NativeWindowRead();
        PostWriteWindowRetry retry=post?postWriteWindowRetry:preWriteWindowRetry;
        int pack=pending;long now=SystemClock.elapsedRealtime();SaleCheckpoint state=new SaleCheckpoint(this);
        boolean scoped=post?postWriteScope(pack):preWriteWindowRouteCurrent()&&preWriteEligible(pack,false);
        if(!scoped||!approved(this,pack)||state.uncertain(pack)||state.observed(pack)
                ||cacheDisabledThisScan||nativeRootContradictionThisScan||!singleCurrentDefaultDisplay()){
            retry.finish();return result;
        }
        if(!retry.begin(now,deadline,expires,scanSerial))return result;
        boolean active=false,ordinary=false,all=false,proven=false,contradiction=false;
        try{
            NativeRootRead probe=queryActiveNativeRoot(window,false,deadline,true);
            active=probe.root!=null;contradiction=probe.contradiction;
            if(probe.root!=null)probe.root.recycle();
            if(contradiction){result.contradiction=true;nativeRootContradictionThisScan=true;return result;}
            result=readExactNativeWindow(window,x,y,false,deadline);
            ordinary=result.defaultPrimary&&result.metadataTopology&&result.proven;
            if(!ordinary)return result;
            NativeWindowRead full=readExactNativeWindow(window,x,y,false,deadline,true);
            all=full.allDisplayList&&full.proven;
            if(!FormAssistPolicy.postWriteWindowMetadataPairAllowed(ordinary,all,singleCurrentDefaultDisplay(),
                    post?postWriteScope(pack):preWriteWindowRouteCurrent(),SystemClock.elapsedRealtime(),deadline,expires))return result;
            result=readExactNativeWindow(window,x,y,true,deadline);
            contradiction=result.contradiction;proven=result.proven&&result.root!=null&&!contradiction;
            nativeRootContradictionThisScan|=contradiction;
            return result;
        }catch(RuntimeException ignored){return result;}
        finally{
            if(proven||contradiction)retry.finish();
            else retry.defer(SystemClock.elapsedRealtime(),expires);
            feedback.nativeFormMissingWindowProbe(post,false,false,true,retry.pending(),retry.attempts(),
                active,ordinary,all,proven,SystemClock.elapsedRealtime());
        }
    }
    /** The delayed schedule already proved the original address/document in
     * its complete preflight. Re-acquire the exact window from current metadata
     * before and after querying its provider. The next full tree is discarded
     * unless it independently reproduces the original document and address. */
    private AccessibilityNodeInfo freshScopedPreWriteRoot(int window,long deadline){
        if(!scheduledPreWriteWindowRoute(window)||SystemClock.elapsedRealtime()>=deadline)return null;
        int pack=pending;SaleCheckpoint state=new SaleCheckpoint(this);
        if(!FormAssistPolicy.preWriteForeignRouteAllowed(smart,verifyOnly,pack,navigationStage,stage,fillRequestedMask,
                cachePendingAddress!=null&&FormAssistPolicy.official(cachePendingAddress,true),approved(this,pack),
                state.uncertain(pack)||state.observed(pack),SystemClock.elapsedRealtime(),expires))return null;
        NativeWindowRead first=readExactNativeWindow(window,preWriteRouteX,preWriteRouteY,true,deadline,false,true);
        first=recoverMissingFormWindow(first,window,preWriteRouteX,preWriteRouteY,deadline,true);
        AccessibilityNodeInfo candidate=first.root;
        NativeWindowRead last=candidate!=null&&!first.contradiction?
            readExactNativeWindow(window,preWriteRouteX,preWriteRouteY,false,deadline,false,true):new NativeWindowRead();
        boolean topology=(!first.defaultPrimary&&!first.defaultDisplayFallback&&!last.defaultPrimary&&!last.defaultDisplayFallback)
                ||singleCurrentDefaultDisplay();
        boolean accepted=FormAssistPolicy.preWriteScopedWindowCaptureAllowed(first.proven,first.contradiction,
                sameNativeChromeWindow(candidate,window),last.proven,topology,scheduledPreWriteWindowRoute(window),
                SystemClock.elapsedRealtime(),deadline,expires);
        feedback.nativePreWriteRouteProbe(2,first.proven,candidate!=null,last.proven,SystemClock.elapsedRealtime());
        if(!accepted){if(candidate!=null)candidate.recycle();return null;}
        return candidate;
    }
    private AccessibilityNodeInfo currentNativeRootAt(int x,int y,long deadline){
        if(verifiedDocument==null||verifiedAddress==null||SystemClock.elapsedRealtime()>=deadline||nativeRootContradictionThisScan)return null;
        int window=verifiedDocument.getWindowId();
        boolean preferred=FormAssistPolicy.nativeWindowFirst(prefersNativeWindowRoute(),postWriteScope(pending));
        if(!preferred){
            NativeRootRead normal=queryActiveNativeRoot(window,cacheDisabledThisScan,deadline,false);
            if(normal.contradiction){
                nativeRootContradictionThisScan=true;
                // Keep negative evidence authoritative for this scan. A later
                // exact-document read can independently prove its own window.
                rememberPreWriteRoute(x,y,true);
                feedback.nativeWindowRootProbe(false,false,false,false,false,false,SystemClock.elapsedRealtime());
                feedback.nativeRootRouteProbe(false,true,SystemClock.elapsedRealtime());return null;
            }
            if(normal.root!=null){
                feedback.nativeWindowRootProbe(false,false,false,false,false,false,SystemClock.elapsedRealtime());
                feedback.nativeRootRouteProbe(false,false,SystemClock.elapsedRealtime());return normal.root;
            }
            rememberNativeWindowRoute();
        }
        boolean postRecovery=postWriteScope(pending)&&postWriteWindowRetry.pending();
        boolean preRecovery=preWriteWindowRouteCurrent()&&preWriteWindowRetry.pending();
        NativeWindowRead first=postRecovery||preRecovery?resumeMissingFormWindow(window,x,y,deadline,postRecovery)
                :readExactNativeWindow(window,x,y,true,deadline);
        nativeRootContradictionThisScan|=first.contradiction;
        first=recoverMissingFormWindow(first,window,x,y,deadline,false);
        nativeRootContradictionThisScan|=first.contradiction;
        AccessibilityNodeInfo candidate=first.root;
        // The first proof tried each provider at most once. A contradictory
        // result cannot be overwritten by another provider or by the next proof.
        NativeWindowRead last=candidate!=null&&!nativeRootContradictionThisScan
                ?readExactNativeWindow(window,x,y,false,deadline):new NativeWindowRead();
        boolean second=last.proven;
        if(first.defaultDisplayFallback||last.defaultDisplayFallback||first.defaultPrimary||last.defaultPrimary){
            // Reaffirm the display topology immediately before accepting the
            // newly obtained root. No stale/list-only proof can grant a write.
            second=second&&singleCurrentDefaultDisplay()&&SystemClock.elapsedRealtime()<deadline;
        }
        feedback.nativeWindowRootProbe(preferred,first.proven,first.returned,first.refreshed,first.alternateActive,second,SystemClock.elapsedRealtime());
        feedback.nativeRootRouteProbe(first.normalWindow,nativeRootContradictionThisScan,SystemClock.elapsedRealtime());
        feedback.nativeRootFallbackProbe(first.defaultDisplayFallback||last.defaultDisplayFallback,first.standardActive,SystemClock.elapsedRealtime());
        feedback.nativeRootOrderProbe(first.postWriteOrder,first.routesAttempted,first.routesReturned,first.routesRefreshed,SystemClock.elapsedRealtime());
        feedback.nativeWindowMetadataProbe(first.defaultPrimary,first.defaultDisplayFallback,first.metadataTopology,
                first.metadataWindows,first.metadataMatches,first.metadataApp,first.metadataDisplay,first.metadataActive,
                first.metadataFocused,first.metadataPoint,first.metadataOtherApps,first.metadataOverlays,first.metadataActiveApps,
                last.defaultPrimary,last.proven,SystemClock.elapsedRealtime());
        if(preWriteWindowRouteCurrent())feedback.nativePreWriteRouteProbe(3,first.proven,candidate!=null,second,SystemClock.elapsedRealtime());
        if(!second){if(candidate!=null)candidate.recycle();return null;}
        return candidate;
    }
    /** Use an actually proved visible field for read-only shell metadata if
     * the center of the desktop-sized WebView sits beneath the keyboard. */
    private Rect nativeRowProofAnchor(NativeRowField[] rows){
        if(rows!=null)for(NativeRowField row:rows)if(row!=null&&nativeRowVisible(row)){
            Rect anchor=new Rect();row.input.getBoundsInScreen(anchor);
            if(!anchor.isEmpty())return anchor;
        }
        return null;
    }
    private FormAssistPolicy.NativeLiveGate freshNativeRowSurface(){return freshNativeRowSurface(null);}
    private FormAssistPolicy.NativeLiveGate freshNativeRowSurface(Rect anchor){
        if(verifiedDocument==null||verifiedAddress==null)return FormAssistPolicy.NativeLiveGate.DOCUMENT;
        int window=verifiedDocument.getWindowId();
        Rect snapshotBounds=new Rect();verifiedDocument.getBoundsInScreen(snapshotBounds);
        // Bound two independent shell reads; never extend owner authorization.
        long deadline=Math.min(expires,SystemClock.elapsedRealtime()+8000);
        AccessibilityNodeInfo root=null,active=null;
        boolean firstPresent=false,firstChrome=false,firstWindow=false,activePresent=false,activeWindow=false,sameRoot=false,secondShell=false,exclusiveWindow=false;
        feedback.clearNativeShellProbe(SystemClock.elapsedRealtime());
        try{
            if(snapshotBounds.isEmpty())return FormAssistPolicy.NativeLiveGate.DOCUMENT;
            int x=snapshotBounds.centerX(),y=snapshotBounds.centerY();
            // Only the exact visible field center is required to be inside the
            // document. A partially clipped desktop-form input is not a reason
            // to replace that proved center with the unrelated WebView center.
            if(anchor!=null&&FormAssistPolicy.nativeShellAnchorAllowed(anchor.left,anchor.top,anchor.right,anchor.bottom,
                    snapshotBounds.left,snapshotBounds.top,snapshotBounds.right,snapshotBounds.bottom)){
                x=anchor.centerX();y=anchor.centerY();
            }
            root=currentNativeRootAt(x,y,deadline);
            firstPresent=root!=null;
            firstChrome=firstPresent&&FormAssistPolicy.CHROME.equals(value(root.getPackageName()));
            firstWindow=sameNativeChromeWindow(root,window);
            if(!firstWindow)return FormAssistPolicy.NativeLiveGate.ROOT;
            FormAssistPolicy.NativeLiveGate gate=readNativeRowShell(root,window,snapshotBounds,deadline);
            if(gate!=FormAssistPolicy.NativeLiveGate.PASS)return gate;
            active=currentNativeRootAt(x,y,deadline);
            activePresent=active!=null;
            activeWindow=sameNativeChromeWindow(active,window);
            if(!activeWindow||SystemClock.elapsedRealtime()>=deadline)return FormAssistPolicy.NativeLiveGate.ROOT;
            sameRoot=active.equals(root);
            if(sameRoot)return FormAssistPolicy.NativeLiveGate.PASS;
            gate=readNativeRowShell(active,window,snapshotBounds,deadline);
            secondShell=gate==FormAssistPolicy.NativeLiveGate.PASS;
            if(!secondShell)return gate;
            // Two fresh roots already proved the exact document. Third proof
            // is exclusive current metadata, not a redundant third root query.
            exclusiveWindow=readExactNativeWindow(window,x,y,false,deadline).proven;
            return FormAssistPolicy.nativeRootReplacementAllowed(firstWindow,activeWindow,secondShell,exclusiveWindow,
                    SystemClock.elapsedRealtime(),deadline)?FormAssistPolicy.NativeLiveGate.PASS:FormAssistPolicy.NativeLiveGate.ROOT;
        }catch(RuntimeException ignored){return FormAssistPolicy.NativeLiveGate.ROOT;}
        finally{
            feedback.nativeForegroundProbe(firstWindow,activePresent,activeWindow,sameRoot,secondShell,exclusiveWindow,SystemClock.elapsedRealtime());
            feedback.nativeInitialRootProbe(firstPresent,firstChrome,firstWindow,cacheDisabledThisScan,SystemClock.elapsedRealtime());
            if(active!=null&&active!=root)active.recycle();
            if(root!=null)root.recycle();
        }
    }
    private FormAssistPolicy.NativeLiveGate nativeLiveGate(NativeRowField[] rows,List<AccessibilityNodeInfo> nodes,int pack){
        // Cache-independent full capture is already complete at this point.
        // Restore normal Android root retrieval before independent live reproof
        // on BOTH sides of the first dispatch. The initial full capture has
        // already completed with cache disabled. Restoration does not turn
        // an incomplete tree, stale row or mismatched root into evidence.
        if(Build.VERSION.SDK_INT>=33&&FormAssistPolicy.nativeCaptureRestoreNeeded(true,cacheDisabledThisScan,cacheFreshThisScan)){
            try{
                if(!setCacheEnabled(true))return FormAssistPolicy.NativeLiveGate.ROOT;
                cacheDisabledThisScan=false;
                if(postWriteScope(pack))
                    feedback.nativePostWriteProbe(2,postWriteMask,postWriteInterrupted,postWriteResumeUsed,SystemClock.elapsedRealtime());
                else if(fillRequestedMask==0)feedback.nativePreWriteProbe(0,SystemClock.elapsedRealtime());
            }catch(RuntimeException ignored){return FormAssistPolicy.NativeLiveGate.ROOT;}
        }
        FormAssistPolicy.NativeLiveGate gate=freshNativeRowSurface(nativeRowProofAnchor(rows));
        if(gate!=FormAssistPolicy.NativeLiveGate.PASS)return gate;
        gate=refreshNativeRows(rows,nodes,gate);
        if(gate!=FormAssistPolicy.NativeLiveGate.PASS)return gate;
        // The exact same live document, origin, geometry and foreground must
        // still be present after independently refreshing or re-proving every row dependency.
        gate=freshNativeRowSurface(nativeRowProofAnchor(rows));
        if(gate!=FormAssistPolicy.NativeLiveGate.PASS)return gate;
        SaleCheckpoint state=new SaleCheckpoint(this);
        return pending==pack&&approved(this,pack)&&SystemClock.elapsedRealtime()<expires
            &&!state.uncertain(pack)&&!state.observed(pack)?FormAssistPolicy.NativeLiveGate.PASS:FormAssistPolicy.NativeLiveGate.AUTHORIZATION;
    }
    private void nativeLiveBlocked(int pack,int phase,int field,FormAssistPolicy.NativeLiveGate gate){
        clearFieldGeometry();
        feedback.nativeLiveProbe(phase,field,gate,SystemClock.elapsedRealtime());
        // A missing immediate root must not erase a still-pending read pair
        // or deadlock readback. Never authorize a write from this branch.
        if(gate==FormAssistPolicy.NativeLiveGate.ROOT&&postWriteScope(pack)){
            postWriteInterrupted=true;
            long now=SystemClock.elapsedRealtime();
            boolean scoped=cachePendingForm&&cachePendingPhase==FormAssistPolicy.formReadbackBit(pack,fillRequestedMask)
                    &&cachePendingWindow==verifiedDocument.getWindowId();
            if(FormAssistPolicy.preservePostWritePair(postWriteResumeUsed,scoped,cachePendingReads,now,cacheReadDeadline,expires)){
                feedback.nativePostWriteProbe(3,postWriteMask,true,true,now);
                note(AssistFeedback.Step.FORM_CACHE_RECHECK);return;
            }
            if(!nativeRootContradictionThisScan){
                rememberNativeWindowRoute();
                if(scoped&&!postWriteResumeUsed)clearCacheSchedule();
                if(resumePostWriteReadback(pack))return;
            }
            feedback.nativePostWriteProbe(1,postWriteMask,true,postWriteResumeUsed,now);
            note(AssistFeedback.Step.WINDOW_TRANSITION);return;
        }
        // Pre-dispatch root interruption is not a failed text write. Schedule
        // at most one delayed normal-cache pair tied to this exact document.
        // Subsequent failures must wait for a full new foreground scan.
        if(gate==FormAssistPolicy.NativeLiveGate.ROOT&&fillRequestedMask==0){
            if(schedulePreWriteRootRetry(pack))return;
            if(cacheScopedDocument!=null&&cachePendingReads>0&&SystemClock.elapsedRealtime()<cacheReadDeadline){
                feedback.nativePreWriteProbe(2,SystemClock.elapsedRealtime());
                note(AssistFeedback.Step.WINDOW_TRANSITION);return;
            }
        }
        // A stale snapshot is never a write permit. Consume only the existing
        // bounded read-only recovery budget for this pack/requested mask.
        if(FormAssistPolicy.nativeLiveRetryAllowed(gate)&&(recoverFormCache(pack)||recoverFormReadback(pack,true)))return;
        note(AssistFeedback.Step.FIELD_GEOMETRY_BLOCKED);
    }
    private boolean nativeRowWindow(NativeRowField f,List<AccessibilityNodeInfo> nodes){
        return nativeRowVisible(f)&&nativeRowCenterWindow(f,nodes);
    }
    private boolean nativeRowCenterWindow(NativeRowField f,List<AccessibilityNodeInfo> nodes){
        Rect box=new Rect();f.input.getBoundsInScreen(box);int x=box.centerX(),y=box.centerY(),competing=0;
        for(AccessibilityNodeInfo n:nodes)if(!n.equals(f.input)&&textInputRole(n)&&visible(n)){
            Rect b=new Rect();n.getBoundsInScreen(b);if(b.contains(x,y))competing++;
        }
        return nativeRowCenterVisible(f)&&proveTapWindow(f.input.getWindowId(),x,y,competing,2,1,0,true)==null;
    }
    /** One semantic focus of an exact visible next field, never an inferred
     * or hidden input. A native role can stay temporarily non-writable after
     * the preceding field was written. Reprove the whole row set, prior text
     * and exclusive window before consuming the focus budget. */
    private boolean focusNativeNextRow(NativeRowField[] rows,int i,int pack,List<AccessibilityNodeInfo> nodes,
            int present,int matching,int occupied,int ambiguous){
        NativeRowField target=rows==null?null:rows[i];
        if(target==null)return false;
        int bit=i==2?1<<pack:1<<(pack*2+i);
        boolean used=i==2?(copyrightFocusMask&bit)!=0:(fieldFocusMask&bit)!=0;
        SaleCheckpoint state=new SaleCheckpoint(this);
        if(!FormAssistPolicy.nativeNextFocusAllowed(smart,verifyOnly,navigationStage,stage,i,present,matching,
                occupied,ambiguous,fillRequestedMask,nativeRowCenterVisible(target),textInputRole(target.input),
                writableInput(target.input),(target.input.getActions()&AccessibilityNodeInfo.ACTION_FOCUS)!=0,
                target.input.isFocused(),used,state.uncertain(pack)||state.observed(pack),approved(this,pack),
                SystemClock.elapsedRealtime(),expires))return false;
        FormAssistPolicy.NativeLiveGate gate=nativeLiveGate(rows,nodes,pack);
        if(gate!=FormAssistPolicy.NativeLiveGate.PASS){nativeLiveBlocked(pack,1,i,gate);return true;}
        String[] expected={FormAssistPolicy.TITLES[pack],FormAssistPolicy.DESCRIPTIONS[pack],FormAssistPolicy.COPYRIGHT};
        int freshMatching=0,freshOccupied=0,freshPresent=0;
        for(int j=0;j<3;j++)if(rows[j]!=null){
            freshPresent|=1<<j;
            String value=current(rows[j].input);
            if(expected[j].equals(value))freshMatching|=1<<j;
            else if(!FormAssistPolicy.mayFill(value,expected[j]))freshOccupied|=1<<j;
        }
        if(!FormAssistPolicy.nativeNextFocusAllowed(smart,verifyOnly,navigationStage,stage,i,freshPresent,
                freshMatching,freshOccupied,0,fillRequestedMask,nativeRowCenterVisible(target),textInputRole(target.input),
                writableInput(target.input),(target.input.getActions()&AccessibilityNodeInfo.ACTION_FOCUS)!=0,
                target.input.isFocused(),used,state.uncertain(pack)||state.observed(pack),approved(this,pack),
                SystemClock.elapsedRealtime(),expires)||pending!=pack||!nativeRowCenterWindow(target,nodes)){
            nativeLiveBlocked(pack,1,i,FormAssistPolicy.NativeLiveGate.TARGET);return true;
        }
        if(i==2)copyrightFocusMask|=bit;else fieldFocusMask|=bit;
        clearFieldGeometry();note(AssistFeedback.Step.FIELD_FOCUS_REQUESTED);
        target.input.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        scheduleScan();
        return true;
    }
    private boolean revealNativeRow(NativeRowField[] rows,int i,int pack,List<AccessibilityNodeInfo> nodes){
        if(rows==null||rows[i]==null||nativeRowVisible(rows[i]))return false;
        NativeRowField f=rows[i];int bit=i==2?1<<pack:1<<(pack*2+i);
        boolean used=i==2?(copyrightRevealMask&bit)!=0:(fieldRevealMask&bit)!=0;
        SaleCheckpoint state=new SaleCheckpoint(this);
        boolean action=Build.VERSION.SDK_INT>=23&&f.input.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN);
        if(!FormAssistPolicy.scopedNativeRevealAllowed(smart,verifyOnly,navigationStage,stage,approved(this,pack),
            state.uncertain(pack)||state.observed(pack),true,false,action,used,SystemClock.elapsedRealtime(),expires))return false;
        if(!stableNativeRows(rows,pack)){note(AssistFeedback.Step.FIELD_GEOMETRY_WAIT);return true;}
        FormAssistPolicy.NativeLiveGate liveGate=nativeLiveGate(rows,nodes,pack);
        if(liveGate==FormAssistPolicy.NativeLiveGate.PASS&&(nativeRowVisible(f)
                ||!f.input.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN)))
            liveGate=FormAssistPolicy.NativeLiveGate.TARGET;
        if(liveGate!=FormAssistPolicy.NativeLiveGate.PASS){nativeLiveBlocked(pack,1,i,liveGate);return true;}
        // Native semantic reveal only, never a coordinate tap or hidden write.
        if(i==2)copyrightRevealMask|=bit;else fieldRevealMask|=bit;
        clearFieldGeometry();note(AssistFeedback.Step.FIELD_GEOMETRY_REVEAL);
        f.input.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());
        return true;
    }
    private static boolean textInputRole(AccessibilityNodeInfo n){
        return !n.isPassword()&&(n.isEditable()||"android.widget.EditText".equals(value(n.getClassName()))
            ||(n.getActions()&AccessibilityNodeInfo.ACTION_SET_TEXT)!=0);
    }
    private static boolean writableInput(AccessibilityNodeInfo n){
        return visible(n)&&n.isEditable()&&(n.getActions()&AccessibilityNodeInfo.ACTION_SET_TEXT)!=0;
    }
    private static boolean exactFormLabel(AccessibilityNodeInfo n,int type){
        return !n.isEditable()&&!n.isPassword()&&(FormAssistPolicy.matchField(value(n.getText()),type)
            ||FormAssistPolicy.matchField(value(n.getContentDescription()),type));
    }
    private static boolean exactCounter(AccessibilityNodeInfo n,int length,int maximum){
        return !n.isEditable()&&!n.isPassword()&&(FormAssistPolicy.fieldCounter(value(n.getText()),length,maximum)
            ||FormAssistPolicy.fieldCounter(value(n.getContentDescription()),length,maximum));
    }
    private void formStructureProbe(List<AccessibilityNodeInfo> nodes){
        int roles=0,editable=0,settable=0,visibleRoles=0,inBounds=0,labelsTitle=0,labelsDescription=0,limit40=0,limit160=0,counter40=0,counter160=0,auxiliary=0;
        Rect viewport=new Rect();verifiedDocument.getBoundsInScreen(viewport);
        for(AccessibilityNodeInfo n:nodes){
            if(n.isPassword())continue;
            if(textInputRole(n)){
                roles++;if(auxiliaryDetailsRole(n,nodes))auxiliary++;if(n.isEditable())editable++;if((n.getActions()&AccessibilityNodeInfo.ACTION_SET_TEXT)!=0)settable++;
                if(visible(n))visibleRoles++;if(geometryInside(n,viewport,new Rect()))inBounds++;
                if(n.getMaxTextLength()==40)limit40++;if(n.getMaxTextLength()==160)limit160++;
            }else{
                if(exactFormLabel(n,0))labelsTitle++;if(exactFormLabel(n,1))labelsDescription++;
                if(exactCounter(n,0,40))counter40++;if(exactCounter(n,0,160))counter160++;
            }
        }
        feedback.formStructureProbe(nodes.size(),roles,editable,settable,visibleRoles,inBounds,labelsTitle,labelsDescription,
            limit40,limit160,counter40,counter160,cacheFreshThisScan,SystemClock.elapsedRealtime());
        feedback.auxiliaryFormProbe(auxiliary,SystemClock.elapsedRealtime());
    }
    /** Exact desktop table row proof: require independent field role + exact
     * label + exact limit or exact current counter. A counter may be omitted by
     * Chrome when maxlength is explicit. The label/counter bounds may be
     * inflated by Chrome; use independent centers and vertical row overlap,
     * never physical screen coordinates or inferred field order. A non-settable
     * role is eligible ONLY for native visibility/focus recovery below. */
    private GeometryField[] geometryFieldPair(List<AccessibilityNodeInfo> nodes){
        if(verifiedDocument==null||!smart||verifyOnly||batchNeedsManager)return null;
        Rect viewport=new Rect();verifiedDocument.getBoundsInScreen(viewport);
        if(viewport.isEmpty())return null;
        ArrayList<AccessibilityNodeInfo> inputs=new ArrayList<>();
        for(AccessibilityNodeInfo n:nodes){
            if(n.isPassword())return null;
            if(textInputRole(n)&&n.isEnabled()&&geometryInside(n,viewport,new Rect())&&!auxiliaryDetailsRole(n,nodes))inputs.add(n);
        }
        boolean longer=inputs.size()>3;
        if(inputs.size()<2||longer&&!longDetailsPair(nodes,inputs.size()))return null;
        GeometryField[] pair=new GeometryField[2];
        for(int type=0;type<2;type++){
            int max=type==0?40:160,candidates=0;
            for(AccessibilityNodeInfo input:inputs){
                Rect ib=new Rect();if(!geometryInside(input,viewport,ib))continue;
                String cur=current(input);
                if(cur.length()>max||!exactFieldMetadata(input,type,nodes))continue;
                boolean conflict=false;
                for(AccessibilityNodeInfo other:nodes)if(!other.equals(input)&&textInputRole(other)){
                    Rect ob=new Rect();if(geometryInside(other,viewport,ob)&&Rect.intersects(ib,ob))conflict=true;
                }
                if(conflict)continue;
                for(AccessibilityNodeInfo label:nodes){
                    if(!exactFormLabel(label,type)||label.equals(input))continue;
                    Rect lb=new Rect();if(!geometryInside(label,viewport,lb)
                        ||!FormAssistPolicy.fieldLabelAligned(lb.left,lb.top,lb.right,lb.bottom,ib.left,ib.top,ib.right,ib.bottom))continue;
                    AccessibilityNodeInfo uniqueCounter=null;Rect cb=new Rect();int counters=0;
                    for(AccessibilityNodeInfo counter:nodes){
                        if(counter.equals(label)||!exactCounter(counter,cur.length(),max))continue;
                        Rect b=new Rect();if(!geometryInside(counter,viewport,b)||!FormAssistPolicy.fieldCounterAligned(
                            ib.left,ib.top,ib.right,ib.bottom,b.left,b.top,b.right,b.bottom))continue;
                        counters++;uniqueCounter=counter;cb.set(b);
                    }
                    if(counters>1||longer&&(!writableInput(input)||counters!=1)
                        ||!FormAssistPolicy.fieldRoleShape(type,true,true,input.isMultiLine(),input.getMaxTextLength(),counters==1))continue;
                    candidates++;pair[type]=new GeometryField(input,label,uniqueCounter,ib,lb,cb);
                }
            }
            if(candidates!=1)return null;
        }
        if(pair[0].input.equals(pair[1].input)||(pair[0].counter!=null&&pair[0].counter.equals(pair[1].counter))
            ||pair[0].label.equals(pair[1].label)||Rect.intersects(pair[0].box,pair[1].box))return null;
        return pair;
    }
    /** A second, independent native-semantic pair proof for a real Chrome
     * desktop form with duplicated AX label representations and missing
     * textarea counter. Both native inputs MUST already be visible, writable,
     * and geometrically distinct. No form screenshot/OCR, physical tap,
     * arbitrary position-only match, or guess at a third field. */
    private GeometryField[] pairedVisibleFields(List<AccessibilityNodeInfo> nodes,boolean report){
        int[] diagnostic=new int[6];
        GeometryField[] result=pairedVisibleFieldsInner(nodes,diagnostic);
        if(report)feedback.pairedFormProbe(diagnostic[0],diagnostic[1],diagnostic[2],diagnostic[3],
            diagnostic[4],diagnostic[5],result!=null,SystemClock.elapsedRealtime());
        return result;
    }
    private GeometryField[] pairedVisibleFieldsInner(List<AccessibilityNodeInfo> nodes,int[] diagnostic){
        if(verifiedDocument==null||!smart||verifyOnly||batchNeedsManager)return null;
        Rect viewport=new Rect();verifiedDocument.getBoundsInScreen(viewport);
        if(viewport.isEmpty())return null;
        ArrayList<AccessibilityNodeInfo> inputs=new ArrayList<>();
        int offscreenRights=0;
        for(AccessibilityNodeInfo n:nodes){
            if(n.isPassword())return null;
            if(textInputRole(n)){
                diagnostic[0]++;
                if(auxiliaryDetailsRole(n,nodes))continue;
                // An exact, independently labeled non-visible third role may
                // be excluded for READBACK of the two visible fields only.
                // Revealing it does not authorize a hidden write.
                if(!visible(n)&&explicitCopyrightRole(n,nodes)){offscreenRights++;continue;}
                if(!webScope(n)||!writableInput(n)||!geometryInside(n,viewport,new Rect()))return null;
                inputs.add(n);
            }
        }
        if(offscreenRights>1||offscreenRights==1&&inputs.size()!=2)return null;
        Rect copyrightBox=null;
        boolean longer=inputs.size()>3;
        if(longer&&!longDetailsPair(nodes,inputs.size()))return null;
        if(inputs.size()>=3){
            // Copyright may appear later, but only its old explicit semantic
            // proof may exclude it from the title/description pair.
            List<AccessibilityNodeInfo> copyright=fieldMatches(nodes,2);
            if(copyright.size()!=1||!inputs.remove(copyright.get(0)))return null;
            copyrightBox=new Rect();if(!geometryInside(copyright.get(0),viewport,copyrightBox))return null;
        }
        if(inputs.size()<2||!longer&&inputs.size()!=2)return null;
        GeometryField[] answer=null;
        for(int titleIndex=0;titleIndex<inputs.size();titleIndex++)for(int descIndex=0;descIndex<inputs.size();descIndex++){
            if(titleIndex==descIndex)continue;
            AccessibilityNodeInfo title=inputs.get(titleIndex),desc=inputs.get(descIndex);
            if(offscreenRights==1&&(!FormAssistPolicy.validPack(pending)
                ||!FormAssistPolicy.TITLES[pending].equals(current(title))
                ||!FormAssistPolicy.DESCRIPTIONS[pending].equals(current(desc))))continue;
            if(!exactFieldMetadata(title,0,nodes)||!exactFieldMetadata(desc,1,nodes))continue;
            diagnostic[1]++;
            Rect tb=new Rect(),db=new Rect();
            if(!geometryInside(title,viewport,tb)||!geometryInside(desc,viewport,db)||Rect.intersects(tb,db)
                ||(copyrightBox!=null&&(Rect.intersects(copyrightBox,tb)||Rect.intersects(copyrightBox,db))))continue;
            boolean otherOverlap=false;
            for(AccessibilityNodeInfo n:nodes)if(textInputRole(n)&&!n.equals(title)&&!n.equals(desc)){
                Rect box=new Rect();if(geometryInside(n,viewport,box)&&(Rect.intersects(box,tb)||Rect.intersects(box,db)))otherOverlap=true;
            }
            if(otherOverlap)continue;
            AccessibilityNodeInfo[] fields={title,desc};Rect[] bounds={tb,db};
            GeometryField[] pair=new GeometryField[2];
            boolean[] counters={false,false};int count=0;
            for(int type=0;type<2;type++){
                Rect own=bounds[type],other=bounds[1-type],labelBox=new Rect(),counterBox=new Rect();
                AccessibilityNodeInfo label=null,counter=null;
                int aligned=0,conflicts=0,unmatched=0,proof=0,counterCount=0,counterConflicts=0;
                int max=type==0?40:160,length=current(fields[type]).length();
                if(length>max){count=-1;break;}
                for(AccessibilityNodeInfo n:nodes){
                    if(n.isEditable()||n.isPassword())continue;
                    Rect b=new Rect();boolean inBounds=geometryInside(n,viewport,b);
                    if(exactFormLabel(n,type)){
                        if(!inBounds){if(readable(n))unmatched++;continue;}
                        boolean same=FormAssistPolicy.pairedRowLabel(b.left,b.top,b.right,b.bottom,own.left,own.top,own.right,own.bottom);
                        boolean cross=FormAssistPolicy.pairedRowLabel(b.left,b.top,b.right,b.bottom,other.left,other.top,other.right,other.bottom);
                        if(cross){conflicts++;continue;}
                        if(!same){unmatched++;continue;}
                        aligned++;label=n;labelBox.set(b);proof+=java.util.Objects.hash(n,b,1);
                    }
                    if(inBounds&&exactCounter(n,length,max)){
                        boolean same=FormAssistPolicy.fieldCounterAligned(own.left,own.top,own.right,own.bottom,b.left,b.top,b.right,b.bottom);
                        boolean cross=FormAssistPolicy.fieldCounterAligned(other.left,other.top,other.right,other.bottom,b.left,b.top,b.right,b.bottom);
                        if(cross||!same){counterConflicts++;continue;}
                        counterCount++;counter=n;counterBox.set(b);proof+=java.util.Objects.hash(n,b,2);
                    }
                }
                diagnostic[2+type]=Math.max(diagnostic[2+type],aligned);
                diagnostic[4]|=(counterCount>0?1<<type:0);
                if(!FormAssistPolicy.pairedRowLabels(aligned,conflicts,unmatched)||counterConflicts!=0||counterCount>4){count=-1;break;}
                counters[type]=counterCount>0;
                // All duplicate labels must agree on the same exclusive
                // row. The key covers every corroborating node's bounds.
                int key=java.util.Objects.hash(proof,aligned,counterCount,fields[type].getMaxTextLength(),fields[type].isMultiLine());
                pair[type]=new GeometryField(fields[type],label,counter,own,labelBox,counterBox,key==0?1:key);
                count++;
            }
            if(count!=2||longer&&(!counters[0]||!counters[1])||!FormAssistPolicy.pairedVisibleShape(writableInput(title),writableInput(desc),title.isMultiLine(),desc.isMultiLine(),
                title.getMaxTextLength(),desc.getMaxTextLength(),counters[0],counters[1],tb.left,tb.top,tb.right,tb.bottom,db.left,db.top,db.right,db.bottom))continue;
            diagnostic[5]++;
            if(answer!=null)return null;
            answer=pair;
        }
        return answer;
    }
    /** Refresh all relevant native evidence, then independently reconstruct
     * the pair and compare every identity/geometry proof before writing. */
    private boolean refreshPairedFields(GeometryField[] prior,List<AccessibilityNodeInfo> nodes){
        for(AccessibilityNodeInfo n:nodes){
            if(textInputRole(n)||exactFormLabel(n,0)||exactFormLabel(n,1)
                ||exactCounter(n,current(prior[0].input).length(),40)||exactCounter(n,current(prior[1].input).length(),160)){
                if(!n.refresh())return false;
            }
        }
        GeometryField[] fresh=pairedVisibleFields(nodes,false);
        return fresh!=null&&prior[0].input.equals(fresh[0].input)&&prior[1].input.equals(fresh[1].input)
            &&prior[0].key()==fresh[0].key()&&prior[1].key()==fresh[1].key();
    }
    /** Exact copyright label in this snapshot, including a hidden native
     * role, is sufficient only to reveal that role, not to write it. */
    private boolean explicitCopyrightRole(AccessibilityNodeInfo n,List<AccessibilityNodeInfo> nodes){
        if(!textInputRole(n)||!n.isEnabled()||n.isMultiLine()||!webScope(n)||verifiedDocument==null
            ||n.getWindowId()!=verifiedDocument.getWindowId()||!FormAssistPolicy.CHROME.equals(value(n.getPackageName()))
            ||(n.getMaxTextLength()!=-1&&n.getMaxTextLength()!=50))return false;
        String hint=Build.VERSION.SDK_INT>=26?value(n.getHintText()):"",lt="",ld="";
        AccessibilityNodeInfo linked=n.getLabeledBy();
        try{
            if(linked!=null){
                int k=nodes.indexOf(linked);if(k<0)return false;
                AccessibilityNodeInfo label=nodes.get(k);
                if(label.isPassword()||label.isEditable()||!webScope(label)||label.getWindowId()!=n.getWindowId())return false;
                lt=value(label.getText());ld=value(label.getContentDescription());
            }
        }finally{if(linked!=null)linked.recycle();}
        return FormAssistPolicy.fieldLabelsAllowed(2,hint,value(n.getContentDescription()),lt,ld);
    }
    /** Separate exact visible copyright row (never inferred by input order).
     * Multiple AX representations of the same row are allowed only when all
     * agree, the official length/counter corroborates it and no role overlaps.
     * No OCR or screenshot of the form is used. */
    private GeometryField copyrightGeometry(List<AccessibilityNodeInfo> nodes){
        if(verifiedDocument==null||!smart||verifyOnly||batchNeedsManager)return null;
        Rect viewport=new Rect();verifiedDocument.getBoundsInScreen(viewport);
        GeometryField answer=null;
        for(AccessibilityNodeInfo input:nodes){
            Rect ib=new Rect();
            if(!writableInput(input)||!textInputRole(input)||!geometryInside(input,viewport,ib)
                ||!exactFieldMetadata(input,2,nodes)||current(input).length()>50)continue;
            int aligned=0,unmatched=0,conflicts=0,counters=0,key=0;
            AccessibilityNodeInfo label=null,counter=null;Rect lb=new Rect(),cb=new Rect();
            for(AccessibilityNodeInfo n:nodes){
                if(n.equals(input))continue;
                if(n.isPassword())return null;
                Rect box=new Rect();boolean inside=geometryInside(n,viewport,box);
                if(textInputRole(n)&&inside&&Rect.intersects(ib,box)){conflicts++;continue;}
                if(n.isEditable())continue;
                boolean same=inside&&FormAssistPolicy.pairedRowLabel(box.left,box.top,box.right,box.bottom,
                    ib.left,ib.top,ib.right,ib.bottom);
                if(exactFormLabel(n,2)){
                    if(!same){unmatched++;continue;}
                    label=n;lb.set(box);aligned++;key+=java.util.Objects.hash(n,box,1);
                }
                if(same&&(exactFormLabel(n,0)||exactFormLabel(n,1)))conflicts++;
                if(inside&&exactCounter(n,current(input).length(),50)){
                    if(!FormAssistPolicy.fieldCounterAligned(ib.left,ib.top,ib.right,ib.bottom,box.left,box.top,box.right,box.bottom)){
                        conflicts++;continue;
                    }
                    counter=n;cb.set(box);counters++;key+=java.util.Objects.hash(n,box,2);
                }
            }
            if(!FormAssistPolicy.copyrightRowShape(true,true,input.isMultiLine(),input.getMaxTextLength(),
                counters>0,aligned,conflicts,unmatched,counters))continue;
            if(answer!=null)return null;
            int proof=java.util.Objects.hash(key,aligned,counters,input.getMaxTextLength());
            answer=new GeometryField(input,label,counter,ib,lb,cb,proof==0?1:proof);
        }
        return answer;
    }
    private boolean stableCopyright(GeometryField f,int pack){
        int window=verifiedDocument.getWindowId(),key=f.key();long now=SystemClock.elapsedRealtime();
        copyrightSeenThisScan=true;
        if(copyrightWindow!=window||copyrightPack!=pack||copyrightKey!=key){
            copyrightWindow=window;copyrightPack=pack;copyrightKey=key;copyrightSince=now;return false;
        }
        SaleCheckpoint checkpoint=new SaleCheckpoint(this);
        return FormAssistPolicy.fieldGeometryStable(smart,verifyOnly,true,true,pack,stage,
            checkpoint.uncertain(pack)||checkpoint.observed(pack),approved(this,pack),copyrightSince,now,expires);
    }
    private boolean refreshCopyright(GeometryField prior,List<AccessibilityNodeInfo> nodes){
        if(!verifiedDocument.refresh())return false;
        for(AccessibilityNodeInfo n:nodes)if(textInputRole(n)||exactFormLabel(n,2)||exactFormLabel(n,0)
                ||exactFormLabel(n,1)||exactCounter(n,current(prior.input).length(),50))if(!n.refresh())return false;
        GeometryField fresh=copyrightGeometry(nodes);
        return fresh!=null&&prior.input.equals(fresh.input)&&prior.key()==fresh.key()&&proveGeometryFieldWindow(fresh);
    }
    /** A reveal can only expose an exact native role or exact label. A blur
     * may only clear input focus from the verified description. If the
     * document exposes exactly the already read-back title and description,
     * with neither a copyright role nor a scroll surface, a single native
     * focus request may precede that blur. An exclusive native document scroll
     * may reveal the missing row in a scrollable form; no click, reload or write. */
    private boolean continueCopyright(List<AccessibilityNodeInfo> nodes,AccessibilityNodeInfo[] fields,
            String[] values,int pack,int matching){
        int labels=0,visibleLabels=0,roles=0,hidden=0,focusedRoles=0;
        ArrayList<AccessibilityNodeInfo> roleReveal=new ArrayList<>(),labelReveal=new ArrayList<>();
        for(AccessibilityNodeInfo n:nodes){
            if(textInputRole(n)){roles++;if(n.isFocused())focusedRoles++;if(explicitCopyrightRole(n,nodes)&&!visible(n)){
                hidden++;if(n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN))roleReveal.add(n);
            }}
            if(exactFormLabel(n,2)){
                labels++;if(readable(n))visibleLabels++;
                if(!readable(n)&&n.isEnabled()&&webScope(n)
                    &&n.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN))labelReveal.add(n);
            }
        }
        int bit=1<<pack;boolean usedReveal=(copyrightRevealMask&bit)!=0,usedBlur=(copyrightBlurMask&bit)!=0,usedFocus=(copyrightFocusMask&bit)!=0;
        List<AccessibilityNodeInfo> targets=hidden>0?roleReveal:labelReveal;
        boolean focus=fields[1]!=null&&fields[1].isFocused(),scroll=verifiedDocument.isScrollable()
            &&(verifiedDocument.getActions()&AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)!=0;
        boolean focusAction=fields[1]!=null&&visible(fields[1])&&writableInput(fields[1])
            &&(fields[1].getActions()&AccessibilityNodeInfo.ACTION_FOCUS)!=0;
        feedback.copyrightProbe(roles,labels,visibleLabels,hidden,targets.size(),copyrightGeometry(nodes)==null?0:1,
            focus,scroll,usedReveal,usedBlur,focusAction,usedFocus,(copyrightScrollMask&bit)!=0,SystemClock.elapsedRealtime());
        SaleCheckpoint checkpoint=new SaleCheckpoint(this);
        long now=SystemClock.elapsedRealtime();
        boolean uncertain=checkpoint.uncertain(pack)||checkpoint.observed(pack);
        boolean single=targets.size()==1&&(hidden==1||hidden==0&&labels==1);
        boolean reveal=single&&FormAssistPolicy.copyrightRevealAllowed(smart,verifyOnly,pack,stage,fillRequestedMask,
            matching,uncertain,approved(this,pack),targets.size(),usedReveal,now,expires);
        boolean blur=labels==0&&hidden==0&&focus&&fields[1]!=null
            &&(fields[1].getActions()&AccessibilityNodeInfo.ACTION_CLEAR_FOCUS)!=0
            &&FormAssistPolicy.copyrightRevealAllowed(smart,verifyOnly,pack,stage,fillRequestedMask,
                matching,uncertain,approved(this,pack),1,usedBlur,now,expires);
        if(!reveal&&!blur&&scroll&&continueCopyrightScroll(nodes,fields,values,pack,matching,
                roles,labels,hidden,focusedRoles))return true;
        GeometryField[] focusPair=null;
        if(!reveal&&!blur&&focusAction&&!usedFocus&&roles==2&&labels==0&&hidden==0&&focusedRoles==0&&!scroll){
            GeometryField[] pair=pairedVisibleFields(nodes,false);
            if(pair!=null&&fields[0]!=null&&fields[1]!=null&&fields[0].equals(pair[0].input)&&fields[1].equals(pair[1].input)){
                if(FormAssistPolicy.copyrightFocusAllowed(smart,verifyOnly,pack,stage,fillRequestedMask,matching,
                        uncertain,approved(this,pack),roles,labels,hidden,focusedRoles,scroll,focusAction,true,
                        usedFocus,usedBlur,usedReveal,now,expires)){
                    if(!stableFieldGeometry(pair,pack)){note(AssistFeedback.Step.FIELD_GEOMETRY_WAIT);return true;}
                    focusPair=pair;
                }
            }
        }
        if(!reveal&&!blur&&focusPair==null)return false;
        AccessibilityNodeInfo target=reveal?targets.get(0):fields[1];
        if(!verifiedDocument.refresh()||fields[0]==null||fields[1]==null||!fields[0].refresh()||!fields[1].refresh()
            ||!values[0].equals(current(fields[0]))||!values[1].equals(current(fields[1]))
            ||!target.refresh()||!webScope(target)||target.getWindowId()!=verifiedDocument.getWindowId()
            ||!FormAssistPolicy.CHROME.equals(value(target.getPackageName()))||target.isPassword()||!target.isEnabled()
            ||pending!=pack||!approved(this,pack)||SystemClock.elapsedRealtime()>=expires)return false;
        Rect box=new Rect();fields[1].getBoundsInScreen(box);
        if(box.isEmpty()||proveTapWindow(verifiedDocument.getWindowId(),box.centerX(),box.centerY(),0,2,1,0)!=null)return false;
        if(reveal){
            if((hidden==1&&!explicitCopyrightRole(target,nodes))||(hidden==0&&!exactFormLabel(target,2))
                ||!target.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN))return false;
            copyrightRevealMask|=bit;note(AssistFeedback.Step.COPYRIGHT_REVEAL);
            target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());
        }else if(blur){
            if(!target.isFocused()||(target.getActions()&AccessibilityNodeInfo.ACTION_CLEAR_FOCUS)==0)return false;
            copyrightBlurMask|=bit;note(AssistFeedback.Step.COPYRIGHT_BLUR);
            target.performAction(AccessibilityNodeInfo.ACTION_CLEAR_FOCUS);
        }else{
            if(focusPair==null||!refreshPairedFields(focusPair,nodes)||!proveGeometryFieldWindow(focusPair[1])
                ||!values[0].equals(current(fields[0]))||!values[1].equals(current(fields[1]))
                ||target.isFocused()||!visible(target)||!writableInput(target)
                ||(target.getActions()&AccessibilityNodeInfo.ACTION_FOCUS)==0)return false;
            // No stale focused third role, copyright label or scroll surface.
            for(AccessibilityNodeInfo n:nodes)if(textInputRole(n)||exactFormLabel(n,2)){
                if(!n.refresh()||n.isFocused()||exactFormLabel(n,2))return false;
            }
            if(!verifiedDocument.refresh()||verifiedDocument.isScrollable()||pending!=pack||!approved(this,pack)
                ||SystemClock.elapsedRealtime()>=expires||checkpoint.uncertain(pack)||checkpoint.observed(pack))return false;
            copyrightFocusMask|=bit;note(AssistFeedback.Step.COPYRIGHT_FOCUS);
            // A false result is also a dispatched request; never retry or
            // simulate a tap. Read back actual focus on the next trusted scan.
            target.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        }
        return true;
    }
    /** Only one semantic forward scroll per pack within this consent. Never
     * scroll a nested text field, a different window, or a partially known
     * document. A subsequent scan must rediscover every field independently. */
    private boolean continueCopyrightScroll(List<AccessibilityNodeInfo> nodes,AccessibilityNodeInfo[] fields,
            String[] values,int pack,int matching,int roles,int labels,int hidden,int focusedRoles){
        int bit=1<<pack,scrollSurfaces=0;
        for(AccessibilityNodeInfo n:nodes)if(n.isScrollable()&&(n.getActions()&AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)!=0)scrollSurfaces++;
        SaleCheckpoint state=new SaleCheckpoint(this);
        boolean used=(copyrightScrollMask&bit)!=0,usedFocus=(copyrightFocusMask&bit)!=0,usedReveal=(copyrightRevealMask&bit)!=0;
        boolean docScrollable=visible(verifiedDocument)&&verifiedDocument.isScrollable()
            &&(verifiedDocument.getActions()&AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)!=0;
        // Prove the two exact visible fields before considering a document action.
        GeometryField[] pair=pairedVisibleFields(nodes,false);
        boolean exactPair=pair!=null&&fields[0]!=null&&fields[1]!=null
            &&fields[0].equals(pair[0].input)&&fields[1].equals(pair[1].input);
        if(!FormAssistPolicy.copyrightScrollAllowed(smart,verifyOnly,pack,stage,fillRequestedMask,matching,
                state.uncertain(pack)||state.observed(pack),approved(this,pack),roles,labels,hidden,focusedRoles,
                scrollSurfaces,docScrollable,exactPair,used,usedFocus,usedReveal,SystemClock.elapsedRealtime(),expires))return false;
        if(!stableFieldGeometry(pair,pack)){note(AssistFeedback.Step.FIELD_GEOMETRY_WAIT);return true;}
        if(!verifiedDocument.refresh()||!refreshPairedFields(pair,nodes)||!proveGeometryFieldWindow(pair[1])
                ||!values[0].equals(current(fields[0]))||!values[1].equals(current(fields[1])))return false;
        // Recheck all original document nodes for stale labels, focus, and
        // competing scroll surfaces. No action is dispatched on a failed read.
        int liveRoles=0,liveLabels=0,liveHidden=0,liveFocus=0,liveScroll=0;
        for(AccessibilityNodeInfo n:nodes){
            if(!n.refresh()||!webScope(n)||n.isPassword()||n.getWindowId()!=verifiedDocument.getWindowId())return false;
            if(textInputRole(n)){
                liveRoles++;if(n.isFocused())liveFocus++;
                if(!visible(n)&&explicitCopyrightRole(n,nodes))liveHidden++;
            }
            if(exactFormLabel(n,2))liveLabels++;
            if(n.isScrollable()&&(n.getActions()&AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)!=0)liveScroll++;
        }
        // Recheck the native URL and security indicators from this same
        // snapshot; a change of address or explicit security error stops recovery.
        ArrayList<AccessibilityNodeInfo> browserNodes=new ArrayList<>(scanParents.keySet());
        for(AccessibilityNodeInfo n:browserNodes){
            String id=n.getViewIdResourceName();
            if(("com.android.chrome:id/url_bar".equals(id)||statusId(id)
                    ||"com.android.chrome:id/location_bar_verbose_status".equals(id))&&!n.refresh())return false;
        }
        int markers=detailMarkers(nodes);
        if(pending!=pack||!verifiedDocument.refresh()||!visible(verifiedDocument)||!chromeDocument(verifiedDocument)
                ||verifiedAddress==null||!verifiedAddress.equals(chromeAddress(browserNodes))||(nativeSecurityFlags(browserNodes)&2)!=0
                ||!detailsPage(nodes,markers)||(markers&FormAssistPolicy.EDIT_MARKER)!=0
                ||!refreshPairedFields(pair,nodes)||!values[0].equals(current(fields[0]))||!values[1].equals(current(fields[1]))
                ||!proveGeometryFieldWindow(pair[1])
                ||!FormAssistPolicy.copyrightScrollAllowed(smart,verifyOnly,pack,stage,fillRequestedMask,matching,
                    state.uncertain(pack)||state.observed(pack),approved(this,pack),liveRoles,liveLabels,liveHidden,liveFocus,
                    liveScroll,verifiedDocument.isScrollable()&&(verifiedDocument.getActions()&AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)!=0,
                    true,(copyrightScrollMask&bit)!=0,(copyrightFocusMask&bit)!=0,(copyrightRevealMask&bit)!=0,
                    SystemClock.elapsedRealtime(),expires))return false;
        // A false return is still a dispatched request; never replay it.
        copyrightScrollMask|=bit;clearFieldGeometry();clearCopyrightObservation();
        note(AssistFeedback.Step.COPYRIGHT_SCROLL);
        verifiedDocument.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
        return true;
    }
    private boolean stableFieldGeometry(GeometryField[] pair,int pack){
        int window=verifiedDocument.getWindowId(),key=31*pair[0].key()+pair[1].key();
        long now=SystemClock.elapsedRealtime();
        fieldGeometrySeenThisScan=true;
        boolean same=!fieldGeometryNative&&fieldGeometryWindow==window&&fieldGeometryPack==pack&&fieldGeometryMask==fillRequestedMask&&fieldGeometryKey==key;
        if(!same){clearFieldGeometry();fieldGeometryWindow=window;fieldGeometryPack=pack;fieldGeometryMask=fillRequestedMask;fieldGeometryKey=key;fieldGeometrySince=now;return false;}
        SaleCheckpoint checkpoint=new SaleCheckpoint(this);
        return FormAssistPolicy.fieldGeometryStable(smart,verifyOnly,true,same,pack,stage,checkpoint.uncertain(pack)||checkpoint.observed(pack),
            approved(this,pack),fieldGeometrySince,now,expires);
    }
    private boolean refreshGeometryField(GeometryField f,int type,List<AccessibilityNodeInfo> nodes){
        int max=type==0?40:160;
        if(!f.input.refresh()||!f.label.refresh()||!f.input.isEnabled()||!textInputRole(f.input)
            ||!exactFieldMetadata(f.input,type,nodes)||!exactFormLabel(f.label,type))return false;
        boolean counter=f.counter!=null&&f.counter.refresh()&&exactCounter(f.counter,current(f.input).length(),max);
        if(f.counter!=null&&!counter)return false;
        if(!FormAssistPolicy.fieldRoleShape(type,true,true,f.input.isMultiLine(),f.input.getMaxTextLength(),counter))return false;
        Rect v=new Rect(),r=new Rect();verifiedDocument.getBoundsInScreen(v);
        return geometryInside(f.input,v,r)&&f.box.equals(r)&&geometryInside(f.label,v,r)&&f.labelBox.equals(r)
            &&(f.counter==null||geometryInside(f.counter,v,r)&&f.counterBox.equals(r));
    }
    private boolean proveGeometryFieldWindow(GeometryField f){
        int x=f.box.centerX(),y=f.box.centerY(),competing=0;
        for(AccessibilityNodeInfo n:scanParents.keySet())if(!n.equals(f.input)&&n.isEnabled()
            &&(n.isClickable()||n.isEditable()||(n.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0)){
            Rect bounds=new Rect();n.getBoundsInScreen(bounds);if(bounds.contains(x,y))competing++;
        }
        return proveTapWindow(f.input.getWindowId(),x,y,competing,2,1,0)==null;
    }
    private void fill(List<AccessibilityNodeInfo> nodes,int pack){fill(nodes,pack,false);}
    private void fill(List<AccessibilityNodeInfo> nodes,int pack,boolean structuralMode){
        // Never apply an earlier dispatched mask to a different draft at the same URL.
        if(smart&&fillRequestedMask!=0&&postWriteDocument!=null&&!postWriteScope(pack)){
            note(AssistFeedback.Step.WINDOW_TRANSITION);return;
        }
        int markers=detailMarkers(nodes);
        if((!detailsPage(nodes,markers)&&!(structuralMode&&postTypeStructuralDetails(nodes,pack,markers,false)))
                ||(markers&FormAssistPolicy.EDIT_MARKER)!=0){
            note(FormAssistPolicy.partialDetailsSurface(markers)?AssistFeedback.Step.FORM_PARTIAL:AssistFeedback.Step.PAGE);return;
        }
        if(structuralMode)feedback.clearFormProbe(SystemClock.elapsedRealtime());
        String[] values={FormAssistPolicy.TITLES[pack],FormAssistPolicy.DESCRIPTIONS[pack],FormAssistPolicy.COPYRIGHT};
        AccessibilityNodeInfo[] fields=new AccessibilityNodeInfo[3];
        int present=0,matching=0,occupied=0,ambiguous=0;
        GeometryField[] geometryPair=null;
        boolean geometryUsed=false,pairedUsed=false;
        List<AccessibilityNodeInfo> first=fieldMatches(nodes,0),second=fieldMatches(nodes,1),third=fieldMatches(nodes,2);
        NativeRowField[] rows=null;
        int rowMask=0,rowActionable=0;
        boolean nativePairStable=false;
        if(smart&&(structuralMode||first.isEmpty()||second.isEmpty()||third.isEmpty())
                &&(structuralMode||first.size()<=1&&second.size()<=1&&third.size()<=1)){
            formStructureProbe(nodes);
            rows=nativeRowFields(nodes,true);
            if(structuralMode&&(first.size()>1||second.size()>1||third.size()>1)){
                note(AssistFeedback.Step.FILL_AMBIGUOUS);return;
            }
            if(rows!=null){
                List<List<AccessibilityNodeInfo>> known=java.util.Arrays.asList(first,second,third);
                for(int i=0;i<3;i++)if(rows[i]!=null&&!known.get(i).isEmpty()&&!rows[i].input.equals(known.get(i).get(0))){
                    note(AssistFeedback.Step.FILL_AMBIGUOUS);return;
                }
                boolean useRows=structuralMode||first.isEmpty()||second.isEmpty()||third.isEmpty()&&rows[2]!=null;
                if(useRows){
                    // First independently refresh and reconstruct the exact set.
                    // The first reading is useful as readback feedback; the
                    // second matching observation is still mandatory for actions.
                    FormAssistPolicy.NativeLiveGate gate=nativeLiveGate(rows,nodes,pack);
                    if(gate!=FormAssistPolicy.NativeLiveGate.PASS){nativeLiveBlocked(pack,0,-1,gate);return;}
                    feedback.nativeLiveProbe(0,-1,gate,SystemClock.elapsedRealtime());
                    nativePairStable=stableNativeRows(rows,pack);
                    feedback.nativeRowPairProbe(nativePairStable,cacheFreshThisScan,false,SystemClock.elapsedRealtime());
                    for(int i=0;i<3;i++)if(rows[i]!=null){
                        rowMask|=1<<i;if(nativeRowVisible(rows[i]))rowActionable|=1<<i;
                    }
                    if(first.isEmpty())first=java.util.Collections.singletonList(rows[0].input);
                    if(second.isEmpty())second=java.util.Collections.singletonList(rows[1].input);
                    if(third.isEmpty()&&rows[2]!=null)third=java.util.Collections.singletonList(rows[2].input);
                    feedback.nativeRowSequenceProbe(rowMask,rowActionable,SystemClock.elapsedRealtime());
                }else rows=null;
            }
        }
        if(structuralMode){
            // Hidden structure alone never grants permission to enter legacy
            // geometry/native fallback. Require the exact refreshed row proof.
            if(rowMask==0||first.size()!=1||second.size()!=1||third.size()>1){
                feedback.clearFormProbe(SystemClock.elapsedRealtime());
                if(!recoverFormCache(pack)&&!recoverFormReadback(pack,true))note(AssistFeedback.Step.FORM_PARTIAL);
                return;
            }
            // A third result without independent native row proof remains
            // read-only unavailable in structural-only mode; re-observe it.
            if((rowMask&4)==0)third=java.util.Collections.emptyList();
        }
        if(smart&&(first.isEmpty()||second.isEmpty())&&first.size()<=1&&second.size()<=1){
            geometryPair=geometryFieldPair(nodes);
            if(geometryPair==null){geometryPair=pairedVisibleFields(nodes,true);pairedUsed=geometryPair!=null;}
            if(geometryPair!=null){
                if((!first.isEmpty()&&!first.get(0).equals(geometryPair[0].input))
                    ||(!second.isEmpty()&&!second.get(0).equals(geometryPair[1].input))){
                    note(AssistFeedback.Step.FILL_AMBIGUOUS);return;
                }
                geometryUsed=true;
                feedback.geometryFormProbe(true,geometryPair[0].input.isVisibleToUser(),geometryPair[1].input.isVisibleToUser(),SystemClock.elapsedRealtime());
                if(!stableFieldGeometry(geometryPair,pack)){note(AssistFeedback.Step.FIELD_GEOMETRY_WAIT);return;}
            }else feedback.geometryFormProbe(false,false,false,SystemClock.elapsedRealtime());
        }
        for(int i=0;i<3;i++){
            List<AccessibilityNodeInfo> candidates=i==0?first:i==1?second:third;
            if(geometryUsed&&i<2&&candidates.isEmpty())candidates=java.util.Collections.singletonList(geometryPair[i].input);
            if(candidates.size()>1){ambiguous|=1<<i;continue;}
            if(candidates.isEmpty())continue;
            fields[i]=candidates.get(0);present|=1<<i;
            String cur=current(fields[i]);
            if(values[i].equals(cur))matching|=1<<i;
            else if(!FormAssistPolicy.mayFill(cur,values[i]))occupied|=1<<i;
            for(int j=0;j<i;j++)if(fields[j]!=null&&fields[i].equals(fields[j]))ambiguous|=(1<<i)|(1<<j);
        }
        feedback.formProbe(present,matching,occupied,ambiguous,fillRequestedMask,SystemClock.elapsedRealtime());
        if(!FormAssistPolicy.nativeRowAdvanceAllowed(rowMask!=0,nativePairStable)){
            // Fresh content is reported above without granting permission to
            // reveal, write or enter the verified/complete state.
            if(!resumePostWriteReadback(pack))recoverFormCache(pack);
            note(AssistFeedback.Step.NATIVE_ROW_SECOND_WAIT);return;
        }
        FormAssistPolicy.FillAction plan=FormAssistPolicy.fillPlan(present,matching,occupied,ambiguous,fillRequestedMask);
        if(plan==FormAssistPolicy.FillAction.OCCUPIED){finish(AssistFeedback.Step.OCCUPIED);return;}
        if(plan==FormAssistPolicy.FillAction.AMBIGUOUS){note(AssistFeedback.Step.FILL_AMBIGUOUS);return;}
        if(plan==FormAssistPolicy.FillAction.WAIT_FIELDS){
            if(rows!=null&&revealNativeRow(rows,(present&1)==0?0:1,pack,nodes))return;
            if(recoverFormCache(pack)||recoverFormReadback(pack,true)||(smart&&stage==0&&(requestExpandedTree()||recoverUnknownTree(pack))))return;
            note((present&1)==0?AssistFeedback.Step.FILL_TITLE_MISSING:AssistFeedback.Step.FILL_DESCRIPTION_MISSING);return;
        }
        if(plan==FormAssistPolicy.FillAction.WAIT_READBACK){
            for(int j=0;j<3;j++)if((fillRequestedMask&(1<<j))!=0&&(matching&(1<<j))==0&&revealNativeRow(rows,j,pack,nodes))return;
            if(!recoverFormCache(pack)&&!recoverFormReadback(pack,true))note(AssistFeedback.Step.FILL_VERIFY_WAIT);return;
        }
        if(plan==FormAssistPolicy.FillAction.WAIT_COPYRIGHT){
            if(revealNativeRow(rows,2,pack,nodes))return;
            if(!structuralMode&&continueCopyright(nodes,fields,values,pack,matching))return;
            if(!recoverFormCache(pack)&&!recoverFormReadback(pack,true))note(AssistFeedback.Step.FILL_COPYRIGHT_WAIT);return;
        }
        if(plan==FormAssistPolicy.FillAction.VERIFIED){
            if(smart){
                boolean firstVerified=!formReadbackVerified;
                stage=2;formReadbackVerified=true;note(AssistFeedback.Step.FILL_VERIFIED);
                // Notify only once per pack, in Chrome, when the owner needs
                // to take over for Save. No automatic Save or submission.
                if(firstVerified)Toast.makeText(this,AssistFeedback.Step.FILL_VERIFIED.message,Toast.LENGTH_LONG).show();
            }
            else finish(AssistFeedback.Step.FILL_VERIFIED);
            return;
        }
        int i=plan==FormAssistPolicy.FillAction.WRITE_TITLE?0:plan==FormAssistPolicy.FillAction.WRITE_DESCRIPTION?1:2;
        if(!approved(this,pack)){finish(AssistFeedback.Step.ZIP_EXPIRED);return;}
        if(SystemClock.elapsedRealtime()>=expires){finish(AssistFeedback.Step.EXPIRED);return;}
        // Refresh the exact field and confirm the same live Chrome document
        // immediately before a write. A changed field gets a fresh scan only.
        AccessibilityNodeInfo field=fields[i];
        boolean rowUsed=!geometryUsed&&rows!=null&&rows[i]!=null&&rows[i].input.equals(field);
        FormAssistPolicy.NativeRowAction rowAction=FormAssistPolicy.nativeRowAction(plan,rowMask,rowActionable,rowMask!=0);
        if(rowAction==FormAssistPolicy.NativeRowAction.WAIT||rowAction!=FormAssistPolicy.NativeRowAction.NORMAL&&!rowUsed){
            clearFieldGeometry();note(AssistFeedback.Step.FIELD_GEOMETRY_WAIT);return;
        }
        if(rowUsed){
            if(rowAction==FormAssistPolicy.NativeRowAction.REVEAL){
                if(focusNativeNextRow(rows,i,pack,nodes,present,matching,occupied,ambiguous))return;
                if(!revealNativeRow(rows,i,pack,nodes)&&!recoverFormCache(pack))note(AssistFeedback.Step.FIELD_GEOMETRY_BLOCKED);
                return;
            }
            FormAssistPolicy.NativeLiveGate gate=nativeLiveGate(rows,nodes,pack);
            if(gate==FormAssistPolicy.NativeLiveGate.PASS
                    &&(rowAction!=FormAssistPolicy.NativeRowAction.WRITE||!nativeRowVisible(rows[i])))
                gate=FormAssistPolicy.NativeLiveGate.TARGET;
            if(gate!=FormAssistPolicy.NativeLiveGate.PASS){nativeLiveBlocked(pack,2,i,gate);return;}
            for(int j=0;j<3;j++)if((matching&(1<<j))!=0&&rows[j]!=null&&!values[j].equals(current(rows[j].input))){
                nativeLiveBlocked(pack,2,i,FormAssistPolicy.NativeLiveGate.READBACK);return;
            }
            // The exact same live Chrome document and exclusive window at
            // the field center are required, without taps or hidden writes.
            if(!nativeRowWindow(rows[i],nodes)){nativeLiveBlocked(pack,2,i,FormAssistPolicy.NativeLiveGate.WINDOW);return;}
        }else if(rowMask!=0){
            // Even a legacy native third field must not advance on stale
            // structural title/description readback.
            FormAssistPolicy.NativeLiveGate gate=nativeLiveGate(rows,nodes,pack);
            if(gate!=FormAssistPolicy.NativeLiveGate.PASS){nativeLiveBlocked(pack,2,i,gate);return;}
            for(int j=0;j<3;j++)if((matching&(1<<j))!=0&&rows[j]!=null&&!values[j].equals(current(rows[j].input))){
                nativeLiveBlocked(pack,2,i,FormAssistPolicy.NativeLiveGate.READBACK);return;
            }
        }
        if(i==2&&!rowUsed&&nativeFieldMatches(nodes,2).isEmpty()){
            GeometryField rights=copyrightGeometry(nodes);
            if(rights==null||!rights.input.equals(field)||!stableCopyright(rights,pack)){
                note(AssistFeedback.Step.COPYRIGHT_GEOMETRY_WAIT);return;
            }
            if(!refreshCopyright(rights,nodes)){
                clearCopyrightObservation();note(AssistFeedback.Step.FIELD_GEOMETRY_BLOCKED);return;
            }
        }
        if(geometryUsed){
            if(!verifiedDocument.refresh()||(pairedUsed?!refreshPairedFields(geometryPair,nodes):
                (!refreshGeometryField(geometryPair[0],0,nodes)||!refreshGeometryField(geometryPair[1],1,nodes)))
                ||(i<2&&!proveGeometryFieldWindow(geometryPair[i]))
                ||pending!=pack||!approved(this,pack)||SystemClock.elapsedRealtime()>=expires
                ||new SaleCheckpoint(this).uncertain(pack)||new SaleCheckpoint(this).observed(pack)){
                clearFieldGeometry();note(AssistFeedback.Step.FIELD_GEOMETRY_BLOCKED);return;
            }
            // Recheck all previously matched text after refreshing both exact
            // geometry-backed fields; never advance a stale readback.
            for(int j=0;j<2;j++)if((matching&(1<<j))!=0&&!values[j].equals(current(geometryPair[j].input))){
                clearFieldGeometry();note(AssistFeedback.Step.FILL_VERIFY_WAIT);return;
            }
            if(i<2&&!visible(field)){
                // A geometry-backed but invisible field may only be exposed
                // via the native semantic Show-on-screen action. No hidden write.
                int bit=1<<(pack*2+i);
                if((fieldRevealMask&bit)==0&&Build.VERSION.SDK_INT>=23
                    &&field.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN)){
                    fieldRevealMask|=bit;clearFieldGeometry();
                    field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());
                    note(AssistFeedback.Step.FIELD_GEOMETRY_REVEAL);
                }else note(AssistFeedback.Step.FIELD_GEOMETRY_BLOCKED);
                return;
            }
            if(i<2&&!writableInput(field)){
                int bit=1<<(pack*2+i);
                SaleCheckpoint checkpoint=new SaleCheckpoint(this);
                if(FormAssistPolicy.fieldFocusAllowed(visible(field),textInputRole(field),writableInput(field),
                    (field.getActions()&AccessibilityNodeInfo.ACTION_FOCUS)!=0,field.isFocused(),(fieldFocusMask&bit)!=0,
                    checkpoint.uncertain(pack)||checkpoint.observed(pack),approved(this,pack),SystemClock.elapsedRealtime(),expires)){
                    fieldFocusMask|=bit;clearFieldGeometry();
                    // Focus the exact visible editable role only; no click,
                    // clipboard or typing until a fresh writable proof exists.
                    field.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                    note(AssistFeedback.Step.FIELD_FOCUS_REQUESTED);
                }else if(!recoverFormCache(pack))note(AssistFeedback.Step.FIELD_GEOMETRY_BLOCKED);
                return;
            }
        }
        if(field==null||!field.refresh()||!visible(field)||!field.isEditable()||field.isPassword()
                ||(field.getActions()&AccessibilityNodeInfo.ACTION_SET_TEXT)==0
                ||!FormAssistPolicy.CHROME.equals(value(field.getPackageName()))
                ||verifiedDocument==null||field.getWindowId()!=verifiedDocument.getWindowId()){
            if(rowUsed)nativeLiveBlocked(pack,3,i,FormAssistPolicy.NativeLiveGate.TARGET);
            else if(!recoverFormReadback(pack,true))note(AssistFeedback.Step.FILL_TREE_RECHECK);
            return;
        }
        if(rowUsed){
            FormAssistPolicy.NativeLiveGate gate=!nativeRowVisible(rows[i])?FormAssistPolicy.NativeLiveGate.TARGET
                :!nativeRowWindow(rows[i],nodes)?FormAssistPolicy.NativeLiveGate.WINDOW:FormAssistPolicy.NativeLiveGate.PASS;
            if(gate!=FormAssistPolicy.NativeLiveGate.PASS){nativeLiveBlocked(pack,3,i,gate);return;}
            feedback.nativeLiveProbe(3,i,gate,SystemClock.elapsedRealtime());
        }
        String refreshed=current(field);
        if(values[i].equals(refreshed)){
            // A changed target may already match after a prior or manual
            // action; read it again rather than sending a redundant write.
            if(rowUsed)nativeLiveBlocked(pack,3,i,FormAssistPolicy.NativeLiveGate.READBACK);
            else note(AssistFeedback.Step.FILL_VERIFY_WAIT);
            return;
        }
        if(!FormAssistPolicy.mayFill(refreshed,values[i])){finish(AssistFeedback.Step.OCCUPIED);return;}
        AccessibilityNodeInfo live;
        if(rowUsed){
            Rect actual=new Rect();field.getBoundsInScreen(actual);
            live=actual.isEmpty()?null:currentNativeRootAt(actual.centerX(),actual.centerY(),Math.min(expires,SystemClock.elapsedRealtime()+4500));
        }else{
            live=safeActiveRoot(false);
            if(live==null)live=recoverForegroundRoot(FormAssistPolicy.CHROME,false);
        }
        boolean sameRoot=live!=null&&live.getWindowId()==verifiedDocument.getWindowId()
                &&FormAssistPolicy.CHROME.equals(value(live.getPackageName()));
        if(live!=null)live.recycle();
        if(!sameRoot||pending!=pack||!approved(this,pack)||SystemClock.elapsedRealtime()>=expires){
            if(rowUsed)nativeLiveBlocked(pack,3,i,!sameRoot?FormAssistPolicy.NativeLiveGate.ROOT:FormAssistPolicy.NativeLiveGate.AUTHORIZATION);
            else if(!recoverFormReadback(pack,true))note(AssistFeedback.Step.FILL_TREE_RECHECK);
            return;
        }
        // One exact empty field per fresh verified snapshot. Mark before dispatch;
        // the next write is blocked until the requested text is actually read back.
        // No automatic Save, consent/terms, submission or other unknown fields.
        stage=2;fillRequestedMask|=1<<i;
        Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,values[i]);
        note(i==0?AssistFeedback.Step.FILL_TITLE_REQUESTED:i==1?AssistFeedback.Step.FILL_DESCRIPTION_REQUESTED:AssistFeedback.Step.FILL_COPYRIGHT_REQUESTED);
        boolean accepted=field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b);
        if(!accepted){
            // Android's false result does not prove the request had no effect.
            // Preserve the requested bit; wait read-only, never replay the write.
            note(AssistFeedback.Step.FILL_ACTION_READBACK);
        }
        // Update the REQUEST count immediately, never the matching count from
        // a dispatch. The next independent native read proves the actual text.
        feedback.formProbe(present,matching,occupied,ambiguous,fillRequestedMask,SystemClock.elapsedRealtime());
        feedback.nativeDispatchProbe(i,accepted,SystemClock.elapsedRealtime());
        clearFieldGeometry();
        // Prime the bounded fresh-cache pair for the NEW requested mask,
        // instead of waiting until a stale/unstable tree reaches fillPlan.
        if(smart&&!verifyOnly){
            rememberPostWriteScope(pack);
            recoverFormCache(pack);
        }
        scheduleScan();
    }
    private static boolean inWebTree(AccessibilityNodeInfo node){
        AccessibilityNodeInfo parent=AccessibilityNodeInfo.obtain(node);
        try{
            for(int level=0;parent!=null&&level<=FormAssistPolicy.MAX_DEPTH;level++){
                if(!FormAssistPolicy.CHROME.equals(value(parent.getPackageName())))return false;
                if("android.webkit.WebView".equals(value(parent.getClassName())))return true;
                AccessibilityNodeInfo next=parent.getParent();parent.recycle();parent=next;
            }
            return false;
        }finally{if(parent!=null)parent.recycle();}
    }
    /** Chrome exposes some button labels as static children of the actual control.
     * Resolve only one immediate parent inside the verified web tree, with a small,
     * fully traversed subtree and no competing action/text. Never use coordinates. */
    private AccessibilityNodeInfo uniqueChromeAction(List<AccessibilityNodeInfo> nodes,String a,String b){
        List<AccessibilityNodeInfo> actions=chromeActions(nodes,a,b);
        return actions.size()==1?actions.get(0):null;
    }
    /** Original nodes may lack a live parent after Chrome flattens its tree.
     * The complete verified snapshot is authoritative for those nodes; copied
     * scoped card nodes still require their own web ancestry. */
    private boolean webScope(AccessibilityNodeInfo n){
        return scanParents.containsKey(n)?verifiedDocument!=null&&snapshotWithin(n,verifiedDocument):inWebTree(n);
    }
    private static boolean readLabel(AccessibilityNodeInfo n,String a,String b){
        return readable(n)&&(FormAssistPolicy.actionLabel(value(n.getText()),a,b)||FormAssistPolicy.actionLabel(value(n.getContentDescription()),a,b));
    }
    private static boolean hasReadableLabel(List<AccessibilityNodeInfo> nodes,String a,String b){
        for(AccessibilityNodeInfo n:nodes)if(readLabel(n,a,b))return true;
        return false;
    }
    private List<AccessibilityNodeInfo> chromeActions(List<AccessibilityNodeInfo> nodes,String a,String b){
        ArrayList<AccessibilityNodeInfo> result=new ArrayList<>();
        for(AccessibilityNodeInfo n:nodes){
            if(!readLabel(n,a,b))continue;
            AccessibilityNodeInfo candidate=null;
            if(webScope(n)&&visible(n)&&n.isClickable()&&!n.isEditable()&&(n.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0)candidate=n;
            else if(scanParents.containsKey(n)){
                AccessibilityNodeInfo parent=scanParents.get(n);
                for(int depth=0;parent!=null&&depth<3;depth++,parent=scanParents.get(parent)){
                    if(!nodes.contains(parent)||parent.isEditable()||!webScope(parent))break;
                    if(parent.isClickable()||(parent.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0){
                        if(visible(parent)&&isolatedControl(parent,n,a,b))candidate=parent;
                        break;
                    }
                }
            }else{
                AccessibilityNodeInfo parent=n.getParent();
                try{
                    for(int depth=0;parent!=null&&depth<3;depth++){
                        int index=nodes.indexOf(parent);
                        if(index<0||parent.isEditable()||!webScope(parent))break;
                        AccessibilityNodeInfo target=nodes.get(index);
                        if(target.isClickable()||(target.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0){
                            if(visible(target)&&isolatedControl(target,n,a,b))candidate=target;
                            break;
                        }
                        AccessibilityNodeInfo next=parent.getParent();parent.recycle();parent=next;
                    }
                }finally{if(parent!=null)parent.recycle();}
            }
            if(candidate!=null&&!result.contains(candidate))result.add(candidate);
        }
        return result;
    }
    private boolean isolatedControl(AccessibilityNodeInfo target,AccessibilityNodeInfo label,String a,String b){
        ArrayList<AccessibilityNodeInfo> local=new ArrayList<>();
        boolean snapshot=scanParents.containsKey(target)&&scanParents.containsKey(label);
        try{
            if(snapshot){
                if(!webScope(target)||!snapshotWithin(label,target))return false;
                for(AccessibilityNodeInfo n:scanParents.keySet())if(snapshotWithin(n,target)){
                    local.add(n);if(local.size()>8)return false;
                }
            }else if(!collectCard(AccessibilityNodeInfo.obtain(target),local,0)||!local.contains(label))return false;
            int labels=0,otherText=0,otherActions=0;
            for(AccessibilityNodeInfo n:local){
                if(n.isPassword()||n.isEditable())return false;
                if(!n.equals(target)&&readLabel(n,a,b))labels++;
                for(String text:new String[]{value(n.getText()),value(n.getContentDescription())})
                    if(!FormAssistPolicy.actionDecoration(text,a,b)&&!FormAssistPolicy.actionLabel(text,a,b))otherText++;
                if(!n.equals(target)&&((n.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0||n.isClickable()))otherActions++;
            }
            return FormAssistPolicy.isolatedAction(true,visible(target)&&target.isClickable()&&(target.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0,
                target.isEditable(),local.size(),labels,otherText,otherActions);
        }finally{if(!snapshot)for(AccessibilityNodeInfo n:local)n.recycle();}
    }
    static boolean approved(android.content.Context ctx,int pack){
        if(!FormAssistPolicy.validPack(pack))return false;
        File[] files=ApprovedZipProvider.activeFiles(ctx,System.currentTimeMillis());
        int count=0;
        for(File f:files)if(ApprovedZipProvider.active(f,System.currentTimeMillis())
            &&f.getName().substring(33).equals(FormAssistPolicy.FILES[pack]))count++;
        return count==1;
    }
    private static final class CountGroup {
        final AccessibilityNodeInfo desired;final boolean checked;
        CountGroup(AccessibilityNodeInfo desired,boolean checked){this.desired=desired;this.checked=checked;}
    }
    /** Recognize the five standard sticker count choices only as one isolated
     * group of exact labelled native-accessibility web radio controls. A text
     * label may be a child, but never infer from ordering or screen position. */
    private CountGroup countGroup(List<AccessibilityNodeInfo> nodes,int desired){
        AccessibilityNodeInfo[] options=new AccessibilityNodeInfo[5];
        int mask=0,checked=0;
        for(AccessibilityNodeInfo n:nodes)if(visible(n)&&webScope(n)){
            int count=FormAssistPolicy.displayCount(value(n.getText()),value(n.getContentDescription()));
            int bit=FormAssistPolicy.countOptionBit(count);
            if(bit==0)continue;
            AccessibilityNodeInfo cur=n;
            for(int depth=0;cur!=null&&depth<4&&webScope(cur);cur=scanParents.get(cur),depth++){
                if(cur.isEditable()||cur.isPassword())break;
                if(!cur.isCheckable())continue;
                if(!visible(cur)||!cur.isClickable()||(cur.getActions()&AccessibilityNodeInfo.ACTION_CLICK)==0)return null;
                int i=Integer.numberOfTrailingZeros(bit);
                if(options[i]!=null&&!options[i].equals(cur))return null;
                if(options[i]==null){options[i]=cur;mask|=bit;if(cur.isChecked())checked++;}
                break;
            }
        }
        if(mask!=31||checked!=1)return null;
        AccessibilityNodeInfo group=scanParents.get(options[0]);
        for(int depth=0;group!=null&&depth<6;group=scanParents.get(group),depth++){
            List<AccessibilityNodeInfo> local=VerifiedCardScope.selectBounded(scanParents,verifiedDocument,group,options[0],8,64,false);
            if(local==null)return null;
            boolean containsAll=true,isolated=true;
            for(AccessibilityNodeInfo option:options)containsAll&=local.contains(option);
            if(!containsAll)continue;
            for(AccessibilityNodeInfo n:local)if(visible(n)){
                boolean intended=false;
                for(AccessibilityNodeInfo option:options)if(option.equals(n)){intended=true;break;}
                if(!intended&&(n.isEditable()||n.isCheckable()||n.isClickable()||(n.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0))isolated=false;
            }
            if(FormAssistPolicy.countGroupAllowed(mask,options.length,checked,isolated)){
                AccessibilityNodeInfo target=options[Integer.numberOfTrailingZeros(FormAssistPolicy.countOptionBit(desired))];
                return new CountGroup(target,target.isChecked());
            }
            return null;
        }
        return null;
    }
    private static final class UploadEditor {
        AccessibilityNodeInfo button;
        CountGroup group;
        boolean selected,emptyUploads;
        AssistFeedback.Step failure;
    }
    /** Shared read-only proof, on both the original and independently recaptured
     * official editor. A preexisting upload or another product is never selected. */
    private UploadEditor inspectUploadEditor(List<AccessibilityNodeInfo> nodes,int pack){
        UploadEditor result=new UploadEditor();
        String title=FormAssistPolicy.TITLES[pack];
        int markers=detailMarkers(nodes);
        boolean details=detailsPage(nodes,markers)||FormAssistPolicy.partialDetailsSurface(markers);
        if((markers&FormAssistPolicy.EDIT_MARKER)==0||details){result.failure=AssistFeedback.Step.PAGE;return result;}
        int titles=0,editing=0,counts=0,otherCounts=0,interactiveCounts=0,selectedCounts=0,selectedDesired=0;
        boolean other=false,uploadConflict=false;
        int uploadCountNodes=0,uploadCount=UploadReadbackPolicy.UNKNOWN;
        for(AccessibilityNodeInfo n:nodes){
            if(readable(n)&&!n.isEditable()){
                int shown=UploadReadbackPolicy.nodeCount(value(n.getText()),value(n.getContentDescription()));
                if(shown==UploadReadbackPolicy.CONFLICT)uploadConflict=true;
                else if(shown>=0){uploadCountNodes++;uploadCount=shown;}
            }
            if(!visible(n))continue;
            if(exact(n,title))titles++;
            if(exact(n,"編輯中")||exact(n,"Editing"))editing++;
            int displayCount=FormAssistPolicy.displayCount(value(n.getText()),value(n.getContentDescription()));
            if(displayCount!=0){
                if(displayCount==FormAssistPolicy.COUNTS[pack])counts++;else otherCounts++;
                if(n.isCheckable()||n.isSelected()){
                    interactiveCounts++;
                    if(n.isChecked()||n.isSelected()){selectedCounts++;if(displayCount==FormAssistPolicy.COUNTS[pack])selectedDesired++;}
                }
            }
            if(otherCardSeries(n,pack))other=true;
        }
        boolean existingUploads=!UploadReadbackPolicy.dispatchUploadCountAllowed(uploadCountNodes,uploadConflict,uploadCount);
        result.emptyUploads=!existingUploads&&uploadCountNodes==1&&uploadCount==0;
        if(!UploadReadbackPolicy.dispatchEditorEvidence(pack,true,details,titles,editing,other,existingUploads)){
            result.failure=existingUploads?AssistFeedback.Step.EXISTING_UPLOAD_SCREEN:AssistFeedback.Step.DRAFT;return result;
        }
        result.button=uniqueChromeAction(nodes,"上傳壓縮檔","Upload ZIP File");
        if(result.button==null){result.failure=AssistFeedback.Step.UPLOAD_BUTTON;return result;}
        result.group=countGroup(nodes,FormAssistPolicy.COUNTS[pack]);
        result.selected=result.group!=null?result.group.checked:FormAssistPolicy.countEvidenceAllowed(counts,otherCounts,interactiveCounts,selectedCounts,selectedDesired);
        return result;
    }
    /** Independent bounded full-tree capture for immediate native reproof. Never
     * stitch original nodes with a fresh editor or accept an incomplete tree. */
    private NativeRowCapture.Result collectUploadRecheck(AccessibilityNodeInfo root,List<AccessibilityNodeInfo> out,
            int window,long deadline,boolean normalCache){
        return NativeRowCapture.capture(root,out,scanParents,captureNodeLimit,FormAssistPolicy.MAX_DEPTH,
            new NativeRowCapture.Access<AccessibilityNodeInfo>(){
                public boolean current(){return SystemClock.elapsedRealtime()<deadline;}
                public boolean inScope(AccessibilityNodeInfo n){return sameNativeChromeWindow(n,window);}
                public int childCount(AccessibilityNodeInfo n){return n.getChildCount();}
                public AccessibilityNodeInfo child(AccessibilityNodeInfo n,int index){
                    return !normalCache&&Build.VERSION.SDK_INT>=33?n.getChild(index,0):n.getChild(index);
                }
            });
    }
    /** Re-use the native shell route and then independently re-read the WHOLE
     * editor. Refreshing a button alone cannot prove current title, count choice,
     * empty/upload state or absence of another product. No old snapshot can
     * authorize an upload once the fresh page differs. */
    private boolean liveUploadControl(AccessibilityNodeInfo control,int pack,UploadEditor original,boolean chooseCount){
        if(control==null||verifiedDocument==null||verifiedAddress==null||!visible(control)||!webScope(control))return false;
        Rect old=new Rect(),fresh=new Rect(),viewport=new Rect();
        control.getBoundsInScreen(old);verifiedDocument.getBoundsInScreen(viewport);
        if(old.isEmpty()||viewport.isEmpty()||freshNativeRowSurface(old)!=FormAssistPolicy.NativeLiveGate.PASS)return false;
        if(!control.refresh()||!visible(control)||!control.isClickable()||
                (control.getActions()&AccessibilityNodeInfo.ACTION_CLICK)==0||
                !sameNativeChromeWindow(control,verifiedDocument.getWindowId()))return false;
        control.getBoundsInScreen(fresh);
        if(!old.equals(fresh)||proveTapWindow(control.getWindowId(),fresh.centerX(),fresh.centerY(),0,2,1,0,true)!=null)return false;
        int window=verifiedDocument.getWindowId();
        long deadline=Math.min(expires,SystemClock.elapsedRealtime()+8000);
        AccessibilityNodeInfo root=currentNativeRootAt(old.centerX(),old.centerY(),deadline);
        if(root==null)return false;
        ArrayList<AccessibilityNodeInfo> all=new ArrayList<>();
        java.util.IdentityHashMap<AccessibilityNodeInfo,AccessibilityNodeInfo> prior=new java.util.IdentityHashMap<>(scanParents);
        try{
            scanParents.clear();
            if(!sameNativeChromeWindow(root,window)||!root.refresh())return false;
            AccessibilityNodeInfo originalDocument=verifiedDocument;
            String originalAddress=verifiedAddress;
            NativeRowCapture.Result capture=collectUploadRecheck(root,all,window,deadline,false);
            feedback.uploadCaptureProbe(capture==NativeRowCapture.Result.COMPLETE,false, false,SystemClock.elapsedRealtime());
            // The Android provider may lose one child even after a valid shell.
            // Discard ALL old nodes and obtain a new, refreshed root in the
            // original window/deadline. Only a missing child may retry once;
            // a conflicting, changed, incomplete or expired editor is never proof.
            SaleCheckpoint currentState=new SaleCheckpoint(this);
            if(Build.VERSION.SDK_INT>=33&&NativeRowCapture.retryAllowed(
                    capture==NativeRowCapture.Result.MISSING_CHILD,!cacheDisabledThisScan,
                    !nativeRootContradictionThisScan,originalDocument==verifiedDocument&&originalAddress.equals(verifiedAddress),
                    pending==pack&&!verifyOnly&&approved(this,pack)&&!currentState.uncertain(pack)&&!currentState.observed(pack)
                        &&FormAssistPolicy.smartUploadReadbackAllowed(smart,navigationStage,fillRequestedMask,formReadbackVerified),
                    SystemClock.elapsedRealtime(),deadline)){
                for(AccessibilityNodeInfo node:all)node.recycle();
                all.clear();scanParents.clear();root=null;
                feedback.uploadCaptureProbe(false,true,false,SystemClock.elapsedRealtime());
                try{if(!clearCache())return false;}catch(RuntimeException ignored){return false;}
                root=currentNativeRootAt(old.centerX(),old.centerY(),deadline);
                if(root==null||!sameNativeChromeWindow(root,window)||!root.refresh())return false;
                capture=collectUploadRecheck(root,all,window,deadline,true);
                feedback.uploadCaptureProbe(false,true,capture==NativeRowCapture.Result.COMPLETE,SystemClock.elapsedRealtime());
            }
            if(capture!=NativeRowCapture.Result.COMPLETE)return false;
            AccessibilityNodeInfo web=uniqueWebView(all);
            int documents=0;boolean blocked=false;
            for(AccessibilityNodeInfo n:all){
                if(chromeDocument(n))documents++;
                String id=n.getViewIdResourceName();
                if(id!=null&&nativeChrome(n)&&(id.startsWith("com.android.chrome:id/page_info_")
                        ||"com.android.chrome:id/app_menu_list".equals(id)))blocked=true;
            }
            Rect bounds=new Rect();
            boolean sameDocument=web!=null&&web.equals(verifiedDocument)&&web.refresh()&&sameNativeChromeWindow(web,window)&&chromeDocument(web);
            if(sameDocument)web.getBoundsInScreen(bounds);
            sameDocument=sameDocument&&viewport.equals(bounds)&&!bounds.isEmpty();
            String address=chromeAddress(all);
            if(!FormAssistPolicy.liveNativeShellAllowed(true,documents,sameDocument?1:0,verifiedAddress,address,
                    nativeSecurityFlags(all),verifiedPanelThisScan,blocked,SystemClock.elapsedRealtime(),deadline))return false;
            ArrayList<AccessibilityNodeInfo> page=new ArrayList<>();
            for(AccessibilityNodeInfo n:all)if(snapshotWithin(n,web))page.add(n);
            UploadEditor current=inspectUploadEditor(page,pack);
            if(current.failure!=null)return false;
            AccessibilityNodeInfo target=chooseCount&&current.group!=null?current.group.desired:chooseCount?null:current.button;
            if(target==null||!target.equals(control)||!target.refresh()||!visible(target)||!target.isClickable()
                    ||(target.getActions()&AccessibilityNodeInfo.ACTION_CLICK)==0||!webScope(target))return false;
            // An isolated count group must still have the same current choice.
            if(current.group!=null&&(!current.group.desired.refresh()||!current.group.desired.isCheckable()
                    ||current.group.desired.isChecked()!=current.group.checked))return false;
            Rect targetBox=new Rect();target.getBoundsInScreen(targetBox);
            boolean currentWindow=readExactNativeWindow(window,old.centerX(),old.centerY(),false,deadline).proven;
            SaleCheckpoint state=new SaleCheckpoint(this);
            boolean authorized=pending==pack&&approved(this,pack)&&!state.uncertain(pack)&&!state.observed(pack)&&!verifyOnly;
            return UploadReadbackPolicy.dispatchControlRecheck(sameDocument,target.equals(control),old.equals(targetBox),
                    original.selected==current.selected&&(original.group==null)==(current.group==null),
                    original.emptyUploads==current.emptyUploads,current.selected,
                    chooseCount,current.emptyUploads,current.group!=null,currentWindow,authorized,SystemClock.elapsedRealtime(),deadline);
        }finally{
            if(all.isEmpty()&&root!=null)root.recycle();
            for(AccessibilityNodeInfo n:all)n.recycle();
            scanParents.clear();scanParents.putAll(prior);
        }
    }
    private void launchPicker(List<AccessibilityNodeInfo> nodes,int pack){
        if(!FormAssistPolicy.smartUploadReadbackAllowed(smart,navigationStage,fillRequestedMask,formReadbackVerified)){
            note(AssistFeedback.Step.FORM_UPLOAD_READBACK_REQUIRED);return;
        }
        SaleCheckpoint state=new SaleCheckpoint(this);
        if(state.observed(pack)){finish(AssistFeedback.Step.REVIEW_OBSERVED);return;}
        if(state.uncertain(pack)){finish(AssistFeedback.Step.UPLOAD_UNCERTAIN);return;}
        UploadEditor editor=inspectUploadEditor(nodes,pack);
        if(editor.failure!=null){note(editor.failure);return;}
        if(!approved(this,pack)){finish(AssistFeedback.Step.ZIP_EXPIRED);return;}
        AccessibilityNodeInfo button=editor.button;
        CountGroup group=editor.group;
        if(!editor.selected){
            // Only a newly opened, fully read-back form in this same arm, and
            // positive empty-upload evidence may change the count. Existing
            // drafts or unknown upload state are never resized automatically.
            long now=SystemClock.elapsedRealtime();
            if(FormAssistPolicy.newCountChoiceAllowed(smart,formReadbackVerified,navigationStage,stage,countChoiceRequested,
                    editor.emptyUploads,group!=null,state.uncertain(pack)||state.observed(pack),approved(this,pack),now,expires)){
                AccessibilityNodeInfo choice=group.desired;
                if(!choice.refresh()||!visible(choice)||!choice.isCheckable()||choice.isChecked()||!choice.isClickable()
                        ||(choice.getActions()&AccessibilityNodeInfo.ACTION_CLICK)==0){note(AssistFeedback.Step.COUNT_VERIFY_WAIT);return;}
                if(!liveUploadControl(choice,pack,editor,true)){note(AssistFeedback.Step.UPLOAD_EDITOR_RECHECK);return;}
                if(!choice.refresh()||!choice.isCheckable()||choice.isChecked()
                        ||!visible(choice)||!FormAssistPolicy.newCountChoiceAllowed(smart,formReadbackVerified,navigationStage,stage,countChoiceRequested,
                            editor.emptyUploads,true,state.uncertain(pack)||state.observed(pack),approved(this,pack),SystemClock.elapsedRealtime(),expires)){
                    note(AssistFeedback.Step.COUNT_VERIFY_WAIT);return;
                }
                countChoiceRequested=true;note(AssistFeedback.Step.COUNT_REQUESTED);
                choice.performAction(AccessibilityNodeInfo.ACTION_CLICK); // false also requires readback; never repeat
            }else note(countChoiceRequested?AssistFeedback.Step.COUNT_VERIFY_WAIT:AssistFeedback.Step.COUNT_OWNER_CHECK);
            return;
        }
        // Revalidate the unique upload control and current editor before
        // dispatch. Enter the picker-only phase first; false still requires
        // actual native picker readback and is never retried in this consent.
        if(!button.refresh()||!visible(button)||!webScope(button)||!button.isClickable()
                ||(button.getActions()&AccessibilityNodeInfo.ACTION_CLICK)==0
                ||verifiedDocument==null||button.getWindowId()!=verifiedDocument.getWindowId()){
            note(AssistFeedback.Step.UPLOAD_BUTTON);return;
        }
        boolean same=liveUploadControl(button,pack,editor,false);
        long deadline=FormAssistPolicy.pickerEntryDeadline(SystemClock.elapsedRealtime(),expires);
        if(!same||pending!=pack||deadline<0||!approved(this,pack)||state.uncertain(pack)||state.observed(pack)){
            note(AssistFeedback.Step.UPLOAD_EDITOR_RECHECK);return;
        }
        stage=1;pickerNavigationStage=0;clearPickerFileObservation();pickerNavigation.clear();pickerDeadline=deadline;pickerEntryUncertain=false;
        note(AssistFeedback.Step.PICKER);
        if(!button.performAction(AccessibilityNodeInfo.ACTION_CLICK)){
            pickerEntryUncertain=true;note(AssistFeedback.Step.PICKER_ENTRY_UNCERTAIN);
        }
        scheduleScan();
    }
    private void pick(List<AccessibilityNodeInfo> nodes,int pack){
        pickerEntryUncertain=false;
        if(SystemClock.elapsedRealtime()>=pickerDeadline){finish(AssistFeedback.Step.EXPIRED);return;}
        if(!approved(this,pack)){finish(AssistFeedback.Step.ZIP_EXPIRED);return;}
        // Navigate only the native Android picker to the app's exact approved provider.
        // Do not use coordinates, other roots, arbitrary files, or repeated clicks.
        String root=FormAssistPolicy.root(getPackageName());
        NativePickerProof proof=new NativePickerProof(nodes,scanParents);
        int drawers=proof.drawerCount();
        boolean rootVerified=proof.rootVerified(root);
        if(!rootVerified){
            int step=drawers==1&&pickerNavigationStage<2?2:drawers==0&&pickerNavigationStage==0?1:0;
            AccessibilityNodeInfo target=proof.navigationTarget(root,step);
            if(target==null){pickerNavigation.clear();note(AssistFeedback.Step.PICKER_ROOT);return;}
            pickerNavSeenThisScan=true;
            if(!pickerNavigation.ready(target,step,pack,SystemClock.elapsedRealtime(),pickerDeadline,expires)){
                note(AssistFeedback.Step.PICKER_NAV_RECHECK);return;
            }
            // Drawer animation and provider rows can change between reads.
            // Get a third fresh, exclusive foreground snapshot before asking
            // Android to navigate. Never click the retained identity node.
            AccessibilityNodeInfo live=safeActiveRoot(false);
            if(live==null)live=recoverForegroundRoot(value(target.getPackageName()),true);
            if(live==null||live.getWindowId()!=target.getWindowId()||!NativePickerProof.nativePicker(live)
                    ||!value(target.getPackageName()).equals(value(live.getPackageName()))){
                if(live!=null)live.recycle();pickerNavigation.clear();note(AssistFeedback.Step.PICKER_NAV_RECHECK);return;
            }
            ArrayList<AccessibilityNodeInfo> fresh=new ArrayList<>();
            try{
                truncated=false;scanParents.clear();collect(live,fresh,0,null);
                if(truncated||fresh.size()>=FormAssistPolicy.MAX_NODES){pickerNavigation.clear();note(AssistFeedback.Step.TREE_LIMIT);return;}
                NativePickerProof current=new NativePickerProof(fresh,scanParents);
                AccessibilityNodeInfo actual=current.refreshedNavigationTarget(root,step,target);
                if(actual==null||pending!=pack||stage!=1||pickerNavigationStage>=step||!approved(this,pack)
                        ||SystemClock.elapsedRealtime()>=pickerDeadline||SystemClock.elapsedRealtime()>=expires){
                    pickerNavigation.clear();note(AssistFeedback.Step.PICKER_NAV_RECHECK);return;
                }
                // Consume the navigation step before dispatch. Even a false
                // Android result can be ambiguous: observe the destination
                // until the original deadline, never replay this click.
                pickerNavigationStage=step;pickerNavigation.clear();
                note(AssistFeedback.Step.PICKER_ROOT_REQUESTED);
                if(!actual.performAction(AccessibilityNodeInfo.ACTION_CLICK))note(AssistFeedback.Step.PICKER_NAV_UNCERTAIN);
                return;
            }finally{for(AccessibilityNodeInfo n:fresh)n.recycle();}
        }
        pickerNavigation.clear();
        String file=FormAssistPolicy.FILES[pack];
        if(!FormAssistPolicy.pickerAllowed(pack,getPackageName(),FormAssistPolicy.root(getPackageName()),file))return;
        NativePickerProof.NativeFile found=proof.uniqueNativeFile(file,rootVerified);
        if(found==null){note(AssistFeedback.Step.PICKER_FILE);return;}
        AccessibilityNodeInfo button=found.row;
        int window=button.getWindowId();long now=SystemClock.elapsedRealtime();
        pickerFileSeenThisScan=true;
        boolean same=pickerFileWindow==window&&pickerFilePack==pack;
        if(!same){pickerFileWindow=window;pickerFilePack=pack;pickerFileSince=now;}
        if(!FormAssistPolicy.pickerFileStable(same,pickerFileSince,now,pickerDeadline,expires)){
            note(AssistFeedback.Step.PICKER_FILE_RECHECK);return;
        }
        // Recollect the complete current native picker, including root title,
        // drawer state, dir_list and exact item row. The same window can change
        // contents; refreshing only an old file label would not prove the root.
        AccessibilityNodeInfo foreground=safeActiveRoot(false);
        if(foreground==null)foreground=recoverForegroundRoot(value(button.getPackageName()),true);
        if(foreground==null||foreground.getWindowId()!=window||!NativePickerProof.nativePicker(foreground)
                ||!value(button.getPackageName()).equals(value(foreground.getPackageName()))){
            if(foreground!=null)foreground.recycle();
            clearPickerFileObservation();note(AssistFeedback.Step.PICKER_FILE_RECHECK);return;
        }
        ArrayList<AccessibilityNodeInfo> fresh=new ArrayList<>();
        try{
            truncated=false;scanParents.clear();collect(foreground,fresh,0,null);
            if(truncated||fresh.size()>=FormAssistPolicy.MAX_NODES){note(AssistFeedback.Step.TREE_LIMIT);return;}
            NativePickerProof current=new NativePickerProof(fresh,scanParents);
            NativePickerProof.NativeFile actual=current.refreshedNativeFile(root,file,found);
            if(actual==null||!actual.row.equals(button)||actual.row.getWindowId()!=window||pending!=pack
                    ||!approved(this,pack)||SystemClock.elapsedRealtime()>=pickerDeadline||SystemClock.elapsedRealtime()>=expires){
                clearPickerFileObservation();note(AssistFeedback.Step.PICKER_FILE_RECHECK);return;
            }
            dispatchVerifiedFile(actual.row,pack);
        }finally{for(AccessibilityNodeInfo n:fresh)n.recycle();}
    }
    private void dispatchVerifiedFile(AccessibilityNodeInfo button,int pack){
        if(pending!=pack||stage!=1||!approved(this,pack)||SystemClock.elapsedRealtime()>=pickerDeadline
                ||SystemClock.elapsedRealtime()>=expires){finish(AssistFeedback.Step.ZIP_EXPIRED);return;}
        // Persist ambiguity before dispatch so process death cannot trigger a repeat.
        SaleCheckpoint checkpoint=new SaleCheckpoint(this);
        if(checkpoint.uncertain(pack)){finish(AssistFeedback.Step.UPLOAD_UNCERTAIN);return;}
        if(!checkpoint.beforeFileRequest(pack)){finish(AssistFeedback.Step.CHECKPOINT_ERROR);return;}
        // Disable all write and picker actions before dispatch. The busy guard also
        // prevents reentrant accessibility callbacks from observing an intermediate state.
        // The persistent uncertainty bit remains set even if Android rejects the click.
        boolean follow=smart;
        verifyOnly=true; smart=false; upload=false; stage=0; fillRequestedMask=0; navigationStage=0;resetNavigationRecovery(); pickerDeadline=0;pickerNavigationStage=0;
        boolean clicked=button.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        if(FormAssistPolicy.observeAfterFileRequest(follow,true,SystemClock.elapsedRealtime(),expires)){
            // Same original consent deadline, same series, Chrome only. No click or replay
            // of this pack can be reached from verifyOnly. A separately pre-consented
            // next pack requires independently observed review of this exact card.
            AssistFeedback.Step wait=clicked?AssistFeedback.Step.FILE_REVIEW_WAIT:AssistFeedback.Step.FILE_REQUEST_UNCERTAIN_WAIT;
            note(wait);scheduleScan();
            Toast.makeText(this,wait.message,Toast.LENGTH_LONG).show();
        }else{
            AssistFeedback.Step outcome=clicked?AssistFeedback.Step.FILE_REQUESTED:AssistFeedback.Step.ACTION_FAILED;
            finish(outcome);
            Toast.makeText(this,outcome.message,Toast.LENGTH_LONG).show();
        }
    }
}
