package tw.stickerheart.verification;

import java.net.URI;
import java.util.Locale;

/** Deterministic, local-only rules; never interprets arbitrary website instructions. */
final class FormAssistPolicy {
    static final String CHROME = "com.android.chrome";
    static final String ROOT = "StickerBridge 私密 ZIP";
    static final String STABLE_ROOT = "StickerBridge 正式版 私密 ZIP";
    static final String STABLE_PACKAGE = "tw.stickerheart.verification.stable";
    static String root(String pkg){return STABLE_PACKAGE.equals(pkg)?STABLE_ROOT:ROOT;}
    static final String[] SERIES = {"宗教祭祀篇","生活篇","神明一篇","神明二篇"};
    static final String[] TITLES = {"Sticker Heart - Religious Traditions","Sticker Heart - Everyday Life","Sticker Heart - Deities 1","Sticker Heart - Deities 2"};
    static final String[] DESCRIPTIONS = {"Respectful stickers inspired by religious traditions.","Fun stickers inspired by everyday life.","Artistic fantasy stickers inspired by deities.","More artistic fantasy stickers inspired by deities."};
    static final int[] COUNTS = {16,8,40,24};
    static final String COPYRIGHT = "© Sticker Heart";
    static final String[] FILES = {"LINE_2-Religion-16.zip","LINE_3-Daily-8.zip","LINE_4-Deity1-40.zip","LINE_5-Deity2-24.zip"};
    // Still require a complete bounded tree: no operations against partial snapshots.
    static final int MAX_NODES=1200, MAX_FORM_NODES=2400, MAX_DEPTH=64;
    private FormAssistPolicy() {}
    // LINE Creators Market official 個人頁面 link; existing Chrome session may redirect to manager.
    static final String OFFICIAL_ENTRY = "https://creator.line.me/signup/line_auth";
    // The established official manager root, not an OAuth-start URL. No
    // browser-page data or user identifiers are used to construct it.
    static final String MANAGER_ENTRY = "https://creator.line.me/my/";
    enum BrowserRoute { BLOCK, CHROME_EXISTING, CHROME_OFFICIAL, MANUAL_OFFICIAL }
    static BrowserRoute browserRoute(boolean chromeAvailable,boolean armed,boolean resume){
        // A resumed/fresh assisted operation brings Chrome forward without sending
        // another OAuth login request. This is not origin evidence: the service
        // must independently verify the foreground page before any action.
        if(armed)return chromeAvailable?BrowserRoute.CHROME_EXISTING:BrowserRoute.BLOCK;
        if(resume)return BrowserRoute.BLOCK;
        return chromeAvailable?BrowserRoute.CHROME_OFFICIAL:BrowserRoute.MANUAL_OFFICIAL;
    }
    /** A new explicit smart-sale authorization can request the fixed manager
     * once, directly from our own foreground Activity. Unlike a recovery
     * based on Chrome content this needs no foreign-page URL evidence.
     * The request itself grants no origin, document or form privileges. */
    static boolean directManagerEntryAllowed(boolean smart,boolean verifyOnly,int pack,int selected,
            int navigation,int stage,int written,boolean batchNeedsManager,boolean entryUsed,boolean uncertain,
            boolean approved,boolean connected,long now,long expires){
        return smart&&!verifyOnly&&validPack(pack)&&pack==selected&&navigation==0&&stage==0&&written==0
            &&!batchNeedsManager&&!entryUsed&&!uncertain&&approved&&connected&&now>=0&&now<expires;
    }
    // Only the existing independently verified manager navigation may start
    // after the direct launch. A restored chooser/details/editor is not proof.
    static boolean directManagerWait(boolean directRequested,int navigation){
        return directRequested&&navigation==0;
    }
    // Native Chrome New Tab Page IDs from Chromium's Android NTP layout.
    // Two distinct marker families are required; no generic Google text or web
    // page content is ever enough to request an official entry.
    static int chromeHomeMarker(String id){
        if("com.android.chrome:id/search_box".equals(id)||"com.android.chrome:id/search_box_text".equals(id)
            ||"com.android.chrome:id/composeplate_view".equals(id))return 1;
        if("com.android.chrome:id/ntp_content".equals(id)||"com.android.chrome:id/search_provider_logo".equals(id)
            ||"com.android.chrome:id/logo_container_view".equals(id)||"com.android.chrome:id/mv_tiles_layout".equals(id))return 2;
        return 0;
    }
    static boolean chromeHomeAddress(String address){
        return address==null||"chrome://newtab/".equals(address)||"chrome://newtab".equals(address)
            ||"chrome-native://newtab/".equals(address)||"chrome-native://newtab".equals(address)
            ||"Search or type URL".equals(address)||"Search Google or type a URL".equals(address)
            ||"搜尋或輸入網址".equals(address)||"搜尋 Google 或輸入網址".equals(address)
            ||"搜尋 Google...".equals(address)||"搜尋 Google…".equals(address);
    }
    static boolean chromeHomeSurface(String address,int nativeMarkers,boolean focusedInput,boolean liveWeb,boolean foreground){
        return chromeHomeAddress(address)&&nativeMarkers==3&&!focusedInput&&!liveWeb&&foreground;
    }
    // At most one fixed entry dispatch before any official page/navigation,
    // write or upload, within the ORIGINAL user-authorized interval.
    static boolean chromeHomeEntryAllowed(boolean smart,boolean verifyOnly,int pack,int navigation,int stage,
            int fillRequested,boolean batchNeedsManager,boolean closed,boolean uncertain,boolean approved,
            boolean sameWindow,long first,long now,long expires){
        return smart&&!verifyOnly&&validPack(pack)&&navigation==0&&stage==0&&fillRequested==0
            &&!batchNeedsManager&&!closed&&!uncertain&&approved&&sameWindow
            &&first>=0&&now>=first&&now-first>=1500&&now<expires;
    }
    // A native URL bar may display only the Google host on the real device.
    // This is a stop/redirect classification, NOT permission to operate that
    // document. Never use a web link, arbitrary page label or search result.
    static boolean googleLandingAddress(String address){
        if(address==null||address.isEmpty()||address.indexOf('\\')>=0)return false;
        for(int i=0;i<address.length();i++)if(address.charAt(i)<=32||address.charAt(i)==127)return false;
        try{
            URI u=URI.create(address.contains("://")?address:"https://"+address);
            String host=u.getHost();
            return "https".equals(u.getScheme())&&("google.com".equals(host)||"www.google.com".equals(host)
                ||"ads.google.com".equals(host))&&host.equals(u.getRawAuthority())
                &&u.getRawUserInfo()==null&&u.getPort()==-1;
        }catch(RuntimeException e){return false;}
    }
    static boolean googleLandingProof(String address,int securityFlags,boolean foreground){
        return foreground&&(securityFlags&2)==0&&googleLandingAddress(address);
    }
    // Share the one-entry budget with the native new-tab recovery, and
    // require two consecutive reads of precisely the same native address.
    static boolean googleEntryAllowed(boolean smart,boolean verifyOnly,int pack,int navigation,int stage,
            int fillRequested,boolean batchNeedsManager,boolean closed,boolean dispatched,boolean uncertain,
            boolean approved,boolean sameWindow,String firstAddress,String address,long first,long now,long expires){
        return !dispatched&&googleLandingAddress(address)&&address.equals(firstAddress)
            &&chromeHomeEntryAllowed(smart,verifyOnly,pack,navigation,stage,fillRequested,batchNeedsManager,
                closed,uncertain,approved,sameWindow,first,now,expires);
    }
    static boolean waitForOwnerLogin(boolean verifyOnly,int navigation,int stage){
        // Never replay a navigation/picker/write already requested. Before any
        // write or navigation, wait read-only within the existing consent.
        return stage==0&&(verifyOnly||navigation==0);
    }
    // Recovery is narrow: only the two navigation requests that open unsaved
    // pages, before any form write or upload/picker uncertainty. Never extend
    // consent or replay a completed/uncertain operation; one owner login per arm.
    static boolean loginNavigationRecoverable(boolean smart,boolean verifyOnly,int navigation,int stage,
            int fillRequested,boolean recovered,boolean uncertain,long now,long expires){
        return smart&&!verifyOnly&&(navigation==1||navigation==2)&&stage==0&&fillRequested==0
            &&!recovered&&!uncertain&&now>=0&&now<expires;
    }
    // Only request a different accessibility tree snapshot, never a page action.
    // One recovery per pre-write pack/navigation phase in the original consent.
    static int treeRecoveryBit(int pack,int navigation){
        return validPack(pack)&&navigation>=0&&navigation<=3?1<<(pack*4+navigation):0;
    }
    static boolean treeRecoveryAllowed(boolean smart,boolean verifyOnly,int pack,int navigation,int stage,
            int fillRequested,boolean uncertain,int usedMask,boolean sameWindowPhase,long first,long now,long expires){
        int bit=treeRecoveryBit(pack,navigation);
        return smart&&!verifyOnly&&bit!=0&&stage==0&&fillRequested==0&&!uncertain&&(usedMask&bit)==0
            &&sameWindowPhase&&first>=0&&now>=first&&now-first>=1500&&now<expires;
    }
    static boolean matchingWindow(String eventPackage,String rootPackage,boolean awaitingPicker){
        if(eventPackage==null || !eventPackage.equals(rootPackage))return false;
        if(CHROME.equals(eventPackage))return true;
        return awaitingPicker&&("com.android.documentsui".equals(eventPackage)||"com.google.android.documentsui".equals(eventPackage));
    }
    // Recovery is limited to one active, focused application window. Never use a background tab.
    static boolean recoverForegroundWindow(int activeCount,boolean application,boolean focused){
        return activeCount==1&&application&&focused;
    }
    static boolean official(String address, boolean secureIndicator) {
        if(address==null || address.isEmpty() || address.indexOf('\\')>=0 || address.indexOf('%')>=0) return false;
        for(int i=0;i<address.length();i++) if(address.charAt(i)<=32 || address.charAt(i)==127) return false;
        try {
            URI u=URI.create(address.contains("://")?address:(secureIndicator?"https://"+address:""));
            return "https".equals(u.getScheme()) && "creator.line.me".equals(u.getHost())
                && u.getRawUserInfo()==null && u.getPort()==-1 && u.getPath()!=null;
        } catch(Exception e) { return false; }
    }
    static boolean needsNativeTlsProof(String address){
        return address!=null&&!address.contains("://")&&official(address,true)&&!official(address,false);
    }
    static boolean secureLabel(String label){
        return "Connection is secure".equals(label)||"連線安全".equals(label)||"連線是安全的".equals(label)
            ||"安全連線".equals(label)||"已建立安全連線".equals(label);
    }
    static boolean insecureLabel(String label){
        return "Connection is not secure".equals(label)||"Not secure".equals(label)||"Your connection is not secure".equals(label)
            ||"連線不安全".equals(label)||"連線並不安全".equals(label)||"不安全".equals(label)||"連線不是安全的".equals(label);
    }
    // A structural document node may be disabled or not itself painted; require
    // direct Chrome identity and a visible enabled non-password descendant.
    static boolean liveWebContainer(boolean chrome,boolean webClass,boolean visibleDescendant){
        return chrome&&webClass&&visibleDescendant;
    }
    static boolean uniqueDocumentScope(int liveTopLevelRoots){return liveTopLevelRoots==1;}
    static boolean siteControlsLabel(String label){
        return "Site controls".equals(label)||"Site information".equals(label)||"View site information".equals(label)
            ||"網站控制項".equals(label)||"網站資訊".equals(label)||"查看網站資訊".equals(label);
    }
    // Only a nested representation of the same native control may be collapsed.
    static boolean nativeControlRelation(boolean same,boolean candidateWithin,boolean currentWithin){
        return same||candidateWithin^currentWithin;
    }
    static boolean nativePanelAllowed(int headers,int rows,int positives,int negatives){
        return headers>=1&&headers<=2&&rows==1&&positives==1&&negatives==0;
    }
    // Stop-only classification. Chrome may elide the scheme and OAuth queries may be
    // percent encoded. This never grants permission to interact with the login page.
    static boolean lineLoginRedirect(String address){
        if(address==null||address.isEmpty()||address.indexOf('\\')>=0)return false;
        for(int i=0;i<address.length();i++)if(address.charAt(i)<=32||address.charAt(i)==127)return false;
        try{
            URI u=URI.create(address.contains("://")?address:"https://"+address);
            return "https".equals(u.getScheme())&&"access.line.me".equals(u.getHost())
                &&u.getRawUserInfo()==null&&u.getPort()==-1;
        }catch(Exception e){return false;}
    }
    // Exact, stop-only login error markers. A clipped host is NEVER repaired
    // from the visible logo or error. No login URL parameters are replayed.
    static boolean lineBadRequestMarker(String raw){
        String label=markerText(raw);
        return label.equals("400 錯誤請求")||label.equals("400 bad request")
            ||label.equals("400 錯誤的請求")||label.equals("400 bad request.");
    }
    static boolean lineBadRequestWords(String raw){
        String label=markerText(raw);
        return label.equals("錯誤請求")||label.equals("錯誤的請求")||label.equals("bad request");
    }
    static boolean lineBadRequestShape(int combined,int codes,int words,boolean sameParent,int editable){
        return editable==0&&((combined==1||combined==2)||(combined==0&&codes==1&&words==1&&sameParent));
    }
    /** Navigation-only recovery from an exact native LINE login host with a
     * bounded explicit 400 screen, within the ORIGINAL confirmed smart arm.
     * No login interaction or credential read; the only destination is the
     * fixed HTTPS manager entry, whose own origin/surface must be re-proved. */
    static boolean line400RetryAllowed(boolean smart,boolean verifyOnly,boolean direct,int pack,int selected,
            int navigation,int stage,int written,boolean batchNeedsManager,boolean used,boolean uncertain,
            boolean approved,boolean exactLoginHost,boolean error,boolean foreground,boolean negative,
            boolean sameScope,long first,long now,long expires){
        return smart&&!verifyOnly&&direct&&validPack(pack)&&pack==selected&&navigation==0&&stage==0&&written==0
            &&!batchNeedsManager&&!used&&!uncertain&&approved&&exactLoginHost&&error&&foreground&&!negative
            &&sameScope&&first>=0&&now>=first&&now-first>=1500&&now-first<=10000&&now<expires;
    }
    static boolean line400RetrySettling(boolean used,long dispatched,long now,long expires){
        return used&&dispatched>=0&&now>=dispatched&&now-dispatched<5000&&now<expires;
    }
    // A native URL-bar accessibility description can expose the full HTTPS value
    // when its displayed text elides only the scheme. Never repair a truncated host.
    static String originAddress(String text,String description){
        if(text==null||text.isEmpty())return description!=null&&description.startsWith("https://")?description:null;
        if(description!=null&&description.equals("https://"+text))return description;
        return text;
    }
    static boolean isolatedAction(boolean web,boolean clickable,boolean editable,int nodes,int labels,int otherText,int otherActions){
        return web&&clickable&&!editable&&nodes>=2&&nodes<=8&&labels==1&&otherText==0&&otherActions==0;
    }
    // The only split-counter digits that can affect native row proof are
    // descendants of an exclusive bounded text role. Unrelated page numbers
    // are not dependencies; they must not veto an otherwise fresh row.
    static boolean nativeSplitRefreshCandidate(boolean exclusiveRoleScope,boolean counterPart){
        return exclusiveRoleScope&&counterPart;
    }
    // The fresh complete row set and shell have already been independently
    // proven by the caller. An old input is useful ONLY if its own refresh
    // confirms these exact current properties before the deadline.
    static boolean nativeRowReproofAllowed(boolean sameRole,boolean valueMatch,boolean boundsMatch,
            boolean actionabilityMatch,long now,long deadline){
        return sameRole&&valueMatch&&boundsMatch&&actionabilityMatch&&now>=0&&now<deadline;
    }
    enum NativeLiveGate {
        PASS("通過"), DOCUMENT("文件節點刷新失敗"), EVIDENCE("欄位或標記刷新失敗"),
        EVIDENCE_TREE("欄位標記失效，獨立完整樹補證尚未通過"),
        EVIDENCE_MISSING_CHILD("獨立完整樹仍缺子節點，未操作"), EVIDENCE_TARGET("已重證欄位，實際輸入節點刷新失敗"),
        ROW_SET("重新證明不足"), ROW_CHANGED("欄位結構或計數已變動"),
        ADDRESS("網址或安全標記重新核驗失敗"), ROOT("即時前景根不相符"),
        TARGET("目標欄位目前不可寫"), WINDOW("目標位置視窗證明未通過"),
        AUTHORIZATION("授權或商品狀態未通過"), READBACK("先前內容已變動");
        final String label;
        NativeLiveGate(String label){this.label=label;}
    }
    // The live browser shell is independently obtained from the current
    // Chrome root, never from the old accessibility nodes. The exact document
    // and URL must survive, with current HTTPS evidence or a consumed native
    // panel proof from this same scan only. A negative indication always wins.
    // A changed Android root identity is never enough. Only the newly
    // active same-window root's independent shell proof plus the exclusive
    // current application-window proof can replace the root-object identity.
    static long assistDuration(boolean confirmedBatch){return (confirmedBatch?15L:5L)*60L*1000L;}
    /** Default-only window metadata is safe solely when the all-display API
     * yielded no windows and independent topology reads prove one default display. */
    /** Post-write default window list is authoritative only on an independently
     * confirmed single default display. The after-list and after-root topology
     * checks plus exclusive window proof remain mandatory. */
    static boolean nativeDefaultWindowPrimaryAllowed(boolean samePostWriteScope,boolean beforeSingleDefault,long now,long deadline){
        return samePostWriteScope&&beforeSingleDefault&&now>=0&&now<deadline;
    }
    static boolean nativeShellAnchorAllowed(int l,int t,int r,int b,int vl,int vt,int vr,int vb){
        return scopedNativeCenter(l,t,r,b,vl,vt,vr,vb);
    }
    static boolean nativeDefaultWindowFallbackAllowed(boolean allUnavailable,boolean beforeSingleDefault,
            boolean afterSingleDefault,boolean defaultWindowsPresent,long now,long deadline){
        return allUnavailable&&nativeDefaultWindowListAllowed(beforeSingleDefault,afterSingleDefault,defaultWindowsPresent,now,deadline);
    }
    static boolean nativeDefaultWindowListAllowed(boolean beforeSingleDefault,boolean afterSingleDefault,
            boolean defaultWindowsPresent,long now,long deadline){
        return beforeSingleDefault&&afterSingleDefault&&defaultWindowsPresent&&now>=0&&now<deadline;
    }
    static boolean scopedNativeWindowRootAllowed(int matches,boolean application,boolean display,boolean active,
            boolean focused,boolean touchable,int otherApps,int overlays,long now,long deadline){
        return matches==1&&application&&display&&active&&focused&&touchable&&otherApps==0&&overlays==0&&now>=0&&now<deadline;
    }
    /** A missing exact id is never a grant. Permit just one entirely fresh
     * ordinary/all-display metadata pair, within the same dispatch and consent. */
    static boolean postWriteWindowMetadataRetryAllowed(boolean sameScope,boolean used,boolean defaultPrimary,boolean single,
            int count,int matches,int attempted,boolean contradiction,boolean cacheDisabled,boolean approved,boolean uncertain,
            long now,long deadline,long expires){
        return sameScope&&!used&&defaultPrimary&&single&&count>0&&matches==0&&attempted==0&&!contradiction&&!cacheDisabled
                &&approved&&!uncertain&&now>=0&&now<deadline&&now<expires;
    }
    /** Missing id is negative evidence for either list source and either
     * form phase. It can authorize ONLY a later bounded read, never action.
     * An exact id with conflicting metadata is not a missing-id case. */
    static boolean formWindowMetadataRetryAllowed(boolean sameScope,boolean used,boolean ordinary,boolean allDisplays,
            boolean single,int count,int matches,int attempted,boolean contradiction,boolean cacheDisabled,
            boolean approved,boolean uncertain,long now,long deadline,long expires){
        return sameScope&&!used&&(ordinary||allDisplays)&&single&&count>0&&matches==0&&attempted==0
            &&!contradiction&&!cacheDisabled&&approved&&!uncertain&&now>=0&&now<deadline&&now<expires;
    }
    static boolean postWriteWindowMetadataPairAllowed(boolean ordinary,boolean all,boolean single,boolean sameScope,
            long now,long deadline,long expires){
        return ordinary&&all&&single&&sameScope&&now>=0&&now<deadline&&now<expires;
    }
    static boolean nativeRootReplacementAllowed(boolean firstWindow,boolean currentWindow,boolean freshSameDocumentShell,
            boolean exclusiveForeground,long now,long deadline){
        return firstWindow&&currentWindow&&freshSameDocumentShell&&exclusiveForeground&&now>=0&&now<deadline;
    }
    /** Missing or stale providers can only fall back inside a proven current
     * window; foreign roots are contradictory, not unavailable. */
    static boolean nativeRootAlternateAllowed(boolean windowProven,boolean contradiction,boolean usable,long now,long deadline){
        return windowProven&&!contradiction&&!usable&&now>=0&&now<deadline;
    }
    static boolean preWriteForeignRouteAllowed(boolean smart,boolean verifyOnly,int pack,int navigation,int stage,int requested,
            boolean official,boolean approved,boolean uncertain,long now,long expires){
        return smart&&!verifyOnly&&validPack(pack)&&(navigation==2||navigation==3)&&(stage==0||stage==2)
                &&requested==0&&official&&approved&&!uncertain&&now>=0&&now<expires;
    }
    static boolean preWriteScopedWindowCaptureAllowed(boolean firstProof,boolean contradiction,boolean sameRoot,
            boolean lastProof,boolean topology,boolean sameScope,long now,long deadline,long expires){
        return firstProof&&!contradiction&&sameRoot&&lastProof&&topology&&sameScope&&now>=0&&now<deadline&&now<expires;
    }
    static boolean nativeWindowFirst(boolean remembered,boolean samePostWriteScope){
        return remembered||samePostWriteScope;
    }
    static boolean postWriteRootRecoveryAllowed(boolean trustedSnapshot,boolean contradiction,boolean sameDispatchScope,
            boolean interrupted,boolean used,boolean approved,boolean uncertain,int requested,long now,long expires){
        return trustedSnapshot&&!contradiction&&postWriteResumeAllowed(sameDispatchScope,interrupted,used,
            approved,uncertain,requested,now,expires);
    }
    static boolean preservePostWritePair(boolean resumed,boolean scoped,int pendingReads,long now,long readDeadline,long expires){
        return resumed&&scoped&&pendingReads>0&&pendingReads<=2&&now>=0&&now<readDeadline&&now<expires;
    }
    static boolean liveNativeDocumentMatch(boolean sameIdentity,boolean freshDocument,boolean sameNonemptyBounds){
        return sameIdentity&&freshDocument&&sameNonemptyBounds;
    }
    static boolean liveNativeShellAllowed(boolean complete,int documents,int matchingDocuments,
            String expectedAddress,String currentAddress,int security,boolean sameScanPanel,boolean panelOrMenu,
            long now,long expires){
        return complete&&documents==1&&matchingDocuments==1&&expectedAddress!=null
            &&expectedAddress.equals(currentAddress)&&!panelOrMenu&&(security&2)==0
            &&official(currentAddress,(security&1)!=0||sameScanPanel)&&now>=0&&now<expires;
    }
    // Used only after the fully traversed fresh form snapshot is verified.
    // Cache mode is not itself foreground or write authority.
    static boolean nativeCaptureRestoreNeeded(boolean api33,boolean disabled,boolean fresh){
        return api33&&disabled&&fresh;
    }
    static boolean preWriteRootRetryAllowed(boolean smart,boolean verifyOnly,int pack,int stage,int requested,
            boolean approved,boolean uncertain,boolean alreadyUsed,boolean scoped,long now,long expires){
        return smart&&!verifyOnly&&validPack(pack)&&(stage==0||stage==2)&&requested==0
            &&approved&&!uncertain&&!alreadyUsed&&scoped&&now>=0&&now<expires&&expires-now>1500;
    }
    static boolean nativeLiveRetryAllowed(NativeLiveGate gate){
        return gate!=null&&gate!=NativeLiveGate.PASS&&gate!=NativeLiveGate.AUTHORIZATION;
    }
    enum FillAction { WAIT_FIELDS, WAIT_READBACK, WAIT_COPYRIGHT, WRITE_TITLE, WRITE_DESCRIPTION, WRITE_COPYRIGHT, VERIFIED, OCCUPIED, AMBIGUOUS }
    /** Only a complete known pair of title/description may begin a staged fill.
     * Copyright may appear later. The next write requires readback of every
     * previously requested field; no writes ever replay within the arm. */
    static FillAction fillPlan(int present,int matching,int occupied,int ambiguous,int requested){
        if(((present|matching|occupied|ambiguous|requested)&~7)!=0||(matching&~present)!=0||(occupied&~present)!=0
            ||(matching&occupied)!=0||ambiguous!=0)return FillAction.AMBIGUOUS;
        if(occupied!=0)return FillAction.OCCUPIED;
        if((requested&~matching)!=0)return FillAction.WAIT_READBACK;
        if((present&3)!=3)return FillAction.WAIT_FIELDS;
        if((matching&1)==0)return FillAction.WRITE_TITLE;
        if((matching&2)==0)return FillAction.WRITE_DESCRIPTION;
        if((present&4)==0)return FillAction.WAIT_COPYRIGHT;
        if((matching&4)==0)return FillAction.WRITE_COPYRIGHT;
        return FillAction.VERIFIED;
    }
    /** Independent shape fallback only for the two visible text inputs on LINE's
     * verified details form. Do not infer fields from screen position or order. */
    static boolean fieldShapeAllowed(int type,int editables,int titleLabels,int descriptionLabels,
            boolean compatible,boolean multiLine,int maxLength,boolean exactCounter){
        if(type<0||type>1||editables<2||editables>3||titleLabels!=1||descriptionLabels!=1||!compatible)return false;
        int expected=type==0?40:160;
        return multiLine==(type==1)&&(maxLength==expected||(maxLength==-1&&exactCounter));
    }
    // Allow a more complete bounded READ of the long desktop form only
    // after official chooser/draft navigation; all normal origin, complete
    // snapshot, unique document, field and live-window gates still apply.
    static int formCaptureNodeLimit(boolean chrome,boolean smart,boolean verifyOnly,int navigation,int stage,
            boolean approved,boolean uncertain,long now,long expires){
        return chrome&&smart&&!verifyOnly&&(navigation==2||navigation==3)&&(stage==0||stage==2)
            &&approved&&!uncertain&&now>=0&&now<expires?MAX_FORM_NODES:MAX_NODES;
    }
    // A missing Android child is a transient capture failure, not a partial
    // form proof. The recovery budget is independent of the two normal cache
    // modes, and never applies to node/depth/time-limit failures.
    static boolean missingFormTreeRetryAllowed(int reasons,int count,int limit,boolean scoped,
            boolean authorized,int attempt,long now,long deadline,long expires){
        return reasons==4&&count>0&&count<limit&&limit==MAX_FORM_NODES&&scoped&&authorized
            &&attempt>=0&&attempt<2&&now>=0&&now<deadline&&now<expires;
    }
    // Give Chrome's changed field and its independent counter time to settle.
    // This never delays or renews authorization, and never repeats a write.
    static long postWriteReadDelay(boolean dispatchedScope){return dispatchedScope?1500L:0L;}
    static boolean postWriteResumeAllowed(boolean sameDispatchScope,boolean interrupted,boolean used,
            boolean approved,boolean uncertain,int requested,long now,long expires){
        return sameDispatchScope&&interrupted&&!used&&approved&&!uncertain&&requested>0&&requested<=7
            &&now>=0&&now+postWriteReadDelay(true)<expires;
    }
    static long formCacheReadWindow(boolean form){return form?25000L:12000L;}
    static long formCacheCaptureWindow(boolean form){return form?6000L:4000L;}
    // These lower rights-declaration fields are NEVER writable by this app.
    // Their exact native labels/limits can only exclude them from the
    // title, description and copyright candidate set of a verified form.
    static int auxiliaryFormKind(String raw){
        String label=markerText(raw);
        if(label.equals("可確認作品的網址")||label.equals("可確認作品原始網址")
            ||label.equals("可確認作品的網頁")||label.equals("url of the original work"))return 1;
        if(label.equals("其他、補充說明")||label.equals("其他,補充說明")
            ||label.equals("其他・補充說明")||label.equals("其他/補充說明")
            ||label.equals("other information")||label.equals("additional information"))return 2;
        return 0;
    }
    static int auxiliaryFormMax(int kind){return kind==1?255:kind==2?2000:0;}
    static boolean auxiliaryMetadataCompatible(int kind,String... labels){
        if(auxiliaryFormMax(kind)==0)return false;
        for(String label:labels)if(label!=null&&!label.trim().isEmpty()&&auxiliaryFormKind(label)!=kind)return false;
        return true;
    }
    static boolean auxiliaryFormProof(int kind,boolean compatible,boolean exactMetadata,int max,boolean multiline,
            int roles,int exactLabels,int counters,int conflicts){
        int desired=auxiliaryFormMax(kind);
        if(desired==0||!compatible||(max!=-1&&max!=desired)||conflicts!=0||kind==1&&multiline)return false;
        if(exactMetadata&&max==desired)return true;
        return roles==1&&exactLabels>=1&&exactLabels<=4&&counters>=0&&counters<=4
            &&(max==desired||counters>0);
    }
    // A longer official form can contain visible, unrelated text roles.
    // A target pair still needs exclusive exact labels, native length/counter
    // evidence and no overlap or duplicate candidate. Never guess by order.
    static boolean longFormPairAllowed(boolean smart,boolean verifyOnly,int navigation,int markers,int roles){
        int required=DETAILS_HEADING|SALES_MARKER|TITLE_MARKER|DESCRIPTION_MARKER|COPYRIGHT_MARKER;
        return smart&&!verifyOnly&&(navigation==2||navigation==3)&&roles>=2&&roles<=8
            &&(markers&required)==required&&(markers&EDIT_MARKER)==0;
    }
    // Row identity comes from one bounded native ancestor, not its order or
    // screen position. Duplicate AX labels are allowed only if all agree.
    static boolean scopedNativeRowAllowed(int type,boolean compatible,boolean multiline,int nativeMax,
            int roles,int labels,int counters,int conflicts){
        if(type<0||type>2||!compatible||roles!=1||labels<1||labels>4||counters<0||counters>4||conflicts!=0
                ||type!=1&&multiline)return false;
        int expected=type==0?40:type==1?160:50;
        return (nativeMax==-1||nativeMax==expected)&&(nativeMax==expected||counters>0);
    }
    // Alternate proof is limited to ONE still-unproven target after two
    // strict independent rows on the verified newly selected official form.
    static boolean missingRowRecoveryAllowed(boolean trusted,int roles,int strictMask,int ambiguous,int type){
        return trusted&&roles>=3&&roles<=5&&type>=0&&type<3&&(strictMask&~7)==0
            &&Integer.bitCount(strictMask)==2&&(strictMask&(1<<type))==0&&ambiguous==0;
    }
    static boolean splitCounterPart(String raw,int number,boolean limit){
        if(raw==null||number<0)return false;
        String normalized=java.text.Normalizer.normalize(raw,java.text.Normalizer.Form.NFKC).trim();
        return limit?normalized.matches("/[\\s\\p{Z}]*"+number):normalized.equals(Integer.toString(number));
    }
    static boolean splitCounterAllowed(int currentParts,int limitParts,boolean sameParent,boolean distinct){
        return currentParts==1&&limitParts==1&&sameParent&&distinct;
    }
    // No native length available: exact scoped label + independently
    // linked native label, or exclusive native row alignment and shape.
    // This authorizes identity only, not visibility, action or readback.
    static boolean missingRowAssociationAllowed(int type,boolean compatible,boolean multiline,int nativeMax,
            int roles,int labels,int counters,int conflicts,boolean linked,int aligned,int foreign,int overlap){
        if(type<0||type>2||!compatible||nativeMax!=-1||roles!=1||labels<1||labels>4
                ||counters!=0||conflicts!=0||foreign!=0||overlap!=0||type!=1&&multiline)return false;
        return linked||(aligned>=1&&aligned<=4&&multiline==(type==1));
    }
    // No hidden write. A clipped rectangle is sufficient only when the exact
    // native input's center belongs to the verified document, not just overlaps.
    // A complete independently proved native pair need not fit on the
    // screen at once. The existing fillPlan still governs every field and
    // requested readback; this gate separates reveal from actual write.
    enum NativeRowAction { NORMAL, WAIT, REVEAL, WRITE }
    static NativeRowAction nativeRowAction(FillAction plan,int proven,int actionable,boolean fresh){
        if(((proven|actionable)&~7)!=0||(actionable&~proven)!=0)return NativeRowAction.WAIT;
        if(proven==0)return NativeRowAction.NORMAL;
        if(!fresh||(proven&3)!=3)return NativeRowAction.WAIT;
        int bit=plan==FillAction.WRITE_TITLE?1:plan==FillAction.WRITE_DESCRIPTION?2:plan==FillAction.WRITE_COPYRIGHT?4:0;
        if(bit==0||(proven&bit)==0)return NativeRowAction.NORMAL;
        return (actionable&bit)!=0?NativeRowAction.WRITE:NativeRowAction.REVEAL;
    }
    static boolean scopedNativeCenter(int l,int t,int r,int b,int vl,int vt,int vr,int vb){
        return l<r&&t<b&&vl<vr&&vt<vb&&!(l==vl&&t==vt&&r==vr&&b==vb)
                &&(long)l+r>=2L*vl&&(long)l+r<2L*vr&&(long)t+b>=2L*vt&&(long)t+b<2L*vb;
    }
    static boolean scopedNativeRevealAllowed(boolean smart,boolean verifyOnly,int navigation,int stage,
            boolean approved,boolean uncertain,boolean exactRow,boolean alreadyVisible,boolean showAction,
            boolean used,long now,long expires){
        return smart&&!verifyOnly&&(navigation==2||navigation==3)&&(stage==0||stage==2)&&approved&&!uncertain
                &&exactRow&&!alreadyVisible&&showAction&&!used&&now>=0&&now<expires;
    }
    static boolean fieldCounter(String label,int length,int maximum){
        if(label==null||length<0||length>maximum)return false;
        String normalized=java.text.Normalizer.normalize(label,java.text.Normalizer.Form.NFKC).trim();
        // Chrome may expose the visible character count as "0 / 40".
        // Permit only whitespace adjacent to the slash, not different numbers.
        return normalized.matches(java.util.regex.Pattern.quote(Integer.toString(length))+"[\\s\\p{Z}]*/[\\s\\p{Z}]*"+maximum);
    }
    // Desktop LINE table can expose labels, inputs and counters as independent
    // sibling branches rather than one semantic row. Geometry is a corroborating
    // proof only: exact field label, individual exact live counter and shape.
    static boolean fieldGeometryRow(int labelLeft,int labelTop,int labelRight,int labelBottom,
            int fieldLeft,int fieldTop,int fieldRight,int fieldBottom,
            int counterLeft,int counterTop,int counterRight,int counterBottom){
        return labelLeft<labelRight&&labelTop<labelBottom&&fieldLeft<fieldRight&&fieldTop<fieldBottom
            &&counterLeft<counterRight&&counterTop<counterBottom
            &&labelRight<=fieldLeft&&fieldRight<=counterLeft
            &&labelBottom>fieldTop&&labelTop<fieldBottom
            &&counterBottom>fieldTop&&counterTop<fieldBottom;
    }
    static boolean fieldGeometryShape(int type,boolean compatible,boolean multiline,int max){
        return (type==0||type==1)&&compatible&&multiline==(type==1)&&(max==-1||max==(type==0?40:160));
    }
    // An explicit field role and exact row label are mandatory. Some Chrome
    // desktop forms expose the character limit but omit the counter node, or
    // expose a textarea without its multiline flag. The independent exact
    // limit/counter may corroborate that role, never override a contradictory
    // limit or a multiline title.
    static boolean fieldRoleShape(int type,boolean role,boolean compatible,boolean multiline,int max,boolean exactCounter){
        if(type<0||type>1||!role||!compatible||type==0&&multiline)return false;
        int desired=type==0?40:160;
        return (max==-1||max==desired)&&(max==desired||exactCounter);
    }
    static boolean fieldLabelAligned(int labelLeft,int labelTop,int labelRight,int labelBottom,
            int fieldLeft,int fieldTop,int fieldRight,int fieldBottom){
        return labelLeft<labelRight&&labelTop<labelBottom&&fieldLeft<fieldRight&&fieldTop<fieldBottom
            &&(long)labelLeft+labelRight<(long)fieldLeft*2
            &&labelBottom>fieldTop&&labelTop<fieldBottom;
    }
    static boolean fieldCounterAligned(int fieldLeft,int fieldTop,int fieldRight,int fieldBottom,
            int counterLeft,int counterTop,int counterRight,int counterBottom){
        return fieldLeft<fieldRight&&fieldTop<fieldBottom&&counterLeft<counterRight&&counterTop<counterBottom
            &&(long)counterLeft+counterRight>=(long)fieldLeft+fieldRight
            &&counterBottom>fieldTop&&counterTop<fieldBottom;
    }
    static boolean formCacheScheduleAllowed(boolean smart,boolean verifyOnly,int pack,int stage,int requested,
            boolean uncertain,boolean approved,boolean trustedDocument,int attempt,long now,long expires){
        return smart&&!verifyOnly&&formReadbackBit(pack,requested)!=0&&(stage==0||stage==2)&&!uncertain&&approved
            &&trustedDocument&&attempt>=0&&attempt<2&&now>=0&&now<expires;
    }
    /** For Chrome's exact desktop form when both visible native writable
     * inputs survive, but duplicated labels and one omitted counter prevent
     * the stricter individual shape proof. Never infer a field by order. */
    static boolean pairedRowLabel(int ll,int lt,int lr,int lb,int fl,int ft,int fr,int fb){
        return ll<lr&&lt<lb&&fl<fr&&ft<fb
            &&(long)ll+lr<(long)fl*2
            &&(long)lt+lb>=(long)ft*2&&(long)lt+lb<=(long)fb*2;
    }
    static boolean pairedRowLabels(int own,int competing,int unmatched){
        return own>=1&&own<=4&&competing==0&&unmatched==0;
    }
    static boolean pairedVisibleShape(boolean titleWritable,boolean descWritable,boolean titleMulti,boolean descMulti,
            int titleMax,int descMax,boolean titleCounter,boolean descCounter,
            int tl,int tt,int tr,int tb,int dl,int dt,int dr,int db){
        if(!titleWritable||!descWritable||titleMulti
            ||(titleMax!=-1&&titleMax!=40)||(descMax!=-1&&descMax!=160)
            ||(titleMax!=40&&!titleCounter)
            ||tl>=tr||tt>=tb||dl>=dr||dt>=db||tb>dt)return false;
        // Both exact labels must independently locate their own native input.
        // These shape checks only corroborate the association, not pick fields.
        long tw=(long)tr-tl,dw=(long)dr-dl,th=(long)tb-tt,dh=(long)db-dt;
        long tolerance=Math.max(2,Math.min(tw,dw)/8);
        if(Math.abs((long)tl-dl)>tolerance||Math.abs(tw-dw)>tolerance)return false;
        if(dh<=th)return false;
        return descMax==160||descCounter||descMulti||dh>=2*th;
    }
    /** Official copyright notice (50 characters). Geometry supplements an
     * exact exclusive row; character limits can only corroborate it. */
    static boolean copyrightRowShape(boolean role,boolean compatible,boolean multiline,int max,boolean counter,
            int aligned,int conflicting,int unmatched,int counterCount){
        return role&&compatible&&!multiline&&(max==-1||max==50)&&(max==50||counter)
            &&pairedRowLabels(aligned,conflicting,unmatched)&&counterCount>=0&&counterCount<=4&&counter==(counterCount>0);
    }
    static boolean copyrightRevealAllowed(boolean smart,boolean verifyOnly,int pack,int stage,int requested,
            int matching,boolean uncertain,boolean approved,int candidates,boolean used,long now,long expires){
        return smart&&!verifyOnly&&validPack(pack)&&(stage==0||stage==2)&&(requested&~3)==0&&(matching&3)==3
            &&!uncertain&&approved&&candidates==1&&!used&&now>=0&&now<expires;
    }
    /** Only the already read-back two-field partial document qualifies for one
     * native description focus request. A fresh scan must prove focus before
     * the existing clear-focus mechanism may act. Never repeat a failed request. */
    static boolean copyrightFocusAllowed(boolean smart,boolean verifyOnly,int pack,int stage,int requested,
            int matching,boolean uncertain,boolean approved,int roles,int labels,int hidden,
            int focusedRoles,boolean scroll,boolean action,boolean exactPair,boolean usedFocus,
            boolean usedBlur,boolean usedReveal,long now,long expires){
        return copyrightRevealAllowed(smart,verifyOnly,pack,stage,requested,matching,uncertain,approved,1,usedFocus,now,expires)
            &&stage==2&&requested==3&&matching==3&&roles==2&&labels==0&&hidden==0&&focusedRoles==0
            &&!scroll&&action&&exactPair&&!usedBlur&&!usedReveal;
    }
    /** Scroll only the independently verified details document, not a nested
     * control or a guessed screen coordinate. This is a reveal request only:
     * all three values still need normal readback before further work. */
    static boolean copyrightScrollAllowed(boolean smart,boolean verifyOnly,int pack,int stage,int requested,
            int matching,boolean uncertain,boolean approved,int roles,int labels,int hidden,int focusedRoles,
            int scrollSurfaces,boolean documentScrollable,boolean exactPair,boolean usedScroll,
            boolean usedFocus,boolean usedReveal,long now,long expires){
        return copyrightRevealAllowed(smart,verifyOnly,pack,stage,requested,matching,uncertain,approved,1,usedScroll,now,expires)
            &&stage==2&&requested==3&&matching==3&&roles==2&&labels==0&&hidden==0&&focusedRoles==0
            &&scrollSurfaces==1&&documentScrollable&&exactPair&&!usedFocus&&!usedReveal;
    }
    static boolean fieldFocusAllowed(boolean visible,boolean role,boolean writable,boolean focusAction,boolean alreadyFocused,boolean used,
            boolean uncertain,boolean approved,long now,long expires){
        return visible&&role&&!writable&&focusAction&&!alreadyFocused&&!used&&!uncertain&&approved&&now>=0&&now<expires;
    }
    /** Focus only the next exact empty non-writable native row, after every
     * earlier request is independently matched. Focus changes no text and
     * consumes its own one-time budget; all normal write proofs still apply. */
    static boolean nativeNextFocusAllowed(boolean smart,boolean verifyOnly,int navigation,int stage,
            int target,int present,int matching,int occupied,int ambiguous,int requested,
            boolean visible,boolean role,boolean writable,boolean focusAction,boolean focused,
            boolean used,boolean uncertain,boolean approved,long now,long expires){
        if(!smart||verifyOnly||(navigation!=2&&navigation!=3)||(stage!=0&&stage!=2)||target<0||target>2)return false;
        FillAction expected=target==0?FillAction.WRITE_TITLE:target==1?FillAction.WRITE_DESCRIPTION:FillAction.WRITE_COPYRIGHT;
        return fillPlan(present,matching,occupied,ambiguous,requested)==expected
            &&fieldFocusAllowed(visible,role,writable,focusAction,focused,used,uncertain,approved,now,expires);
    }
    /** A smart-created form or any dispatched text requires its established
     * three-field readback before proceeding to the upload editor. An explicit
     * existing-editor/manual path without a dispatched form stays compatible. */
    static boolean smartUploadReadbackAllowed(boolean smart,int navigation,int requested,boolean verified){
        return !smart||verified||navigation!=2&&requested==0;
    }
    // Between the two scheduled reads, a Chrome event can arrive too
    // early. Keeping the first observation is NOT a second observation or
    // permission to write. Only the identical verified document/scope may
    // survive this bounded, read-only pause.
    static boolean nativeRowScheduledHold(boolean nativeObservation,boolean exactScope,
            boolean preflight,boolean authorized,long first,long now,long next,long deadline,long expires){
        return nativeObservation&&exactScope&&preflight&&authorized&&first>=0&&now>=first
            &&now-first<=10000&&now<next&&next<=deadline&&now<deadline&&now<expires;
    }
    static boolean nativeRowFreshPair(boolean same,long first,long now){
        return same&&first>=0&&now>=first&&now-first<=10000;
    }
    // The first independently refreshed read may be reported, but cannot
    // request any reveal, write, or mark a completed form until a second
    // independent observation is stable.
    static boolean nativeRowAdvanceAllowed(boolean nativeRows,boolean stable){
        return !nativeRows||stable;
    }
    static boolean fieldGeometryStable(boolean smart,boolean verifyOnly,boolean pair,boolean same,int pack,int stage,
            boolean uncertain,boolean approved,long first,long now,long expires){
        return smart&&!verifyOnly&&pair&&same&&validPack(pack)&&(stage==0||stage==2)&&!uncertain&&approved
            &&first>=0&&now>=first&&now-first>=1500&&now<expires;
    }
    static boolean fieldLabelsAllowed(int type,String... labels){
        boolean matched=false;
        for(String label:labels){
            if(label==null||label.trim().isEmpty())continue;
            // Conflicting or unknown non-empty metadata must not authorize a write.
            if(type<2&&label.trim().equalsIgnoreCase("English"))continue;
            if(!matchField(label,type))return false;
            matched=true;
        }
        return matched;
    }
    // Blank metadata or an explicit English language qualifier may need a scoped
    // row label, but unknown/conflicting metadata can never be overridden.
    static boolean fieldMetadataAllowsRow(int type,String... labels){
        if(type<0||type>2)return false;
        for(String label:labels){
            if(label==null||label.trim().isEmpty()||matchField(label,type))continue;
            if(type<2&&label.trim().equalsIgnoreCase("English"))continue;
            return false;
        }
        return true;
    }
    // One read-only tree-mode recheck per pack and requested-field mask. No
    // replay of ACTION_SET_TEXT, upload or a phase with ambiguous/occupied data.
    static int formReadbackBit(int pack,int requested){return validPack(pack)&&requested>=0&&requested<=7?1<<(pack*8+requested):0;}
    static boolean formReadbackRecoveryAllowed(boolean smart,boolean verifyOnly,int pack,int stage,int requested,
            boolean uncertain,boolean approved,int used,boolean waiting,boolean same,long since,long now,long expires){
        int bit=formReadbackBit(pack,requested);
        return smart&&!verifyOnly&&bit!=0&&(stage==0||stage==2)&&!uncertain&&approved&&waiting&&(used&bit)==0
            &&same&&since>=0&&now>=since&&now-since>=1500&&now<expires;
    }
    static boolean pickerFileRowAllowed(boolean rootVerified,int lists,int matchingRows,int conflictingFiles,
            boolean nativeRow,boolean clickable,boolean foreground,boolean approved){
        return rootVerified&&lists==1&&matchingRows==1&&conflictingFiles==0&&nativeRow&&clickable&&foreground&&approved;
    }
    static boolean observeAfterFileRequest(boolean smart,boolean checkpointSaved,long now,long expires){
        return smart&&checkpointSaved&&now>=0&&now<expires;
    }
    static boolean pickerFileStable(boolean sameWindowPack,long since,long now,long pickerDeadline,long expires){
        return sameWindowPack&&since>=0&&now>=since&&now-since>=1000&&now<pickerDeadline&&now<expires;
    }
    static boolean fieldRowAllowed(boolean compatible,int editableCount,int exactLabels,int conflictingLabels){
        return compatible&&editableCount==1&&exactLabels==1&&conflictingLabels==0;
    }
    static int displayCount(String text,String description){
        int found=0;
        for(int n:new int[]{8,16,24,32,40}){
            String value=Integer.toString(n);
            for(String label:new String[]{text,description})
                if((value+"張").equals(label)||(value+" 張").equals(label)||(value+" stickers").equals(label)){
                    if(found!=0&&found!=n)return -1;
                    found=n;
                }
        }
        return found;
    }
    static boolean countEvidenceAllowed(int desired,int other,int interactive,int selected,int selectedDesired){
        if(desired!=1)return false;
        if(interactive>0)return selected==1&&selectedDesired==1;
        return other==0&&selected==0&&selectedDesired==0;
    }
    static int countOptionBit(int count){
        return count==8||count==16||count==24||count==32||count==40?1<<(count/8-1):0;
    }
    static boolean countGroupAllowed(int optionMask,int options,int checked,boolean isolated){
        return optionMask==31&&options==5&&checked==1&&isolated;
    }
    // Do not infer empty image slots from absence of pictures, or from a
    // generic numerical counter elsewhere on the page.
    static boolean explicitEmptyUpload(String raw){
        return UploadReadbackPolicy.explicitCount(raw)==0;
    }
    /** A launcher click may be applied asynchronously even if Android returns
     * false. Wait for the native picker under the original bounded deadline. */
    static long pickerEntryDeadline(long now,long expires){
        return now<0||now>=expires?-1:now+Math.min(45000L,expires-now);
    }
    static boolean newCountChoiceAllowed(boolean smart,boolean verifiedNewForm,int navigation,int stage,boolean requested,
            boolean emptyUploads,boolean group,boolean uncertain,boolean approved,long now,long expires){
        return smart&&verifiedNewForm&&navigation==2&&stage==2&&!requested&&emptyUploads&&group
            &&!uncertain&&approved&&now>=0&&now<expires;
    }
    static boolean pickerDrawerLabel(String label){
        return "顯示根目錄".equals(label)||"Show roots".equals(label);
    }
    static boolean countLabel(int pack,String label){
        if(!validPack(pack)||label==null)return false;
        String count=Integer.toString(COUNTS[pack]);
        return label.equals(count+"張")||label.equals(count+" 張")||label.equals(count+" stickers");
    }
    // The real LINE chooser may say only 新增/New. Match its complete action group,
    // not the similarly labelled persistent sidebar or management filter row.
    static boolean actualChooserAllowed(int stage,boolean threeDistinctOptions,int unlinkedTitles,int competingActions){
        return stage==1&&threeDistinctOptions&&unlinkedTitles==1&&competingActions==0;
    }
    // An independently verified page body may have a flattened accessibility tree.
    // The title must be non-action text; sidebar labels alone are not page evidence.
    static boolean standaloneChooser(int stage,int newTitles,int managerTitles,boolean distinctOptions,boolean editable){
        return stage>=0&&stage<=2&&newTitles==1&&managerTitles==0&&distinctOptions&&!editable;
    }
    // A standalone chooser is a navigation-only page. Instead of first issuing
    // an accessibility click that Chrome may acknowledge without navigating,
    // a fresh consent may use one point-proven gesture as the FIRST type choice.
    static boolean directChooserEligible(boolean standalone,boolean existing,boolean smart,boolean verifyOnly,
            int navigation,int stage,int fillRequested,int retries,boolean batchNeedsManager,boolean uncertain,boolean approved,long now,long expires){
        return standalone&&!existing&&smart&&!verifyOnly&&(navigation==0||navigation==1)&&stage==0
            &&fillRequested==0&&(retries==0||navigation==1&&retries==1)&&!batchNeedsManager&&!uncertain&&approved&&now>=0&&now<expires;
    }
    static boolean directChooserStable(boolean sameWindowPhase,long since,long now,long expires){
        return sameWindowPhase&&since>=0&&now>=since&&now-since>=1500&&now<expires;
    }
    static boolean navigationTapPhase(int targetPhase,int currentPhase,int retries,boolean directChooser){
        if(directChooser)return targetPhase==2&&(currentPhase==0&&retries==0||currentPhase==1&&(retries==0||retries==1));
        return (targetPhase==1||targetPhase==2)&&targetPhase==currentPhase&&retries==1;
    }
    // Two fresh observations of the same verified screen are required. Retry only
    // the navigation that opens a page, never fill, Save, ZIP selection or submission.
    static boolean navigationRetryAllowed(int stage,boolean managerBody,boolean chooserBody,
            boolean existing,int retries,long requestedAt,long confirmedAt,long now,long expires){
        return (stage==1&&managerBody&&!chooserBody||stage==2&&chooserBody&&!managerBody)
            &&!existing&&retries==0&&requestedAt>0&&confirmedAt>=requestedAt
            &&now>=confirmedAt&&now-requestedAt>=5000&&now-confirmedAt>=1500&&now<expires;
    }
    // Active (touch) and input-focus are different Android flags. Require
    // a unique identified target application, matching fresh active Chrome root,
    // one positive foreground signal, no competing foreground app, and the actual
    // touchable point rather than the entire possibly clipped control rectangle.
    static boolean navigationWindowAllowed(int stage,int matches,boolean app,boolean display,
            boolean active,boolean focused,boolean rootMatches,boolean touchable,int otherApps,
            int competing,int overlays,int subtreeCount,int conflicts){
        return (stage==1||stage==2)&&matches==1&&app&&display&&(active||focused)&&rootMatches&&touchable
            &&otherApps==0&&competing==0&&overlays==0&&subtreeCount>=1&&subtreeCount<=8&&conflicts==0;
    }
    // A missing proof may be re-observed briefly without ever issuing a gesture.
    static boolean navigationProofRetryAllowed(boolean transientProof,boolean dispatched,long now,long until,long expires){
        return transientProof&&!dispatched&&now>=0&&now<until&&now<expires;
    }
    enum Navigation { WAIT, NEW, STICKER_TYPE, EXISTING }
    // These transitions only open a form; no Save, purchase, terms, or submission action.
    // A matching visible draft always wins over navigation. A blank new form still requires owner review.
    static Navigation navigation(boolean manager,boolean typeChooser,boolean existing,boolean details,boolean stickers,int stage){
        return navigation(manager,typeChooser,existing,details,stickers,stage,false);
    }
    static Navigation navigation(boolean manager,boolean typeChooser,boolean existing,boolean details,boolean stickers,int stage,boolean uniqueChooserHeading){
        if(details||stickers)return Navigation.WAIT;
        // A persistent management sidebar may coexist with the actual type heading.
        // Only a freshly requested type screen with an independently verified heading qualifies.
        if(manager&&typeChooser){
            return stage==1&&uniqueChooserHeading&&!existing?Navigation.STICKER_TYPE:Navigation.WAIT;
        }
        if(!manager&&!typeChooser)return Navigation.WAIT;
        if(existing)return Navigation.EXISTING;
        if(manager&&stage==0)return Navigation.NEW;
        if(typeChooser&&stage==1)return Navigation.STICKER_TYPE;
        return Navigation.WAIT;
    }
    static boolean draftCardAllowed(int titleMatches,int editingMatches,int editActions,boolean otherSeries){
        return titleMatches==1&&editingMatches==1&&editActions==1&&!otherSeries;
    }
    // Read-only existing draft evidence is independent from navigation and review.
    static boolean ownerEditingCardAllowed(int titles,int editing,int edits,int reviews,boolean other){
        return draftCardAllowed(titles,editing,edits,other)&&reviews==0;
    }
    // Narrow exact labels only; screen observation is not a LINE-issued receipt.
    static boolean reviewLabel(String label){
        return "審查中".equals(label)||"審核中".equals(label)||"In Review".equals(label)||"Under Review".equals(label)||"等待審核".equals(label)||"Waiting for Review".equals(label);
    }
    static boolean reviewCardAllowed(int titles,int reviews,int editing,int previews,boolean other){
        return titles==1&&reviews==1&&editing==0&&previews==1&&!other;
    }
    // Continue only a read-only check after the smart selector accepted a request,
    // never extend the original consent deadline or infer upload success.
    static boolean followReviewAfterPicker(boolean smart,boolean clicked,long now,long expires){
        return smart&&clicked&&now>=0&&now<expires;
    }
    enum SmartAction { WAIT, FILL, UPLOAD }
    /** Only one unambiguous official editing screen may trigger an action. */
    static SmartAction smartAction(boolean details,boolean stickers,boolean fillRequested) {
        if(details==stickers)return SmartAction.WAIT;
        if(stickers)return SmartAction.UPLOAD;
        return fillRequested?SmartAction.WAIT:SmartAction.FILL;
    }
    static boolean validPack(int pack) {return pack>=0 && pack<4;}
    // Exact, bounded official labels after only presentation normalization.
    // A read-only heading may be disabled in Chrome's accessibility model.
    static String markerText(String name){
        if(name==null)return "";
        String label=java.text.Normalizer.normalize(name,java.text.Normalizer.Form.NFKC)
            .replaceAll("[\\s\\p{Z}]+"," ").trim().toLowerCase(Locale.ROOT);
        if(label.startsWith("✓")||label.startsWith("✔")||label.startsWith("*"))label=label.substring(1).trim();
        if(label.endsWith(":")||label.endsWith("*"))label=label.substring(0,label.length()-1).trim();
        return label;
    }
    static final int DETAILS_HEADING=1, TYPE_MARKER=2, LANGUAGE_MARKER=4, TITLE_MARKER=8,
        DESCRIPTION_MARKER=16, COPYRIGHT_MARKER=32, SALES_MARKER=64, EDIT_MARKER=128;
    /** Normalize only exact control labels, allowing the official New icon's
     * plus prefix. Never use a substring, position or unlabelled action. */
    static boolean actionLabel(String raw,String a,String b){
        String label=markerText(raw),one=markerText(a),two=markerText(b);
        if(label.equals(one)||label.equals(two))return true;
        return one.equals("新增")&&two.equals("new")&&label.startsWith("+")
            &&(label.substring(1).trim().equals(one)||label.substring(1).trim().equals(two));
    }
    static boolean actionDecoration(String raw,String a,String b){
        return markerText(raw).isEmpty()||(markerText(a).equals("新增")&&markerText(b).equals("new")&&markerText(raw).equals("+"));
    }
    static boolean managerSurface(int unlinkedTitles,boolean title,boolean traffic,boolean military,
            boolean threeFilters,boolean search,boolean chooser,boolean details){
        if(chooser||details||unlinkedTitles>1)return false;
        return unlinkedTitles==1||(title&&(traffic||military||threeFilters&&search))||(traffic&&military);
    }
    // This account has two pre-existing products. A manager heading alone is
    // not a populated list: LINE can expose the New control over loading cards.
    // Require recognizable existing product evidence and either both known
    // titles or at least two exact preview labels, then a separate stable read.
    static int managerListEvidence(boolean traffic,boolean military,int previews){
        if(previews<0||previews>32||(!traffic&&!military)||(!(traffic&&military)&&previews<2))return 0;
        return (traffic?1:0)|(military?2:0)|(previews<<2);
    }
    // Narrow fallback for Chrome's under-reported accessibility visibility.
    // Only exact geometry-backed, populated manager evidence can open an unsaved
    // New page. Hidden form controls, chooser options and ZIP actions never use it.
    static boolean managerGeometryEvidence(int total,int visible,int headings,boolean traffic,boolean military,
            int newControls,boolean existing,boolean incompatible,boolean geometry){
        return total>=20&&visible>0&&visible<=total/4&&headings==1&&traffic&&military
            &&newControls==1&&!existing&&!incompatible&&geometry;
    }
    static boolean managerGeometryAllowed(boolean evidence,boolean smart,boolean verifyOnly,int pack,int navigation,
            int stage,int fillRequested,boolean uncertainOrReviewed,boolean approved,boolean batchReady,
            boolean sameWindowControl,long first,long now,long expires){
        return evidence&&smart&&!verifyOnly&&validPack(pack)&&navigation==0&&stage==0&&fillRequested==0
            &&!uncertainOrReviewed&&approved&&batchReady&&sameWindowControl&&first>=0&&now>=first
            &&now-first>=1500&&now<expires;
    }
    // Chrome may return the same sparse cached virtual tree even while its
    // composited page changed. A cache re-read is not permission to act.
    // Exactly two bounded strategies per pack/navigation phase, no page action.
    static boolean sparseCacheEvidence(int total,int visible,boolean manager,boolean chooser,boolean existing){
        return total>=20&&visible>0&&visible<=total/4&&!manager&&!chooser&&!existing;
    }
    // Schedule a read-only recapture on the first independently trusted
    // sparse sample. Waiting for a second stale sample can deadlock on TLS
    // panel transitions. This NEVER grants page/action proof; the recapture
    // is later bound to the original window, stage, pack and original expiry.
    static boolean sparseCacheScheduleAllowed(boolean smart,boolean verifyOnly,int pack,int navigation,int stage,int requested,
            boolean uncertain,boolean approved,boolean evidence,boolean trustedDocument,int attempt,long now,long expires){
        return smart&&!verifyOnly&&treeRecoveryBit(pack,navigation)!=0&&stage==0&&requested==0&&!uncertain&&approved
            &&evidence&&trustedDocument&&attempt>=0&&attempt<2&&now>=0&&now<expires;
    }
    static boolean sparseFreshReadAllowed(int scheduledPhase,int currentPhase,int scheduledWindow,int currentWindow,
            int remaining,long now,long deadline,long expires){
        return scheduledPhase!=0&&scheduledPhase==currentPhase&&scheduledWindow>=0&&scheduledWindow==currentWindow
            &&remaining>0&&remaining<=2&&now>=0&&now<deadline&&now<expires;
    }
    // Cache recapture is a read-only operation. Require the original exact
    // URL and current trusted origin BEFORE spending a bounded read. Explicit
    // HTTPS or a direct native secure indicator is enough only when there is
    // no unfinished native proof exchange. The recapture itself is rechecked.
    static boolean cacheReadPreflight(String scheduledAddress,String currentAddress,boolean pendingProof,
            boolean matchingProof,boolean positive,boolean negative){
        return scheduledAddress!=null&&scheduledAddress.equals(currentAddress)&&!negative
            &&(pendingProof?matchingProof&&official(currentAddress,true):official(currentAddress,positive));
    }
    static boolean managerListStable(int evidence,boolean sameWindowPackPhase,long since,long now,long expires){
        return evidence>0&&sameWindowPackPhase&&since>=0&&now>=since&&now-since>=1500&&now<expires;
    }
    static boolean rejectedNavigationMayObserve(Navigation action,boolean smart,boolean verifyOnly,int stage,
            int fillRequested,boolean uncertain,long now,long expires){
        return (action==Navigation.NEW||action==Navigation.STICKER_TYPE)&&smart&&!verifyOnly
            &&stage==0&&fillRequested==0&&!uncertain&&now>=0&&now<expires;
    }
    /** Negative evidence only. Manager cards can break a product name inside a
     * word or include its price/status in the same accessibility label.
     * Conservatively block a possible existing series, but NEVER use this
     * fuzzy match to pick a card, confirm an upload/review, or allow a write. */
    static boolean possibleExistingSeries(int pack,String raw){
        if(!validPack(pack)||raw==null||raw.isEmpty())return false;
        String compact=compactBlockingTitle(raw);
        return compact.contains(compactBlockingTitle(TITLES[pack]))
            ||compact.contains(compactBlockingTitle(SERIES[pack]));
    }
    private static String compactBlockingTitle(String raw){
        return java.text.Normalizer.normalize(raw,java.text.Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Z}\\p{Cf}]+","");
    }
    static boolean existingSeriesBlocksSmartEntry(int pack,int navigation,int stage,
            boolean editable,boolean password,String text,String description){
        return stage==0&&(navigation==0||navigation==1)&&!editable&&!password
            &&(possibleExistingSeries(pack,text)||possibleExistingSeries(pack,description));
    }
    static boolean knownTraffic(String raw){return markerText(raw).equals("sticker heart - traffic life");}
    static boolean knownMilitary(String raw){
        String label=markerText(raw);
        return label.equals("軍人日常篇")||label.equals("貼圖傳心 - 軍人日常篇")||label.equals("貼圖傳心-軍人日常篇");
    }
    static int detailMarker(String raw){
        String label=markerText(raw);
        if(label.equals("貼圖詳細內容")||label.equals("貼圖詳細資訊")||label.equals("sticker details"))return DETAILS_HEADING;
        if(label.equals("貼圖種類")||label.equals("貼圖類型")||label.equals("sticker type"))return TYPE_MARKER;
        if(label.equals("語言")||label.equals("language")||label.equals("語言 english")||label.equals("language english"))return LANGUAGE_MARKER;
        if(matchField(raw,0))return TITLE_MARKER;
        if(matchField(raw,1))return DESCRIPTION_MARKER;
        if(matchField(raw,2))return COPYRIGHT_MARKER;
        if(label.equals("販賣資訊")||label.equals("販售資訊")||label.equals("sales information"))return SALES_MARKER;
        if(label.equals("編輯貼圖")||label.equals("edit stickers"))return EDIT_MARKER;
        return 0;
    }
    // A rich but stale native snapshot after choosing Sticker can report
    // zero visible form markers. Its visible ratio is not a valid reason to
    // skip one bounded read-only form recapture. Never authorize a click/write.
    static boolean postTypeReadAllowed(boolean smart,boolean verifyOnly,int pack,int navigation,int stage,int requested,
            boolean approved,boolean uncertain,boolean batchReady,boolean trustedDocument,
            boolean manager,boolean chooser,boolean existing,boolean editing,long requestedAt,long now,long expires){
        return smart&&!verifyOnly&&validPack(pack)&&navigation==2&&(stage==0||stage==2)
            &&requested>=0&&requested<=7&&(stage==2||requested==0)&&approved&&!uncertain&&batchReady&&trustedDocument
            &&!manager&&!chooser&&!existing&&!editing&&requestedAt>0&&now>=requestedAt&&now<expires;
    }
    // This is a route to native row PROOF only, not to ordinary geometric
    // writes. Exact structural markers may be offscreen in Chrome's desktop
    // tree. The observed five-role form can have only one proven auxiliary.
    // Allow bounded inspection of every role; no unknown role becomes writable.
    static boolean postTypeStructuralCandidate(boolean allowed,int visibleMarkers,int rawMarkers,int textRoles,int auxiliary){
        int required=DETAILS_HEADING|TYPE_MARKER|SALES_MARKER|TITLE_MARKER|DESCRIPTION_MARKER|COPYRIGHT_MARKER;
        return allowed&&(visibleMarkers&EDIT_MARKER)==0&&(rawMarkers&EDIT_MARKER)==0
            &&(rawMarkers&required)==required&&textRoles>=2&&textRoles<=5&&auxiliary>=0&&auxiliary<=2
            &&textRoles-auxiliary>=2;
    }
    // Do not use a count of unknown roles as field identity. If there are
    // more than three unexcluded roles, require ALL THREE distinct native
    // row proofs and reject any remaining role with target evidence or a
    // missing exclusive scope. No partial proof can authorize a write here.
    static boolean nativeRowProofSetAllowed(int total,int excluded,int proven,int ambiguous,int unassignedConflict){
        int roles=total-excluded;
        if(total<2||total>5||excluded<0||excluded>2||roles<2||roles>5
            ||(proven&~7)!=0||Integer.bitCount(proven)>roles||ambiguous!=0||unassignedConflict!=0)return false;
        return roles>3?proven==7:(proven&3)==3;
    }
    static boolean targetFieldMetadata(String... labels){
        for(String label:labels)for(int type=0;type<3;type++)if(matchField(label,type))return true;
        return false;
    }
    static boolean targetFieldLimit(int max){return max==40||max==160||max==50;}

    static boolean detailsSurface(int markers,boolean uniquePair){
        if((markers&DETAILS_HEADING)!=0)return true;
        boolean labels=(markers&(TITLE_MARKER|DESCRIPTION_MARKER))==(TITLE_MARKER|DESCRIPTION_MARKER);
        boolean type=(markers&TYPE_MARKER)!=0,language=(markers&LANGUAGE_MARKER)!=0,sales=(markers&SALES_MARKER)!=0,
            copyright=(markers&COPYRIGHT_MARKER)!=0;
        // Alternative form proof uses independent exact official sections, not
        // the sidebar New label, an unknown page or arbitrary text inputs.
        return (type&&(language||sales)&&(labels||uniquePair))||(sales&&copyright&&labels&&uniquePair);
    }
    static boolean partialDetailsSurface(int markers){
        return (markers&(TITLE_MARKER|DESCRIPTION_MARKER))==(TITLE_MARKER|DESCRIPTION_MARKER)
            ||(markers&DETAILS_HEADING)!=0;
    }
    static boolean matchField(String name, int field) {
        if(name==null) return false;
        String label=markerText(name);
        switch(field) {
            case 0:return label.equals("標題")||label.equals("title")||label.equals("貼圖名稱")||label.equals("標題 english")||label.equals("title english");
            case 1:return label.equals("貼圖說明")||label.equals("description")||label.equals("sticker description")||label.equals("貼圖說明 english")||label.equals("description english")||label.equals("sticker description english");
            case 2:return label.equals("版權")||label.equals("版權標記")||label.equals("copyright")||label.equals("copyright notice");
            default:return false;
        }
    }
    static boolean mayFill(String current,String desired) {
        return current!=null&&(current.isEmpty()||current.equals(desired));
    }
    static boolean uploadAllowed(int pack, String title, String status, String count) {
        return validPack(pack)&&TITLES[pack].equals(title)
            &&("編輯中".equals(status)||"Editing".equals(status))
            &&(Integer.toString(COUNTS[pack]).equals(count)|| (COUNTS[pack]+"張").equals(count));
    }
    static boolean pickerAllowed(int pack,String root,String file) {
        return pickerAllowed(pack,"tw.stickerheart.verification",root,file);
    }
    static boolean pickerAllowed(int pack,String pkg,String root,String file){
        return validPack(pack)&&root(pkg).equals(root)&&FILES[pack].equals(file);
    }
}
