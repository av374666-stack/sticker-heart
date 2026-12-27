package tw.stickerheart.verification;

import org.junit.Test;
import static org.junit.Assert.*;

public class AssistFeedbackTest {
    @Test public void showsOnlyLocalRuleOutcomeAndNeverClaimsReceipt(){
        AssistFeedback f=new AssistFeedback();
        assertEquals(AssistFeedback.Step.IDLE,f.snapshot(0));
        f.start(100,300000);
        assertEquals(AssistFeedback.Step.WAITING,f.snapshot(101));
        f.note(AssistFeedback.Step.ORIGIN,200);
        assertEquals(AssistFeedback.Step.ORIGIN,f.snapshot(201));
        f.note(AssistFeedback.Step.FIELDS,300);
        assertEquals(AssistFeedback.Step.FIELDS,f.snapshot(301));
        f.finish(AssistFeedback.Step.FILL_REQUESTED,400);
        assertTrue(f.snapshot(401).message.contains("尚未儲存或送審"));
        f.note(AssistFeedback.Step.PICKER,500);
        assertEquals(AssistFeedback.Step.FILL_REQUESTED,f.snapshot(501));
    }
    @Test public void transientWindowsCanRecoverWithoutNewConsentOrExtendingDeadline(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.note(AssistFeedback.Step.WINDOW_TRANSITION,200);
        assertEquals(AssistFeedback.Step.WINDOW_TRANSITION,f.snapshot(201));
        f.note(AssistFeedback.Step.TREE_LIMIT,300);
        assertEquals(AssistFeedback.Step.TREE_LIMIT,f.snapshot(301));
        f.note(AssistFeedback.Step.ORIGIN,400);
        assertEquals(AssistFeedback.Step.ORIGIN,f.snapshot(401));
        f.note(AssistFeedback.Step.PAGE,500);
        assertEquals(AssistFeedback.Step.PAGE,f.snapshot(501));
        f.note(AssistFeedback.Step.WINDOW_TRANSITION,1090);
        f.note(AssistFeedback.Step.FILL_REQUESTED,1100);
        assertEquals(AssistFeedback.Step.EXPIRED,f.snapshot(1101));
    }
    @Test public void timeoutCannotBecomeSuccessAndNewConsentResets(){
        AssistFeedback f=new AssistFeedback();
        f.start(1000,300000);
        f.note(AssistFeedback.Step.PICKER_ROOT,1200);
        assertEquals(AssistFeedback.Step.PICKER_ROOT,f.snapshot(1200));
        f.finish(AssistFeedback.Step.FILE_REQUESTED,301000);
        assertEquals(AssistFeedback.Step.EXPIRED,f.snapshot(301000));
        f.start(302000,300000);
        assertEquals(AssistFeedback.Step.WAITING,f.snapshot(302000));
        f.finish(AssistFeedback.Step.FILE_REQUESTED,302100);
        assertTrue(f.snapshot(302101).message.contains("尚未核驗上傳或送審"));
    }
    @Test public void terminalRejectionCannotBeOverwritten(){
        AssistFeedback f=new AssistFeedback();
        for(AssistFeedback.Step blocked:new AssistFeedback.Step[]{
            AssistFeedback.Step.CANCELLED,AssistFeedback.Step.ZIP_EXPIRED,
            AssistFeedback.Step.OCCUPIED,AssistFeedback.Step.UNSAFE,
            AssistFeedback.Step.ACTION_FAILED,AssistFeedback.Step.PARTIAL,AssistFeedback.Step.WINDOW_ERROR}){
            f.start(1,100);
            f.finish(blocked,2);
            f.finish(AssistFeedback.Step.FILE_REQUESTED,3);
            f.note(AssistFeedback.Step.WAITING,4);
            assertEquals(blocked,f.snapshot(5));
        }
    }
    @Test public void timeoutPreservesLastSpecificLocalReasonWithoutExtendingConsent(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.note(AssistFeedback.Step.HTTPS_PROOF,200);
        f.note(AssistFeedback.Step.WINDOW_TRANSITION,1090);
        assertEquals(AssistFeedback.Step.EXPIRED,f.snapshot(1100));
        assertTrue(f.description(1100).contains(AssistFeedback.Step.HTTPS_PROOF.message));
        f.note(AssistFeedback.Step.FILL_REQUESTED,1101);
        assertEquals(AssistFeedback.Step.EXPIRED,f.snapshot(1102));
        f.start(1200,1000);
        assertFalse(f.description(1201).contains(AssistFeedback.Step.HTTPS_PROOF.message));
    }
    @Test public void returningToBridgeShowsLastBrowserReasonImmediately(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.note(AssistFeedback.Step.HTTPS_PROOF,200);
        f.note(AssistFeedback.Step.WINDOW_TRANSITION,300);
        assertTrue(f.description(301).contains(AssistFeedback.Step.HTTPS_PROOF.message));
        f.note(AssistFeedback.Step.TREE_LIMIT,400);
        f.note(AssistFeedback.Step.WINDOW_TRANSITION,500);
        assertTrue(f.description(501).contains(AssistFeedback.Step.TREE_LIMIT.message));
        f.start(600,1000);
        assertFalse(f.description(601).contains(AssistFeedback.Step.TREE_LIMIT.message));
    }
    @Test public void loginInterruptionStopsConsentAndDoesNotClaimUpload(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.note(AssistFeedback.Step.NEW_REQUESTED,200);
        f.finish(AssistFeedback.Step.LINE_LOGIN_REQUIRED,300);
        f.note(AssistFeedback.Step.FILL_REQUESTED,400);
        assertEquals(AssistFeedback.Step.LINE_LOGIN_REQUIRED,f.snapshot(401));
        assertTrue(f.description(401).contains(AssistFeedback.Step.NEW_REQUESTED.message));
        assertEquals(AssistFeedback.Step.LINE_LOGIN_REQUIRED,f.snapshot(1200));
    }
    @Test public void invalidDurationFailsClosed(){
        AssistFeedback f=new AssistFeedback();
        try {f.start(0,0);fail("zero duration");}catch(IllegalArgumentException expected){}
        try {f.start(Long.MAX_VALUE,10);fail("overflow");}catch(IllegalArgumentException expected){}
        assertEquals(AssistFeedback.Step.IDLE,f.snapshot(1));
    }
    @Test public void ownerLoginWaitNeverExtendsConsent(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.note(AssistFeedback.Step.LINE_LOGIN_WAIT,300);
        assertEquals(AssistFeedback.Step.LINE_LOGIN_WAIT,f.snapshot(400));
        f.note(AssistFeedback.Step.LINE_LOGIN_WAIT,1000);
        assertEquals(AssistFeedback.Step.EXPIRED,f.snapshot(1100));
    }
    @Test public void snapshotWindowResultReportsAllGateInputsAndVerdict(){
        AssistFeedback f=new AssistFeedback();f.start(100,1000);
        f.windowProbe(3,1,true,true,true,true,true,true,0,0,0,2,2,0,true,200);
        f.note(AssistFeedback.Step.CHOOSER_DIRECT_REQUESTED,210);
        assertTrue(f.description(211).contains("導航 2／控制節點 2／衝突 0；本次證明 通過"));
        assertTrue(f.description(211).contains("尚未填寫或送審"));
        f.windowProbe(3,1,true,true,false,false,false,true,0,0,0,2,2,0,false,220);
        f.note(AssistFeedback.Step.NAV_TAP_WINDOW,230);
        assertTrue(f.description(231).contains("活動 0／焦點 0；根相符 0"));
        // A null/transition window must replace an older successful diagnostic.
        f.windowProbe(0,0,false,false,false,false,false,false,0,0,0,2,2,0,false,240);
        assertTrue(f.description(241).contains("視窗 0／相符 0"));
        assertTrue(f.description(241).contains("本次證明 未通過"));
    }
    @Test public void probeOnlyReportsCountsAndResetsWithNewConsent(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.pageProbe(50,30,true,1,true,true,1,0,0,200);
        f.note(AssistFeedback.Step.PAGE,210);
        f.note(AssistFeedback.Step.WINDOW_TRANSITION,220);
        assertTrue(f.description(221).contains("新增控制 1"));
        assertTrue(f.description(221).contains("舊商品 2"));
        assertTrue(f.description(221).contains(AssistFeedback.Step.PAGE.message));
        f.start(300,1000);
        assertFalse(f.description(301).contains("安全頁辨識"));
    }
    @Test public void sparseManagerProbeReportsOnlyProofCounts(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,10000);
        f.pageProbe(250,19,false,0,false,false,0,0,0,200);
        f.geometryProbe(1,true,true,1,false,false,true,true,210);
        f.note(AssistFeedback.Step.MANAGER_GEOMETRY_WAIT,220);
        assertTrue(f.description(221).contains("補辨識：管理頁首 1／舊商品 2／新增 1"));
        assertTrue(f.description(221).contains("幾何 1／證明 1"));
        f.note(AssistFeedback.Step.MANAGER_GEOMETRY_REQUESTED,230);
        assertTrue(f.description(231).contains("尚未建立商品"));
        f.start(300,10000);
        assertFalse(f.description(301).contains("補辨識："));
    }
    @Test public void desktopFormProbeDistinguishesStructureAndVisibility(){
        AssistFeedback f=new AssistFeedback();f.start(100,10000);
        f.geometryFormProbe(true,false,true,200);
        f.note(AssistFeedback.Step.FIELD_GEOMETRY_WAIT,210);
        assertTrue(f.description(211).contains("雙欄 1／標題可見 0／說明可見 1"));
        assertTrue(f.description(211).contains("尚未填寫"));
        f.start(300,10000);
        assertFalse(f.description(301).contains("表單補辨識"));
    }
    @Test public void cacheProbeShowsOnlyCountsAndDoesNotClaimNavigation(){
        AssistFeedback f=new AssistFeedback();f.start(100,10000);
        f.cacheProbe(0,0,0,1,true,200);
        f.note(AssistFeedback.Step.CACHE_FRESH_REQUESTED,210);
        assertTrue(f.description(211).contains("原始管理 0／舊商品 0／新增標籤 0"));
        assertTrue(f.description(211).contains("本次新讀 1"));
        assertTrue(f.description(211).contains("不操作商品"));
        f.start(300,10000);
        assertFalse(f.description(301).contains("快取補讀"));
    }
    @Test public void formCacheProbeSeparatesScheduledReadFromTextWrite(){
        AssistFeedback f=new AssistFeedback();f.start(100,10000);
        f.formCacheProbe(1,2,false,200);
        f.note(AssistFeedback.Step.FORM_CACHE_RECHECK,210);
        assertTrue(f.description(211).contains("表單快取補讀：已用策略 1/2；待新讀 2；本次新讀 0"));
        assertTrue(f.description(211).contains("不重複填寫"));
        f.start(300,10000);
        assertFalse(f.description(301).contains("表單快取補讀"));
    }
    @Test public void structureProbeExplainsMissingRolesWithoutSavingText(){
        AssistFeedback f=new AssistFeedback();f.start(100,10000);
        f.formStructureProbe(250,2,0,0,2,2,1,1,1,1,1,1,true,200);
        f.note(AssistFeedback.Step.FIELD_FOCUS_REQUESTED,210);
        assertTrue(f.description(211).contains("文字角色 2／編輯 0／可設定 0"));
        assertTrue(f.description(211).contains("標籤 1/1"));
        assertTrue(f.description(211).contains("尚未填寫"));
        f.start(300,10000);
        assertFalse(f.description(301).contains("欄位結構"));
    }
    @Test public void pairedFormEvidenceReportsCountsNotFieldContent(){
        AssistFeedback f=new AssistFeedback();f.start(100,10000);
        f.pairedFormProbe(2,2,2,2,1,1,true,200);
        assertTrue(f.description(201).contains("雙欄原生核對：角色 2／相容配對 2／同行標籤 2/2"));
        assertTrue(f.description(201).contains("字數證據 1／形狀 1／證明 1"));
        f.start(300,10000);
        assertFalse(f.description(301).contains("雙欄原生核對"));
    }
    @org.junit.Test public void visualGateSurvivesWindowTransitionAndClearsOnNextArm(){
        AssistFeedback f=new AssistFeedback();f.start(100,1000);
        f.visualGate(AssistFeedback.VisualGate.INTERRUPTED,1,110);
        f.note(AssistFeedback.Step.VISUAL_RETRY_WAIT,110);
        f.note(AssistFeedback.Step.WINDOW_TRANSITION,120);
        f.clearProbe(120);
        assertTrue(f.description(120).contains("前景改變，丟棄舊畫面"));
        assertTrue(f.description(120).contains("已開始 1/2"));
        f.start(150,1000);
        assertFalse(f.description(150).contains("本機視覺續接"));
        f.visualGate(AssistFeedback.VisualGate.WINDOW,0,160);
        assertTrue(f.description(160).contains("前景視窗證明不足"));
    }
    @org.junit.Test public void resumedBatchFeedbackSeparatesReadOnlyAndNextPack(){
        AssistFeedback f=new AssistFeedback();f.start(100,1000);
        f.note(AssistFeedback.Step.BATCH_RESUME_WAIT,110);
        assertTrue(f.description(111).contains("唯讀核對"));
        assertTrue(f.description(111).contains("不重複上傳"));
        f.note(AssistFeedback.Step.BATCH_RESUME_NEXT,120);
        assertTrue(f.description(121).contains("本次授權"));
        assertTrue(f.description(121).contains("尚未送審"));
        assertEquals(AssistFeedback.Step.EXPIRED,f.snapshot(1100));
    }
    @org.junit.Test public void uploadDisplayDoesNotConfuseCountWithOfficialReview(){
        AssistFeedback f=new AssistFeedback();f.start(100,1000);
        f.uploadProbe(16,16,false,110);f.note(AssistFeedback.Step.FILE_UPLOAD_RECHECK,110);
        assertTrue(f.description(111).contains("16/16"));
        assertTrue(f.description(111).contains("未通過"));
        f.uploadProbe(16,16,true,120);f.note(AssistFeedback.Step.FILE_UPLOAD_SCREEN_COMPLETE,120);
        assertTrue(f.description(121).contains("非官方回執"));
        assertTrue(f.description(121).contains("請本人核對"));
        f.clearFormProbe(130);f.note(AssistFeedback.Step.BATCH_NEXT,131);
        assertFalse(f.description(132).contains("16/16"));
    }
    @org.junit.Test public void copyrightDiagnosticSurvivesTransitionWithoutAnyFieldText(){
        AssistFeedback f=new AssistFeedback();f.start(100,1000);
        f.copyrightProbe(3,2,1,1,1,0,false,true,true,false,true,false,true,110);
        f.note(AssistFeedback.Step.COPYRIGHT_REVEAL,110);
        f.note(AssistFeedback.Step.WINDOW_TRANSITION,120);
        assertTrue(f.description(120).contains("版權續接：文字角色 3"));
        assertTrue(f.description(120).contains("精確標籤 2"));
        assertTrue(f.description(120).contains("呈現 1/1"));
        assertTrue(f.description(120).contains("文件可捲動 1"));
        assertTrue(f.description(120).contains("原生焦點可請求 1／已請求 0/1"));
        assertTrue(f.description(120).contains("文件捲動 1/1"));
        f.start(150,1000);
        assertFalse(f.description(150).contains("版權續接"));
    }
    @Test public void googleRecoveryStatusDoesNotClaimAFormAction(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.note(AssistFeedback.Step.CHROME_GOOGLE_WAIT,200);
        assertEquals(AssistFeedback.Step.CHROME_GOOGLE_WAIT,f.snapshot(201));
        f.note(AssistFeedback.Step.CHROME_GOOGLE_ENTRY,300);
        assertEquals(AssistFeedback.Step.CHROME_GOOGLE_ENTRY,f.snapshot(301));
        assertTrue(AssistFeedback.Step.CHROME_GOOGLE_ENTRY.message.contains("未操作廣告或表單"));
        assertEquals(AssistFeedback.Step.EXPIRED,f.snapshot(1100));
    }
    @Test public void directManagerFeedbackDistinguishesRequestFromActualNavigation(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.note(AssistFeedback.Step.DIRECT_MANAGER_ENTRY,200);
        assertEquals(AssistFeedback.Step.DIRECT_MANAGER_ENTRY,f.snapshot(201));
        f.note(AssistFeedback.Step.DIRECT_MANAGER_WAIT,300);
        assertEquals(AssistFeedback.Step.DIRECT_MANAGER_WAIT,f.snapshot(301));
        assertTrue(AssistFeedback.Step.DIRECT_MANAGER_WAIT.message.contains("不操作舊分頁"));
        assertTrue(AssistFeedback.Step.DIRECT_MANAGER_ENTRY.message.contains("尚未操作商品"));
        assertEquals(AssistFeedback.Step.EXPIRED,f.snapshot(1100));
    }

    @Test public void incompleteTreeReportsOnlyBoundedDiagnostics(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.treeProbe(450,2400,12,true,200);
        assertTrue(f.description(201).contains("節點 450/2400"));
        assertTrue(f.description(201).contains("缺子節點 1／讀取逾時 1"));
        assertTrue(f.description(201).contains("不操作不完整畫面"));
        f.clearTreeProbe(300);
        assertFalse(f.description(301).contains("完整樹補讀"));
        f.auxiliaryFormProbe(2,400);
        assertTrue(f.description(401).contains("排除非目標欄位 2"));
        assertTrue(f.description(401).contains("不會寫入"));
    }

    @Test public void nativeRowDiagnosticsReportOnlyCounts(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.nativeRowProbe(3,3,1,0,200);
        assertTrue(f.description(201).contains("角色 3；證明 2/3；可操作 1/3；衝突 0"));
        assertTrue(f.description(201).contains("只使用獨立原生欄位證據"));
    }

    @Test public void nativeSequenceDistinguishesProvenFromWritableFields(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.nativeRowSequenceProbe(7,2,200);
        assertTrue(f.description(201).contains("結構證明 3/3；目前可操作 1/3"));
        assertTrue(f.description(201).contains("畫面外只核對或顯示，不寫入"));
    }

    @Test public void postTypeHandoffDisplaysDistinctVisibleAndRawEvidence(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.postTypeProbe(0,123,5,2,true,false,200);
        assertTrue(f.description(201).contains("可見標記 0／原生結構標記 123"));
        assertTrue(f.description(201).contains("文字角色 5／已排除 2；結構候選 1"));
        assertTrue(f.description(201).contains("只補讀不重點選類型"));
    }
    @Test public void excessRolesReportBlockWithoutClaimingFill(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.nativeExcessProbe(5,1,2,1,false,200);
        assertTrue(f.description(201).contains("角色 5；已排除 1；未配對 2"));
        assertTrue(f.description(201).contains("疑似目標衝突 1；三欄完整證明 0"));
        assertTrue(f.description(201).contains("未配對欄位不寫入"));
    }
    @Test public void missingRowDiagnosticNamesActualTargetsWithoutValues(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.missingRowProbe(5,2,1,7,3,200);
        assertTrue(f.description(201).contains("標題 1／說明 1／版權 1"));
        assertTrue(f.description(201).contains("獨立字數 2/3；補證 說明 分段計數"));
    }
    @Test public void liveRowFailureDistinguishesGateFromSuccessfulWrite(){
        AssistFeedback f=new AssistFeedback();f.start(100,1000);
        f.nativeLiveProbe(2,2,FormAssistPolicy.NativeLiveGate.ROOT,200);
        assertTrue(f.description(201).contains("寫入前；目標 版權；即時前景根不相符"));
        assertTrue(f.description(201).contains("只等待重新讀取，不重送寫入"));
        f.clearProbe(300);
        assertTrue(f.description(301).contains("即時前景根不相符"));
        f.nativeLiveProbe(3,1,FormAssistPolicy.NativeLiveGate.PASS,400);
        assertTrue(f.description(401).contains("最後核驗；目標 說明；通過；未代表寫入成功"));
        f.start(500,1000);
        assertFalse(f.description(501).contains("逐欄即時核驗"));
    }
    @Test public void nativeFirstReadAndDispatchAreNotCompletedWrite(){
        AssistFeedback f=new AssistFeedback();f.start(100,1000);
        f.formProbe(7,1,0,0,2,200);
        f.nativeDispatchProbe(1,true,201);
        f.nativeRowPairProbe(false,true,false,202);
        assertTrue(f.description(203).contains("實際相符 1/3；已請求 1"));
        assertTrue(f.description(203).contains("最近寫入請求：說明；Android 回傳 接受；等待獨立讀回，不重送"));
        assertTrue(f.description(203).contains("第二次核驗 等待；快取新讀 1"));
        f.formProbe(7,3,0,0,2,300);
        f.nativeRowPairProbe(false,false,true,301);
        assertTrue(f.description(302).contains("實際相符 2/3"));
        assertTrue(f.description(302).contains("同文件間隔保留 1；單次讀回不授權寫入"));
        f.start(400,1000);
        assertFalse(f.description(401).contains("最近寫入請求"));
    }
    @Test public void login400FeedbackDoesNotClaimLoginOrFormSuccess(){
        AssistFeedback f=new AssistFeedback();f.start(100,1000);
        f.note(AssistFeedback.Step.LINE_LOGIN_400_WAIT,200);
        assertTrue(f.description(201).contains("400 錯誤"));
        f.note(AssistFeedback.Step.LINE_LOGIN_400_RETRY,300);
        assertTrue(f.description(301).contains("不重送失效登入網址"));
        f.finish(AssistFeedback.Step.LINE_LOGIN_400_STOP,400);
        assertTrue(f.description(401).contains("已停止"));
        assertTrue(f.description(401).contains("原授權保留"));
    }
    @Test public void missingChildRetryDoesNotClaimWriting(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.missingTreeRetryProbe(1,false,200);
        assertTrue(f.description(201).contains("缺節點獨立重讀：1/2；完整快照 0"));
        f.missingTreeRetryProbe(2,true,300);
        assertTrue(f.description(301).contains("缺節點獨立重讀：2/2；完整快照 1；仍需正常安全核驗"));
        f.start(400,1000);
        assertFalse(f.description(401).contains("缺節點獨立重讀"));
    }
    @Test public void postWriteDiagnosticsNeverReportDispatchAsReadback(){
        AssistFeedback f=new AssistFeedback();f.start(100,10000);
        f.nativePostWriteProbe(1,1,true,false,200);
        assertTrue(f.description(201).contains("前景中斷保留請求；請求欄數 1；曾中斷 1；續接已用 0；不重送"));
        f.nativePostWriteProbe(3,1,true,true,202);
        assertTrue(f.description(203).contains("同文件限次續接；請求欄數 1；曾中斷 1；續接已用 1；不重送"));
        f.start(300,10000);
        assertFalse(f.description(301).contains("寫後安全讀回"));
    }
    @Test public void initialRootFailureCannotShowOldShellAndPreWriteRetryDoesNotClaimWrite(){
        AssistFeedback f=new AssistFeedback();f.start(100,10000);
        f.nativeShellProbe(36,true,1,1,true,1,false,false,200);
        f.clearNativeShellProbe(201);
        f.nativeForegroundProbe(false,false,false,false,false,false,201);
        f.nativeInitialRootProbe(true,false,false,false,201);
        f.nativePreWriteProbe(1,202);
        assertFalse(f.description(203).contains("即時原生外框"));
        assertTrue(f.description(203).contains("首次即時根：存在 1；Chrome 0；同窗 0；停用快取 0"));
        assertTrue(f.description(203).contains("同文件限次補讀；只補讀，不重送；仍需雙次獨立核驗"));
        f.start(300,10000);
        assertFalse(f.description(301).contains("首次寫入前安全續接"));
    }
    @Test public void scopedRootRetryReportsProofNotWriteSuccess(){
        AssistFeedback f=new AssistFeedback();f.start(100,10000);
        f.nativeWindowRootProbe(true,true,true,true,false,true,200);
        assertTrue(f.description(201).contains("視窗優先 1；視窗證明 1；原生視窗根 1；新根刷新 1；無預取活動根 0；第二次視窗證明 1；不以舊根授權"));
        f.start(300,10000);assertFalse(f.description(301).contains("即時根雙路取證"));
    }
    @Test public void nativeShellDiagnosticsExposeOnlyEvidenceFlags(){
        AssistFeedback f=new AssistFeedback();
        f.start(100,1000);
        f.nativeShellProbe(65,true,1,1,true,2,false,false,200);
        f.nativeDocumentProbe(1,0,0,200);
        assertTrue(f.description(201).contains("完整 1；文件 1／同一 1；網址相符 1；安全正證 0／負證 1"));
        assertTrue(f.description(201).contains("同一節點 1；新節點刷新 0；非空範圍相符 0；不以舊文件授權"));
        f.nativeShellProbe(36,true,1,1,true,1,false,false,202);
        f.nativeDocumentProbe(1,1,1,202);
        f.nativeForegroundProbe(true,true,true,false,true,true,202);
        assertTrue(f.description(203).contains("起始同窗 1；新根存在 1；新根同窗 1；根身分相符 0；替代根完整重證 1；獨立前景 1"));
        assertTrue(f.description(203).contains("同一節點 1；新節點刷新 1；非空範圍相符 1"));
        assertFalse(f.description(203).contains("新節點刷新 0"));
        f.nativeForegroundProbe(true,false,false,false,false,false,204);
        assertTrue(f.description(205).contains("新根存在 0；新根同窗 0；根身分相符 0；替代根完整重證 0；獨立前景 0"));
        assertFalse(f.description(205).contains("新根存在 1；新根同窗 1"));
        f.start(300,1000);
        assertFalse(f.description(301).contains("即時原生外框"));
        assertFalse(f.description(301).contains("即時前景重證"));
    }
}
