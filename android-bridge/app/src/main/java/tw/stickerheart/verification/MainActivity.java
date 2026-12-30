package tw.stickerheart.verification;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import java.io.*;
import androidx.core.content.FileProvider;
import android.widget.*;
import androidx.fragment.app.FragmentActivity;
import androidx.biometric.BiometricPrompt;
import androidx.biometric.BiometricManager;
import androidx.core.content.ContextCompat;
public class MainActivity extends FragmentActivity {
    private TextView status;
    private TextView assistReadiness;
    private PendingSourceStore pendingSources;
    private LocalSourceVault sourceVault;
    private SaleCheckpoint checkpoint;
    private long authorizedUntil;
    private boolean checking;
    private boolean autoPick;
    private boolean replaceRememberedSources;
    private final android.os.Handler assistHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private long refreshUntil;
    private long resumeChoiceUntil;
    private boolean resumeSmart;
    private boolean foreground;
    private final Runnable assistTick=new Runnable(){
        @Override public void run(){
            if(!foreground)return;
            if(!checking)refreshAssistReadiness();
            long now=android.os.SystemClock.elapsedRealtime();
            if(resumeChoiceUntil!=0){
                if(now>=resumeChoiceUntil){
                    resumeChoiceUntil=0;
                    status.setText("Android 本機輔助尚未恢復；ZIP 及資料保留，未操作官方頁");
                }
                else if(assistState()==AssistConnectionState.READY){
                    boolean smart=resumeSmart;
                    resumeChoiceUntil=0;
                    showAssist(smart);
                }
            }
            if(now<refreshUntil || resumeChoiceUntil>now || LocalFormAssistService.consentActive())assistHandler.postDelayed(this,500);
        }
    };
    private static final long AUTH_WINDOW_MS=60000L;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        pendingSources=new PendingSourceStore(this);
        sourceVault=new LocalSourceVault(new File(getNoBackupFilesDir(),"pending-source-vault"));
        sourceVault.pruneInterruptedCopies();
        checkpoint=new SaleCheckpoint(this);
        purgeExpiredZips();
        ApprovedZipProvider.purgeExpired(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32,64,32,32);
        status = new TextView(this);
        status.setTextSize(28);
        status.setText("StickerBridge 3.0｜"+(FormAssistPolicy.STABLE_PACKAGE.equals(getPackageName())?"固定更新版":"安全販售測試版")+"\n版本 "+installedVersionName()+"\n交通篇已送審；剩餘四套 88 張");
        layout.addView(status);
        Button smart = new Button(this);
        smart.setTextSize(28);
        smart.setText("一鍵智慧販售");
        smart.setOnClickListener(v -> {
            if(checking||resumeActiveAssist())return;
            if(checkpoint.ownerExistingMask()==15){openOwnerExistingDrafts();return;}
            // Phone checkpoints cannot prove whether a draft was already
            // created/uploaded in another authorized browser or device.
            // Never interpret a missing local checkpoint as a missing LINE item.
            if((checkpoint.uncertainMask()|checkpoint.observedMask())!=15){offerExistingDraftChoice();return;}
            startOriginalSmartFlow();
        });
        layout.addView(smart);
        Button assist=new Button(this);
        assist.setTextSize(28);
        assist.setText("本機填表／上傳輔助（測試）");
        assist.setOnClickListener(v->{if(!checking) showAssist();});
        layout.addView(assist);
        Button line=new Button(this);
        line.setTextSize(28);
        line.setText("LINE 官方管理頁");
        layout.addView(line);
        assistReadiness=new TextView(this);
        assistReadiness.setTextSize(20);
        layout.addView(assistReadiness);
        refreshAssistReadiness();
        Button creative=new Button(this);
        creative.setTextSize(28);
        creative.setText("本機創作／圖片文字辨識");
        creative.setOnClickListener(v->{
            if(checking||LocalFormAssistService.consentActive()||resumeChoiceUntil!=0){
                status.setText("既有販售流程進行中，請先安全完成或等待授權結束。");return;
            }
            startActivity(new Intent(this,CreativeInputActivity.class));
        });
        layout.addView(creative);
        Button button = new Button(this);
        button.setTextSize(28);
        button.setText("本機安全授權");
        layout.addView(button);
        Button pick = new Button(this);
        pick.setTextSize(28);
        pick.setText("授權後選擇私密 ZIP");
        layout.addView(pick);
        pick.setOnClickListener(v -> {
            if (checking||resumeActiveAssist()) return;
            if (authorizedUntil==0 || android.os.SystemClock.elapsedRealtime()>=authorizedUntil) { status.setText("請先完成本機授權"); return; }
            launchPicker(false);
        });
        Button clear=new Button(this);
        clear.setTextSize(28);
        clear.setText("清除交接 ZIP／解除記住來源");
        layout.addView(clear);
        clear.setOnClickListener(v -> {
            if (checking) return;
            resumeChoiceUntil=0;
            LocalFormAssistService.disarm();
            ApprovedZipProvider.clear(this);
            pendingSources.forget();
            sourceVault.clear();
            ApprovedZipProvider.refresh(this);
            status.setText("已撤除交接副本及記住來源；原始 ZIP 不變");
            refreshAssistReadiness();
        });
        line.setOnClickListener(v -> {if(!resumeActiveAssist()){resumeChoiceUntil=0;openLine();}});
        ScrollView scroll=new ScrollView(this);
        scroll.addView(layout);
        setContentView(scroll);
        button.setOnClickListener(v -> { if (!checking) startAuthorization(false); });
    }
    private void startOriginalSmartFlow(){
        if(checking||resumeActiveAssist())return;
        if(checkpoint.ownerExistingMask()==15){openOwnerExistingDrafts();return;}
        int remaining=15&~(checkpoint.uncertainMask()|checkpoint.observedMask());
        int approved=approvedMask();
        if(remaining==0||(approved&remaining)==remaining)showAssist(true);
        else startAuthorization(true);
    }
    private void offerExistingDraftChoice(){
        if(checking||resumeActiveAssist())return;
        final int pendingMask=15&~(checkpoint.uncertainMask()|checkpoint.observedMask());
        StringBuilder pendingNames=new StringBuilder();
        for(int i=0;i<4;i++)if((pendingMask&(1<<i))!=0)pendingNames.append("\n").append(FormAssistPolicy.SERIES[i]);
        new android.app.AlertDialog.Builder(this).setTitle("四套88張｜先確認官方草稿")
            .setMessage("宗教祭祀篇16張、生活篇8張、神明一篇40張、神明二篇24張。若已在LINE官方網站建立四套草稿（包含由其他手機或瀏覽器上傳），請選擇續接已有草稿；不會重新選ZIP、重複建立、修改或送審。您的一次確認只記錄本機防重傳狀態，不等於官方上傳或審查證據。\n\n只有已逐套核對以下本機待處理系列均尚未在官方建立，才可使用原流程："+pendingNames)
            .setPositiveButton("四套已建立，直接續接",(d,w)->{
                if(checking||resumeActiveAssist())return;
                if(!checkpoint.ownerReportedExisting(15)){status.setText("無法保存防重傳紀錄；未啟動");return;}
                refreshAssistReadiness();openOwnerExistingDrafts();
            })
            .setNeutralButton("確認待處理系列均不存在",(d,w)->{
                if(pendingMask!=(15&~(checkpoint.uncertainMask()|checkpoint.observedMask()))){status.setText("本機進度已改變，請重新核對；未啟動");return;}
                startOriginalSmartFlow();
            })
            .setNegativeButton("取消",null).show();
    }
    private void openOwnerExistingDrafts(){
        if(checking||resumeActiveAssist())return;
        if(checkpoint.ownerExistingMask()!=15)return;
        resumeChoiceUntil=0;
        int targets=checkpoint.reviewTargets();
        // Read-only if the owner previously granted Android assist. Otherwise
        // open the official manager without requiring new permissions,
        // biometrics, ZIP selection, or a write-capable arm.
        boolean armed=targets!=0&&assistEnabled()&&LocalFormAssistService.armReviewQueue(this,targets);
        status.setText("已續接本人確認的四套既有草稿；"+(armed?"僅唯讀核對官方狀態":"直接開啟官方管理頁，不啟動填表或上傳")+"。請依官方實際額度與狀態操作；未送審。");
        refreshAssistReadiness();openLine(armed);
    }
    private void startAuthorization(boolean automatic) {startAuthorization(automatic,false);}
    private void startAuthorization(boolean automatic,boolean replaceSources) {
            if(resumeActiveAssist())return;
            resumeChoiceUntil=0;
            LocalFormAssistService.disarm();
            authorizedUntil=0;
            autoPick=automatic;
            replaceRememberedSources=automatic&&replaceSources;
            int mode = BiometricManager.Authenticators.BIOMETRIC_STRONG;
            if (BiometricManager.from(this).canAuthenticate(mode) != BiometricManager.BIOMETRIC_SUCCESS) {
                android.app.KeyguardManager keyguard=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);
                if(keyguard!=null && keyguard.isDeviceSecure()){
                    Intent credential=keyguard.createConfirmDeviceCredentialIntent("本機安全驗證","僅授權本機素材，不代表 LINE 登入");
                    if(credential!=null){startActivityForResult(credential,automatic ? (replaceRememberedSources ? 46 : 45) : 43);return;}
                }
                status.setText("裝置未提供可用的本機安全授權"); return;
            }
            BiometricPrompt prompt = new BiometricPrompt(this, ContextCompat.getMainExecutor(this), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) { authorizationSucceeded(); }
                @Override public void onAuthenticationError(int code, CharSequence message) { authorizedUntil=0; autoPick=false; replaceRememberedSources=false; status.setText("授權未完成：" + message); }
                @Override public void onAuthenticationFailed() { authorizedUntil=0; status.setText("辨識未成功"); }
            });
            prompt.authenticate(new BiometricPrompt.PromptInfo.Builder().setTitle("本機安全驗證").setAllowedAuthenticators(mode).setNegativeButtonText("取消").build());

    }
    private void authorizationSucceeded() {
        authorizedUntil=android.os.SystemClock.elapsedRealtime()+AUTH_WINDOW_MS;
        status.setText("本機授權成功，並非 LINE 登入");
        boolean launch=autoPick,replace=replaceRememberedSources;
        autoPick=false;replaceRememberedSources=false;
        if(launch) launchPicker(true,replace);
    }
    private void launchPicker(boolean onlyPendingFour) {launchPicker(onlyPendingFour,false);}
    private void launchPicker(boolean onlyPendingFour,boolean replaceSources) {
        long readDeadline=authorizedUntil;
        authorizedUntil=0;
        if(onlyPendingFour&&!replaceSources){
            java.util.List<PendingSourceStore.Ref> refs=pendingSources.ready();
            if(!SourceRecoveryPolicy.authorizationActive(android.os.SystemClock.elapsedRealtime(),readDeadline)){
                status.setText("本機授權已逾時；原始來源保留，未交接");return;
            }
            java.util.List<LocalSourceVault.Entry> local=sourceVault.ready();
            SourceRecoveryPolicy.SourcePlan plan=SourceRecoveryPolicy.sourcePlan(local.size(),sourceVault.hasRecord(),refs.size(),pendingSources.hasRecord());
            if(plan==SourceRecoveryPolicy.SourcePlan.PRIVATE_COPY){
                validateBatch(new java.util.ArrayList<>(),true,java.util.Collections.emptyMap(),false,readDeadline,0,local);
                return;
            }
            if(plan==SourceRecoveryPolicy.SourcePlan.EXTERNAL_GRANTS){
                java.util.ArrayList<Uri> inputs=new java.util.ArrayList<>();
                java.util.HashMap<Uri,String> expected=new java.util.HashMap<>();
                for(PendingSourceStore.Ref ref:refs){inputs.add(ref.uri);expected.put(ref.uri,ref.sha256);}
                validateBatch(inputs,true,expected,false,readDeadline,0);
                return;
            }
            // An unavailable grant is not permission to forget the remaining
            // valid references or to silently replace their expected digests.
            if(plan==SourceRecoveryPolicy.SourcePlan.RECOVERY_REQUIRED){
                if(isFinishing()||isDestroyed())return;
                new android.app.AlertDialog.Builder(this)
                    .setTitle("原始 ZIP 來源暫不可用")
                    .setMessage("已保留原始來源紀錄或本機私密副本，但目前未能安全確認全部四套，未修改或上傳任何素材。可重新檢查，或由您明確重新核准四套。")
                    .setPositiveButton("重新檢查來源",(d,w)->startAuthorization(true))
                    .setNeutralButton("改選四套 ZIP",(d,w)->replaceSourcesWithinAuthorization(readDeadline))
                    .setNegativeButton("取消",null).show();
                return;
            }
            // No surprise picker indistinguishable from the upload picker.
            new android.app.AlertDialog.Builder(this)
                .setTitle("尚無可用原始 ZIP")
                .setMessage("需要一次核准 LINE_2 至 LINE_5 四套88張。請勿選 LINE_1 或全部貼圖。確認後會保留本機私密原始副本供下次安全續接，不上傳至雲端。")
                .setPositiveButton("選取四套 ZIP",(d,w)->replaceSourcesWithinAuthorization(readDeadline))
                .setNegativeButton("取消",null).show();
            return;
        }
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/zip");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        startActivityForResult(i,onlyPendingFour ? 44 : 42);
    }
    @Override protected void onResume(){
        super.onResume();
        foreground=true;
        refreshUntil=android.os.SystemClock.elapsedRealtime()+15000;
        assistHandler.removeCallbacks(assistTick);
        assistTick.run();
    }
    @Override protected void onPause(){
        foreground=false;
        assistHandler.removeCallbacks(assistTick);
        super.onPause();
    }
    private String installedVersionName(){
        try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
        catch(android.content.pm.PackageManager.NameNotFoundException ignored){return "未知";}
    }
    private AssistConnectionState assistState(){
        return LocalFormAssistService.connectionState(this);
    }
    private boolean assistEnabled(){return assistState()==AssistConnectionState.READY;}
    private int approvedMask(){
        int mask=0;
        for(int i=0;i<4;i++)if(LocalFormAssistService.approved(this,i))mask|=1<<i;
        return mask;
    }
    private String queueSummary(){
        int observed=Integer.bitCount(checkpoint.observedMask());
        int uncertain=Integer.bitCount(checkpoint.uncertainMask()&~checkpoint.observedMask());
        int fullScreen=Integer.bitCount(checkpoint.uploadedScreenMask());
        return "\n四套：畫面審查中 "+observed+"/4｜待核對 "+uncertain+"（曾見完整張數 "+fullScreen+"）｜待處理 "+(4-observed-uncertain)
            +"\n本人確認已有草稿 "+Integer.bitCount(checkpoint.ownerExistingMask())+"/4"
            +"｜曾見官方編輯中 "+Integer.bitCount(checkpoint.observedEditingMask())+"/4（不代表完整上傳或送審回執）";
    }
    private void verifyReview(int pack){
        if(resumeActiveAssist())return;
        if(!assistEnabled()){status.setText("本機輔助未連線；無法唯讀核對");return;}
        LocalFormAssistService.armReview(pack);
        refreshAssistReadiness();
        openLine(true);
    }
    private void offerQueueReview(boolean offerPrepare){
        int requested=checkpoint.reviewTargets();
        if(requested==0){choosePack(true);return;}
        StringBuilder names=new StringBuilder();
        for(int i=0;i<4;i++)if((requested&(1<<i))!=0)names.append("\n").append(FormAssistPolicy.SERIES[i]);
        android.app.AlertDialog.Builder dialog=new android.app.AlertDialog.Builder(this)
            .setTitle("集中核對待確認系列")
            .setMessage("僅讀取官方管理頁下列商品的明確審查狀態，不選檔、不修改、不送審，不需要重新核准 ZIP。"+names+queueSummary())
            .setPositiveButton("開始唯讀核對",(d,w)->{
                if(!assistEnabled()){status.setText("本機輔助未連線；未操作官方頁");return;}
                if(resumeActiveAssist())return;
                if(!LocalFormAssistService.armReviewQueue(this,requested)){refreshAssistReadiness();return;}
                refreshAssistReadiness();openLine(true);
            })
            .setNegativeButton("取消",null);
        if(offerPrepare)dialog.setNeutralButton("準備其他待處理系列",(d,w)->startAuthorization(true));
        else dialog.setNeutralButton("選擇其他系列",(d,w)->choosePack(true));
        dialog.show();
    }
    private void refreshAssistReadiness(){
        if(assistReadiness==null)return;
        int ready=0;
        for(int i=0;i<4;i++)if(LocalFormAssistService.approved(this,i))ready++;
        int originals=pendingSources.ready().size(),local=sourceVault.ready().size();
        assistReadiness.setText("版本 "+installedVersionName()+"\n本機輔助 "+assistState().message+"｜核准 ZIP "+ready+"/4\n記住來源 "+Math.max(originals,local)+"/4\n原始授權 "+originals+"/4｜本機私密備份 "+local+"/4｜來源紀錄 "+pendingSources.rememberedCount()+"/4\n"
            +LocalFormAssistService.resultMessage()
            +(checkpoint.selected()>=0?"\n續接系列："+FormAssistPolicy.SERIES[checkpoint.selected()]:"")+queueSummary());
    }
    private void startAssist(int pack,boolean uploadMode){startAssist(pack,uploadMode,false);}
    private void startAssist(int pack,boolean uploadMode,boolean smartMode){
        if(resumeActiveAssist())return;
        if(!assistEnabled()){
            status.setText("本機輔助："+assistState().message+"；未操作官方頁");
            refreshAssistReadiness();return;
        }
        if(!LocalFormAssistService.approved(this,pack)){
            status.setText("指定 ZIP 核准已失效；未操作官方頁");
            refreshAssistReadiness();return;
        }
        if(checkpoint.observed(pack)){status.setText("此套曾顯示審查中，禁止再送");return;}
        if((smartMode||uploadMode)&&checkpoint.uncertain(pack)){
            status.setText("此套上傳結果待核對，未重複操作");refreshAssistReadiness();return;
        }
        if(smartMode&&!checkpoint.select(pack)){
            status.setText("無法安全保存續接紀錄；未操作官方頁");return;
        }
        if(smartMode)LocalFormAssistService.armSmart(pack);else LocalFormAssistService.arm(pack,uploadMode);
        refreshAssistReadiness();
        if(smartMode)launchSmartManager(pack);else resumeChrome();
    }
    private void showAssist(){showAssist(false);}
    private void showAssist(boolean smartMode) {
        if(resumeActiveAssist())return;
        resumeChoiceUntil=0;
        LocalFormAssistService.disarm();
        refreshAssistReadiness();
        AssistConnectionState connection=assistState();
        if(connection==AssistConnectionState.CONNECTING){
            resumeSmart=smartMode;
            resumeChoiceUntil=android.os.SystemClock.elapsedRealtime()+15000;
            status.setText("本機輔助已核准，正在等待 Android 恢復連線；連線後接續選擇系列，不需重新授權");
            assistHandler.removeCallbacks(assistTick);
            assistHandler.post(assistTick);
            return;
        }
        if(connection!=AssistConnectionState.READY){
            new android.app.AlertDialog.Builder(this)
                .setTitle("一次啟用本機輔助")
                .setMessage("開啟 StickerBridge 本機填表輔助後返回本頁。僅在您確認指定任務後，單套五分鐘、連續批次十五分鐘內辨識 Chrome 官方頁及系統選檔畫面；不讀取密碼、不傳送畫面、不自動送審。智慧模式於已核驗官方管理頁時可限次在手機內辨識畫面，畫面不儲存。")
                .setNegativeButton("取消",null)
                .setPositiveButton("開啟權限設定",(d,w)->{
                    // Resume only the selection dialog on return, never an armed action.
                    resumeSmart=smartMode;
                    resumeChoiceUntil=android.os.SystemClock.elapsedRealtime()+120000;
                    startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
                })
                .show();
            return;
        }
        if(smartMode){
            int approved=approvedMask();
            int reviews=checkpoint.reviewTargets();
            int eligible=BatchSalePolicy.eligible(15,approved,checkpoint.uncertainMask(),checkpoint.observedMask());
            // A timed-out batch must not silently skip the unresolved prior
            // packs. Offer one fresh consent for read-only verification first
            // and only then the still-eligible new packs.
            if(reviews!=0&&eligible!=0){confirmResumedBatch(reviews,eligible);return;}
            int next=checkpoint.next(approved);
            if(next>=0){
                if(Integer.bitCount(eligible)>=2)confirmBatch(eligible,next);
                else confirmPack(next,true,true);
                return;
            }
            if(checkpoint.reviewTargets()!=0){
                offerQueueReview((15&~(checkpoint.uncertainMask()|checkpoint.observedMask()))!=0);
                return;
            }
            new android.app.AlertDialog.Builder(this).setTitle("四套進度核對")
                .setMessage("無可直接續接的已核准系列。曾請求 ZIP 的商品需核對官方狀態；曾辨識審查中的商品不再操作。"+queueSummary())
                .setPositiveButton("核對或選擇系列",(x,y)->choosePack(true))
                .setNegativeButton("取消",null).show();
            return;
        }
        choosePack(smartMode);
    }
    private void confirmResumedBatch(int reviews,int nextPacks){
        StringBuilder detail=new StringBuilder("先唯讀核對（不再上傳）：");
        for(int i=0;i<4;i++)if((reviews&(1<<i))!=0)
            detail.append("\n").append(FormAssistPolicy.SERIES[i]).append(" ").append(FormAssistPolicy.COUNTS[i]).append(" 張");
        detail.append("\n\n全部核對為等待審核或審查中後，才接續：");
        for(int i=0;i<4;i++)if((nextPacks&(1<<i))!=0)
            detail.append("\n").append(FormAssistPolicy.SERIES[i]).append(" ").append(FormAssistPolicy.COUNTS[i]).append(" 張\n")
                .append(FormAssistPolicy.TITLES[i]).append("\n").append(FormAssistPolicy.DESCRIPTIONS[i]);
        detail.append("\n\n").append(FormAssistPolicy.COPYRIGHT)
            .append("；建議售價 NT$42 起。這是新的十五分鐘明確批次授權，不延長先前授權或 ZIP 有效期。")
            .append("待核對系列不會重選 ZIP、修改或送審。僅在官方管理頁核對後接續新增系列；")
            .append("新系列仍由您本人核對內容、儲存並確認送審。不代填登入資料或接受條款。")
            .append("僅在已核驗的官方管理頁節點不足時，限次以手機內影像辨識唯一新增，不保存或傳送影像。")
            .append(queueSummary());
        new android.app.AlertDialog.Builder(this)
            .setTitle("接續連續智慧販售")
            .setMessage(detail)
            .setPositiveButton("核對後接續",(d,w)->{
                if(resumeActiveAssist())return;
                if(!assistEnabled()||!LocalFormAssistService.armResumeBatch(this,reviews,nextPacks)){
                    status.setText("續接未啟動；核准或進度已變更，未操作官方頁");
                    refreshAssistReadiness();return;
                }
                refreshAssistReadiness();openLine(true);
            })
            .setNeutralButton("只核對",(d,w)->offerQueueReview(false))
            .setNegativeButton("取消",null).show();
    }
    private void confirmBatch(int requested,int first){
        StringBuilder details=new StringBuilder();
        int total=0;
        for(int i=0;i<4;i++)if((requested&(1<<i))!=0){
            total+=FormAssistPolicy.COUNTS[i];
            details.append("\n").append(FormAssistPolicy.SERIES[i]).append(" ").append(FormAssistPolicy.COUNTS[i]).append(" 張\n")
                .append(FormAssistPolicy.TITLES[i]).append("\n").append(FormAssistPolicy.DESCRIPTIONS[i]).append("\n");
        }
        new android.app.AlertDialog.Builder(this)
            .setTitle("連續智慧販售｜"+Integer.bitCount(requested)+" 套 "+total+" 張")
            .setMessage(details+"\n"+FormAssistPolicy.COPYRIGHT+"；建議售價 NT$42 起。\n僅在本次十五分鐘明確批次授權內依序輔助，不延長既有 ZIP 有效期或自動續期。本次啟動會限一次直接請求 Chrome 開啟 LINE 官方管理頁（新分頁提示），不點擊廣告、不關閉舊分頁。僅在獨立核驗官方頁後操作；如 LINE 要求登入，只有本人可確認。僅當官方管理頁節點不足時，限次以本機影像辨識唯一新增按鍵；不保存或傳送影像。不代填登入資料。每套需您在 LINE 核對、儲存與正式確認；辨識上一套明確審查中才接續下一套；完整張數提示不等於送審。不代您接受條款或送審；中斷即保留進度。")
            .setPositiveButton("啟動連續智慧販售",(d,w)->{
                if(resumeActiveAssist())return;
                if(!assistEnabled()||!LocalFormAssistService.armBatch(this,requested,first)){
                    status.setText("連續輔助未啟動；核准或連線狀態已變更，原資料保留");
                    refreshAssistReadiness();return;
                }
                refreshAssistReadiness();
                launchSmartManager(first);
            })
            .setNeutralButton("單套續接",(d,w)->confirmPack(first,true,true))
            .setNegativeButton("取消",null).show();
    }
    private void choosePack(boolean smartMode){
        new android.app.AlertDialog.Builder(this)
            .setTitle("選擇待送審系列（請核對未重複建立）")
            .setItems(FormAssistPolicy.SERIES,(dialog,pack)->confirmPack(pack,smartMode,false))
            .setNegativeButton("取消",null).show();
    }
    private void confirmPack(int pack,boolean smartMode,boolean resumed){
        if(checkpoint.observed(pack)){
            new android.app.AlertDialog.Builder(this).setTitle(FormAssistPolicy.SERIES[pack]+"｜已辨識審查中")
                .setMessage("這是曾在官方畫面辨識到的狀態，不是 LINE 官方回執。為避免重複送審，停止修改。")
                .setPositiveButton("唯讀核對",(d,w)->verifyReview(pack))
                .setNegativeButton("取消",null).show();
            return;
        }
        if(checkpoint.ownerExisting(pack)){
            new android.app.AlertDialog.Builder(this)
                .setTitle(FormAssistPolicy.SERIES[pack]+"｜本人確認已有草稿")
                .setMessage("這套已被本人指定為既有官方草稿，僅核對，不重新建立、不重傳ZIP。若現有官方草稿與本機紀錄確實不符，須另行核對處理；不以本機標記冒充送審。")
                .setPositiveButton("開啟官方頁",(d,w)->{if(assistEnabled())verifyReview(pack);else openLine(false);})
                .setNegativeButton("取消",null).show();return;
        }
        if(checkpoint.uncertain(pack)){
            // No repeat without the owner's explicit check of the official upload page.
            new android.app.AlertDialog.Builder(this)
                .setTitle(FormAssistPolicy.SERIES[pack]+"｜上傳結果待核對")
                .setMessage((checkpoint.uploadedScreen(pack)?"曾在 LINE 官方編輯畫面兩次看到此套完整張數，但不是送審回執。請核對內容及官方狀態，勿重複上傳。\n":"")
                    +"請先在 LINE 官方頁確認指定草稿。只有您已確認此套尚未上傳、也未送審，才可重啟上傳輔助。")
                .setPositiveButton("唯讀核對官方頁",(d,w)->verifyReview(pack))
                .setNeutralButton("確認尚未上傳",(d,w)->{
                    if(checkpoint.ownerVerifiedNoUpload(pack))confirmPack(pack,smartMode,false);
                }).setNegativeButton("取消",null).show();
            return;
        }
        if(!LocalFormAssistService.approved(this,pack)){
            status.setText("指定 ZIP 核准已失效；未操作官方頁");return;
        }
        android.app.AlertDialog.Builder confirm=new android.app.AlertDialog.Builder(this)
            .setTitle((resumed?"接續｜":"")+FormAssistPolicy.SERIES[pack])
            .setMessage(FormAssistPolicy.TITLES[pack]+"\n"+FormAssistPolicy.DESCRIPTIONS[pack]+"\n"+FormAssistPolicy.COPYRIGHT+"\n"+FormAssistPolicy.COUNTS[pack]+" 張；建議售價 NT$42 起。請核對內容與官方商品。輔助不會儲存、接受條款或送審。智慧模式本次啟動會限一次直接請求 Chrome 開啟 LINE 官方管理頁（新分頁提示），不點擊廣告、不關閉舊分頁；如 LINE 要求登入，只有本人可確認。智慧模式於官方管理頁節點不足時，限次本機影像辨識唯一新增；不保存或傳送影像。選取 ZIP 後，在原授權期限內只唯讀核對指定商品，不會再選檔。")
            .setNegativeButton("取消",null);
        if(smartMode){
            confirm.setPositiveButton("啟動智慧販售輔助",(x,y)->startAssist(pack,true,true));
            if(resumed)confirm.setNeutralButton(checkpoint.reviewTargets()!=0?"核對待確認系列":"選擇其他系列",
                (x,y)->{if(checkpoint.reviewTargets()!=0)offerQueueReview(false);else choosePack(true);});
        }else{
            confirm.setNeutralButton("輔助選取 ZIP",(x,y)->startAssist(pack,true))
                .setPositiveButton("輔助填入空白資料",(x,y)->startAssist(pack,false));
        }
        confirm.show();
    }
    private void launchSmartManager(int pack){
        // This path is called only by an explicit confirmed fresh smart arm.
        // Dispatch directly from the foreground Activity, not a background
        // AccessibilityService and not a restored launcher task. Chrome may
        // reuse an existing session or ignore the new-tab hint; never close
        // any tab or use a browser redirect as proof of official origin.
        if(!LocalFormAssistService.reserveDirectManagerEntry(this,pack)){
            LocalFormAssistService.browserLaunchFailed();
            status.setText("本次官方管理頁請求未獲安全核准；原資料保留");
            refreshAssistReadiness();return;
        }
        try{
            startActivity(directManagerIntent());
            refreshAssistReadiness();
        }catch(android.content.ActivityNotFoundException|SecurityException e){
            LocalFormAssistService.browserLaunchFailed();
            status.setText("無法開啟 LINE 官方管理頁；未重試，原資料保留");
            refreshAssistReadiness();
        }
    }
    // Kept as a single deterministic builder so Android instrumentation
    // verifies the real production Intent without opening the live website.
    static Intent directManagerIntent(){
        return new Intent(Intent.ACTION_VIEW,Uri.parse(FormAssistPolicy.MANAGER_ENTRY))
            .setPackage(FormAssistPolicy.CHROME)
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .putExtra(android.provider.Browser.EXTRA_CREATE_NEW_TAB,true);
    }
    /**
     * A second tap during an already armed run is a continuation, NOT new
     * consent. Do not disarm, clear a requested-field mask, republish ZIPs,
     * reserve another manager entry, or extend the original deadline.
     * Only the explicit user tap brings the existing Chrome task forward.
     */
    private boolean resumeActiveAssist(){
        if(!LocalFormAssistService.consentActive())return false;
        resumeChoiceUntil=0;
        if(assistState()!=AssistConnectionState.READY){
            status.setText("本次輔助仍有原授權；等待 Android 連線，不重新啟動或重選 ZIP");
            refreshAssistReadiness();return true;
        }
        try{
            Intent existing=activeSaleResumeIntent(getPackageManager().getLaunchIntentForPackage(FormAssistPolicy.CHROME));
            if(existing==null||!LocalFormAssistService.consentActive()){
                status.setText("未能接續既有 Chrome；未重新啟動或送出請求，原資料保留");
            }else{
                status.setText("接續原本的一鍵智慧販售；不另開管理頁、不重送、不延長授權");
                startActivity(existing);
            }
        }catch(android.content.ActivityNotFoundException|SecurityException ignored){
            // A failed task switch is not a reason to erase an armed run.
            status.setText("既有 Chrome 暫時無法切回；未重送，保留原授權期限及進度");
        }
        refreshAssistReadiness();
        return true;
    }
    /** Use only the resolved Chrome launcher component, with no URL or
     * extras and no CLEAR_TASK, CLEAR_TOP, NEW_DOCUMENT or reset flags. */
    static Intent activeSaleResumeIntent(Intent resolved){
        if(resolved==null||resolved.getComponent()==null
                ||!FormAssistPolicy.CHROME.equals(resolved.getComponent().getPackageName()))return null;
        return new Intent(Intent.ACTION_MAIN)
            .setComponent(resolved.getComponent()).setPackage(FormAssistPolicy.CHROME)
            .addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }
    private void resumeChrome(){launchOfficial(true,true);}
    private void openLine(){openLine(false);}
    private void openLine(boolean armed){launchOfficial(armed,false);}
    private void launchOfficial(boolean armed,boolean resume){
        // Manual entry must never inherit a previously armed write or upload.
        if(!armed)LocalFormAssistService.disarm();
        try{
            Intent existing=getPackageManager().getLaunchIntentForPackage(FormAssistPolicy.CHROME);
            FormAssistPolicy.BrowserRoute route=FormAssistPolicy.browserRoute(existing!=null,armed,resume);
            if(route==FormAssistPolicy.BrowserRoute.BLOCK){
                LocalFormAssistService.browserLaunchFailed();
                status.setText("本機輔助僅支援 Chrome；已停止，未操作官方資料");
                refreshAssistReadiness();return;
            }
            if(route==FormAssistPolicy.BrowserRoute.CHROME_EXISTING){
                // Bring the existing Chrome task forward WITHOUT a URL, OAuth
                // request, tab replacement, or credential access. Its current
                // page remains untrusted until a fresh native origin/TLS check.
                if(existing==null){LocalFormAssistService.browserLaunchFailed();refreshAssistReadiness();return;}
                existing.setPackage(FormAssistPolicy.CHROME);
                startActivity(existing);
                return;
            }
            // An explicit manual manager action starts at the fixed official
            // manager, never at a previously failed OAuth-start address.
            // LINE itself may ask the owner to authenticate if needed.
            Intent line=new Intent(Intent.ACTION_VIEW,Uri.parse(FormAssistPolicy.MANAGER_ENTRY));
            if(route==FormAssistPolicy.BrowserRoute.CHROME_OFFICIAL){
                line.setPackage(FormAssistPolicy.CHROME);
                // Android's browser intent requests reuse of the calling app's own tab.
                // Browsers may ignore the hint; never close other tabs or bypass origin checks.
                line.putExtra(android.provider.Browser.EXTRA_APPLICATION_ID,getPackageName());
            }
            startActivity(line);
        }catch(android.content.ActivityNotFoundException|SecurityException e){
            if(armed)LocalFormAssistService.browserLaunchFailed();
            status.setText("無法開啟 LINE 官方網站；未繼續操作，原資料保留");
            refreshAssistReadiness();
        }
    }
    private String sourceName(Uri uri) {
        String name=null;
        try(android.database.Cursor c=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null && c.moveToFirst()) name=c.getString(0);
        }
        return name;
    }
    private String displayName(String name, int index) {
        if(name==null) name="ZIP-"+index;
        name=name.replaceFirst("(?i)\\.zip$","").replaceAll("[^A-Za-z0-9_-]","_");
        if(name.length()>50) name=name.substring(0,50);
        return index+"-"+name;
    }
    private void purgeExpiredZips() {
        File dir=new File(getCacheDir(),"private-zips");
        File[] files=dir.listFiles();
        if(files==null)return;
        long cutoff=System.currentTimeMillis()-24L*60*60*1000;
        for(File f:files) {
            if(f.isFile() && f.getName().startsWith("sticker-") && f.getName().endsWith(".zip") && f.lastModified()<cutoff) {
                try { revokeUriPermission(FileProvider.getUriForFile(this,getPackageName()+".privatezip",f),Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch(Exception ignored) {}
                f.delete();
            }
        }
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==43 || request==45 || request==46){
            if(result==RESULT_OK) { autoPick=request!=43; replaceRememberedSources=request==46; authorizationSucceeded(); }
            else { authorizedUntil=0; autoPick=false; replaceRememberedSources=false; status.setText("授權未完成"); }
            return;
        }
        if((request!=42 && request!=44) || result!=RESULT_OK || data==null) return;
        java.util.ArrayList<Uri> inputs=new java.util.ArrayList<>();
        android.content.ClipData clips=data.getClipData();
        if(clips!=null) {
            for(int i=0;i<clips.getItemCount();i++) {
                Uri u=clips.getItemAt(i).getUri();
                if(u!=null && !inputs.contains(u)) inputs.add(u);
            }
        } else if(data.getData()!=null) inputs.add(data.getData());
        final boolean four=request==44;
        boolean mayRemember=four && (data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0;
        validateBatch(inputs,four,java.util.Collections.emptyMap(),mayRemember);
    }
    private void validateBatch(java.util.ArrayList<Uri> inputs,boolean four,
            java.util.Map<Uri,String> expected,boolean mayRemember){
        validateBatch(inputs,four,expected,mayRemember,0,0);
    }
    // Source reads can fail transiently (provider loading or temporary I/O).
    // Distinguish them from mismatched bytes, invalid ZIPs and cache writes.
    private static final class SourceReadException extends IOException {
        SourceReadException(IOException cause){super(cause);}
    }
    private InputStream openSource(Uri input) throws IOException {
        try{
            InputStream in=getContentResolver().openInputStream(input);
            if(in==null)throw new IOException("Missing input");
            return in;
        }catch(IOException unavailable){throw new SourceReadException(unavailable);}
    }
    private static int readSource(InputStream in,byte[] buffer) throws IOException {
        try{return in.read(buffer);}
        catch(IOException unavailable){throw new SourceReadException(unavailable);}
    }
    private void validateBatch(java.util.ArrayList<Uri> inputs,boolean four,
            java.util.Map<Uri,String> expected,boolean mayRemember,long readDeadline,int retryCount){
        validateBatch(inputs,four,expected,mayRemember,readDeadline,retryCount,java.util.Collections.emptyList());
    }
    private void validateBatch(java.util.ArrayList<Uri> inputs,boolean four,
            java.util.Map<Uri,String> expected,boolean mayRemember,long readDeadline,int retryCount,
            java.util.List<LocalSourceVault.Entry> local){
        if(checking)return;
        final boolean fromVault=!local.isEmpty();
        final boolean reused=fromVault||!expected.isEmpty();
        final int inputCount=fromVault?local.size():inputs.size();
        if(fromVault&&(!four||!SourceRecoveryPolicy.authorizationActive(android.os.SystemClock.elapsedRealtime(),readDeadline))){
            status.setText("本機授權已逾時；私密來源保留，未交接");return;
        }
        if((four && inputCount!=4) || (!four && inputCount!=1 && inputCount!=5)) {
            status.setText(four ? "請只選 LINE_2.zip 至 LINE_5.zip（四套）" : "請選擇一個 ZIP 或五套不同 ZIP"); return;
        }
        purgeExpiredZips();
        checking=true;
        status.setText("正在本機檢查私密 ZIP");
        new Thread(() -> {
            java.util.ArrayList<File> files=new java.util.ArrayList<>();
            java.util.ArrayList<String> names=new java.util.ArrayList<>();
            java.util.ArrayList<Integer> counts=new java.util.ArrayList<>();
            java.util.ArrayList<PendingSourceStore.Ref> refs=new java.util.ArrayList<>();
            java.util.ArrayList<String> originalNames=new java.util.ArrayList<>(), fileHashes=new java.util.ArrayList<>();
            try {
                File dir=new File(getCacheDir(),"private-zips");
                if(!dir.exists() && !dir.mkdirs()) throw new IOException("Cache unavailable");
                long batchTotal=0;
                java.util.HashSet<String> hashes=new java.util.HashSet<>();
                java.util.HashSet<String> pendingNames=new java.util.HashSet<>();
                for(int position=0;position<inputCount;position++) {
                    if(reused&&!SourceRecoveryPolicy.authorizationActive(android.os.SystemClock.elapsedRealtime(),readDeadline))throw new IOException("Source read authorization expired");
                    LocalSourceVault.Entry entry=fromVault?local.get(position):null;
                    Uri input=fromVault?null:inputs.get(position);
                    if(!fromVault&&!"content".equals(input.getScheme())) throw new IOException("Invalid source");
                    File file=File.createTempFile("sticker-", ".zip",dir);
                    files.add(file);
                    java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
                    try(InputStream in=fromVault?new FileInputStream(entry.file):openSource(input); OutputStream out=new FileOutputStream(file)){
                        byte[] b=new byte[8192]; long total=0; int n;
                        while((n=readSource(in,b))!=-1){
                            if(reused&&!SourceRecoveryPolicy.authorizationActive(android.os.SystemClock.elapsedRealtime(),readDeadline))throw new IOException("Source read authorization expired");
                            total+=n; batchTotal+=n;
                            if(total>=60000000L || batchTotal>250L*1024*1024) throw new IOException("ZIP too large");
                            digest.update(b,0,n); out.write(b,0,n);
                        }
                    }
                    if(reused&&!SourceRecoveryPolicy.authorizationActive(android.os.SystemClock.elapsedRealtime(),readDeadline))throw new IOException("Source read authorization expired");
                    StringBuilder hex=new StringBuilder(64);
                    for(byte b:digest.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
                    String hash=hex.toString();
                    if(!hashes.add(hash))throw new IOException("Duplicate ZIP");
                    if(reused && !SourceRecoveryPolicy.sameDigest(hash,fromVault?entry.sha256:expected.get(input)))throw new IOException("Source has changed");
                    try(InputStream check=new FileInputStream(file)){ZipPolicy.validate(check);}
                    int count=0;
                    for(int candidate:new int[]{8,16,24,32,40}) {
                        if(tw.stickerheart.StaticZipValidator.INSTANCE.validate(file,candidate)){ count=candidate;break; }
                    }
                    if(count==0) throw new IOException("Static sticker ZIP invalid");
                    String original=fromVault?entry.name:sourceName(input);
                    if(four) {
                        String label=PendingSaleBatch.label(original,count);
                        if(!pendingNames.add(original)) throw new IOException("Duplicate series");
                        names.add(label);
                        if(!fromVault)refs.add(new PendingSourceStore.Ref(input,hash));
                        originalNames.add(original);
                    } else {
                        names.add(displayName(original,files.size())+"-"+count);
                    }
                    counts.add(count);fileHashes.add(hash);

                }
                if(four && pendingNames.size()!=4) throw new IOException("Pending series incomplete");
                if(inputs.size()==5){
                    java.util.Collections.sort(counts);
                    if(!counts.equals(java.util.Arrays.asList(8,16,24,24,40))) throw new IOException("Batch counts mismatch");
                }
                runOnUiThread(() -> {
                    if(isFinishing() || isDestroyed()){for(File f:files)f.delete();checking=false;return;}
                    new android.app.AlertDialog.Builder(this)
                        .setTitle("LINE 私密交接確認")
                        .setMessage(four ? "四套88張已預檢。LINE_1 交通篇已送審，不重送；軍人日常篇亦排除。LINE_2 宗教16、LINE_3 生活8、LINE_4 神明一40、LINE_5 神明二24。請核對素材與官方待送審商品，售價目標 NT$42 起。交接15分鐘有效；仍需官方上傳及本人確認，尚未送審。"+"確認後在本機私密資料區保存四個已核准原始副本（不經雲端／不對外公開），以原始 SHA256 核驗，下次授權後重新驗證，不必重新選檔。可使用清除來源手動刪除。" : "已預檢 "+files.size()+" 個 ZIP。僅核准在 Android 系統文件選取器中選取，15 分鐘內有效。開啟官方管理頁後，在既有未送審商品的上傳欄位選擇 StickerBridge 私密 ZIP；請核對商品，不含已販售軍人日常篇。尚未送審。")
                        .setNegativeButton("取消",(d,w)->{for(File f:files)f.delete();checking=false;status.setText("已取消交接");})
                        .setOnCancelListener(d->{for(File f:files)f.delete();checking=false;status.setText("已取消交接");})
                        .setPositiveButton(four?"確認並接續智慧販售":"開啟 LINE 官方頁",(d,w)->new Thread(()->{
                             // Copy and digest verification off the UI thread.
                             boolean saved=!four||fromVault||sourceVault.save(files,originalNames,fileHashes);
                             boolean published=saved&&ApprovedZipProvider.publish(this,files,names,fileHashes);
                             // Copies have been verified and atomically published (or the old
                             // generation retained). Validated temporary files can now be removed.
                             for(File f:files)f.delete();
                             runOnUiThread(()->{
                             if(isFinishing()||isDestroyed()){checking=false;return;}
                             if(!saved){
                                 checking=false;
                                 status.setText("本機私密備份未能安全保存；原有來源保留，未交接或上傳");
                                 refreshAssistReadiness();return;
                             }
                             if(!published){
                                 checking=false;
                                 status.setText("交接未完成；原有核准 ZIP 及私密來源保留，未上傳");
                                 refreshAssistReadiness();return;
                             }
                            try{
                                ApprovedZipProvider.refresh(this);
                                // A fresh approved vault is authoritative; avoid
                                 // incompatible older URI metadata after replacement.
                                 if(four&&!reused&&!(mayRemember&&pendingSources.remember(refs)))pendingSources.forget();
                                 boolean remembered=four&&sourceVault.ready().size()==4;
                                refreshAssistReadiness();
                                status.setText(four ? "剩餘四套已核准交接；尚未正式送審"+(remembered?"\n已保存本機私密原始副本":"\n本次交接有效；未保存來源授權") : "私密 ZIP 已核准交接；尚未上傳或送審");
                                if(four)showAssist(true);else openLine();
                            }catch(Exception e){
                                // The generation is committed. UI/navigation failure does not
                                // revoke it and force the owner through another handoff.
                                refreshAssistReadiness();
                                status.setText("私密 ZIP 已保留；尚未啟動官方頁，未送審");
                            }finally{checking=false;}
                             });
                        }).start()).show();
                });
            } catch(Exception e) {
                for(File f:files)f.delete();
                runOnUiThread(() -> {
                    if(isFinishing()||isDestroyed()){checking=false;return;}
                    if(SourceRecoveryPolicy.retryAllowed(reused,e instanceof SourceReadException,retryCount,
                            android.os.SystemClock.elapsedRealtime(),readDeadline)&&foreground){
                        status.setText("原始 ZIP 暫時無法讀取，正在安全重試一次");
                        assistHandler.postDelayed(()->{
                            checking=false;
                            if(!isFinishing()&&!isDestroyed()&&foreground
                                &&SourceRecoveryPolicy.retryAllowed(reused,true,retryCount,android.os.SystemClock.elapsedRealtime(),readDeadline))
                                validateBatch(inputs,four,expected,mayRemember,readDeadline,retryCount+1,local);
                            else if(!isFinishing()&&!isDestroyed())rememberedSourceFailure();
                        },500);
                        return;
                    }
                    checking=false;
                    if(reused)rememberedSourceFailure();
                    else status.setText("批次 ZIP 未通過安全檢查，未交接任何檔案");
                });
            }
        }).start();
    }

    private void replaceSourcesWithinAuthorization(long readDeadline){
        // The owner explicitly picked replacement while preparing the same
        // batch. Reuse only the still-valid original device authentication.
        if(SourceRecoveryPolicy.authorizationActive(android.os.SystemClock.elapsedRealtime(),readDeadline)){
            authorizedUntil=readDeadline;launchPicker(true,true);
        }else startAuthorization(true,true);
    }

    private void rememberedSourceFailure(){
        // The recorded digests and existing OS grants remain intact even when
        // access or validation fails. Never approve changed bytes or auto-open
        // the file picker; only an explicitly confirmed new batch replaces them.
        refreshAssistReadiness();
        status.setText("未通過原始 ZIP 檢查；素材、來源紀錄及送審進度均保留，未交接或上傳");
        if(!foreground)return;
        new android.app.AlertDialog.Builder(this)
            .setTitle("原始來源保留")
            .setMessage("本次未能確認四套 ZIP。原本的唯讀來源及檢查雜湊不會被清除。可重新驗證後重試；只有素材確實已變更或授權無法恢復時才改選。")
            .setPositiveButton("重新檢查來源",(d,w)->startAuthorization(true))
            .setNeutralButton("改選四套 ZIP",(d,w)->startAuthorization(true,true))
            .setNegativeButton("取消",null).show();
    }
}

