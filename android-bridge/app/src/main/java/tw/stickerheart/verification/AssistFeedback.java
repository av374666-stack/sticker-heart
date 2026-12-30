package tw.stickerheart.verification;

/** Local, ephemeral rule outcome only. Never stores page text, IDs, credentials or images. */
final class AssistFeedback {
    enum Step {
        IDLE("尚未啟動本機輔助"),
        WAITING("已啟動，等待 Chrome 官方頁"),
        WINDOW_TRANSITION("正在切換視窗，等待重新安全辨識；未操作"),
        TREE_LIMIT("頁面內容過多或尚未完整呈現；等待安全辨識，未操作"),
        WINDOW_ERROR("Android 視窗讀取異常；已安全停止，ZIP 來源保留"),
        DIRECT_MANAGER_ENTRY("已由本次核准直接請求 Chrome 開啟 LINE 官方管理頁；尚未操作商品"),
        DIRECT_MANAGER_WAIT("等待已請求的 LINE 官方管理頁安全辨識；不操作舊分頁、不重複開啟、不填表"),
        CHROME_HOME_RECHECK("正在補讀 Chrome 原生首頁結構；未操作網頁"),
        CHROME_HOME_WAIT("已辨識 Chrome 原生首頁，等待第二次前景核對；未操作表單"),
        CHROME_HOME_ENTRY("已限次請求 LINE 官方入口；等待官方安全網址及頁面，未操作表單"),
        CHROME_GOOGLE_WAIT("Chrome 停在 Google 非 LINE 頁；等待第二次原生網址及前景核對，未操作廣告或表單"),
        CHROME_GOOGLE_ENTRY("已限一次請求新分頁開啟固定 LINE 官方入口；等待獨立安全核對，未操作廣告或表單"),
        URL_UNAVAILABLE("Chrome 完整網址尚未可安全讀取；等待切換完成，未操作"),
        HTTPS_PROOF("已辨識官方主機名稱，尚缺 Chrome 明確 HTTPS 安全證據；未操作"),
        TLS_CHECKING("正在由 Chrome 原生網站資訊確認 HTTPS；不操作官方表單"),
        TLS_CONTROL_MISSING("Chrome 原生網站資訊按鈕未能唯一辨識；尚未操作官方頁"),
        TLS_CONTROL_AMBIGUOUS("Chrome 出現多個不同的原生網站資訊按鈕；未操作"),
        TLS_TREE_EXPANDING("已請求 Android 補回 Chrome 省略的結構節點；等待重新辨識，未操作"),
        TLS_WEBVIEW_ABSENT("Chrome 尚未提供可辨識的網頁容器；未操作"),
        TLS_WEBVIEW_INACTIVE("Chrome 網頁容器尚無可見的有效內容；未操作"),
        TLS_WEBVIEW_MULTIPLE("Chrome 有多個獨立可見網頁容器；未操作"),
        TLS_WEBVIEW_MISSING("Chrome 官方網頁容器未能唯一辨識；未操作"),
        TLS_MENU_WAIT("已開啟 Chrome 原生選單，等待唯一網站控制項；未操作官方頁"),
        TLS_MENU_FAILED("Chrome 原生選單未提供唯一網站控制項；已安全停止"),
        TLS_PANEL_WAIT("已請求 Chrome 網站資訊，等待官方主機與安全連線列"),
        TLS_RETURN_WAIT("已取得安全連線證據，等待回到相同官方頁；尚未操作表單"),
        TLS_REJECTED("Chrome 網站資訊未提供可驗證安全連線；已安全停止，ZIP 與續接紀錄保留"),
        ORIGIN("尚未確認 LINE 官方安全網址；未操作"),
        LINE_LOGIN_400_WAIT("已辨識 LINE 400 錯誤；等待第二次原生安全核驗，未操作登入頁"),
        LINE_LOGIN_400_RETRY("已限一次請求全新的官方管理頁；不重送失效登入網址、不自動登入，等待官方頁核驗"),
        LINE_LOGIN_400_UNVERIFIED("瀏覽頁顯示 400 錯誤；未完整確認 LINE 原生網址或視窗，安全停止，ZIP 及原授權保留"),
        LINE_LOGIN_400_STOP("LINE 400 錯誤仍未恢復／不符合安全續接；已停止，不重複登入請求，ZIP 及原授權保留"),
        LINE_LOGIN_WAIT("LINE 需要本人登入；本機輔助不讀取或填入登入資料，原授權時間內唯讀等待登入完成"),
        LINE_LOGIN_NAV_WAIT("LINE 要求本人重新登入；尚未填表、儲存或上傳。保留本次授權，等待本人完成驗證後重新核對官方頁"),
        LINE_LOGIN_NAV_RETURN("已重新核驗官方頁；原授權內接續尚未填表的導航階段，不重放已寫入或選檔操作"),
        LINE_LOGIN_REPEATED("LINE 再次要求登入；已停止本次自動續接，ZIP 與進度保留，不反覆登入"),
        LINE_LOGIN_REQUIRED("LINE 已轉向登入驗證頁；本機輔助安全停止，ZIP 與續接紀錄保留。只有本人可確認登入，不會自動重試"),
        PAGE("未辨識指定貼圖編輯畫面；未操作"),
        VISUAL_WAIT("已啟動限次本機視覺辨識；等待兩張全新官方管理頁畫面，尚未操作"),
        VISUAL_RETRY_WAIT("辨識期間前景已切換；已丟棄舊畫面，回到同一官方頁後限一次重新辨識，尚未操作"),
        VISUAL_BLOCKED("本機視覺證明不足或視窗改變；未重試點擊，ZIP 保留"),
        VISUAL_PROVED("兩次畫面一致；等待重新核驗官方安全網址與前景，尚未操作"),
        VISUAL_NEW_REQUESTED("已限次請求畫面唯一新增按鍵；等待類型頁，尚未建立或送審商品"),
        CACHE_FRESH_WAIT("Chrome 頁面結構過少；等待全新前景快照，未操作"),
        CACHE_FRESH_REQUESTED("已限次安排 Android 輔助快取重新讀取；不重新載入網站、不操作商品"),
        CACHE_FRESH_FAILED("Android 未提供同一 Chrome 視窗的新快照；未操作"),
        PAGE_TREE_RECHECK("官方頁的可辨識內容不足；已限次切換 Android 結構讀取模式，等待全新安全快照，未操作網頁"),
        FORM_PARTIAL("已辨識部分貼圖表單標籤，尚缺官方表單完整證據；不操作或重開新增頁"),
        NEW_BUTTON("已辨識項目管理；等待唯一新增按鍵"),
        MANAGER_GEOMETRY_WAIT("Chrome 可見節點漏報；已核對管理頁完整結構，等待第二次前景及唯一新增控制證明，未操作"),
        MANAGER_GEOMETRY_BLOCKED("管理頁結構補辨識未獲即時前景／幾何證明，未操作"),
        MANAGER_GEOMETRY_REQUESTED("已核對前景及完整管理頁結構，限次請求唯一新增控制；等待類型頁，尚未建立商品"),
        MANAGER_GEOMETRY_REJECTED("Android 未接受結構補辨識的新增請求；只觀察後續官方頁，不重複新增"),
        MANAGER_LOADING("已辨識官方項目管理頁；等待既有商品清單完整呈現及連續安全核對，未新增商品"),
        NAV_ACTION_REJECTED("Android 未接受開啟頁面的請求；等待全新官方畫面核對，最多一次安全備援，不重複新增"),
        NEW_REQUESTED("已請求開啟新增表單；尚未建立商品"),
        TYPE_REQUESTED("已請求選擇貼圖類型；尚未建立商品"),
        EXISTING_DRAFT("發現可能已存在商品，已停止新增、編輯及上傳；請沿 LINE 官方管理頁唯讀核對，尚非送審回執"),
        EXISTING_REQUESTED("已請求開啟唯一匹配的編輯中草稿；未儲存或送審"),
        UPLOAD_UNCERTAIN("先前 ZIP 選取結果尚未核對；已停止防止重複上傳"),
        FILE_REQUEST_UNCERTAIN_WAIT("Android 未明確接受指定 ZIP 選取；已保留防重複紀錄，唯讀等待官方結果"),
        FILE_REVIEW_WAIT("已請求選取 ZIP；唯讀等待官方張數與審查狀態，尚未核驗上傳或送審"),
        FILE_UPLOAD_PROGRESS("官方頁顯示上傳張數，等待完整張數；尚未核對內容或送審"),
        FILE_UPLOAD_RECHECK("官方頁顯示完整張數；等待第二次安全核對，尚未送審"),
        FILE_UPLOAD_SCREEN_COMPLETE("官方頁兩次顯示指定完整張數；請本人核對內容、儲存及確認送審。不是官方回執"),
        EXISTING_UPLOAD_SCREEN("編輯頁顯示已有上傳張數或互相衝突的張數；停止選檔，請本人核對，避免重複上傳"),
        BATCH_NEXT("已辨識上一套審查狀態；原授權內準備接續下一套，尚未送審"),
        BATCH_RESUME_WAIT("續接：唯讀核對先前待確認系列；不重複上傳。全部辨識審查狀態後才接續本次核准的新系列"),
        BATCH_RESUME_NEXT("續接：已核對先前待確認系列；在本次授權內準備下一套，尚未送審"),
        BATCH_PAUSED("連續販售已安全暫停；保留進度，不重複上傳"),
        BATCH_REVIEW_DONE("本次核准系列均已辨識等待審核或審核中；不是 LINE 官方回執"),
        QUEUE_REVIEW_WAIT("集中唯讀核對待確認系列；未辨識者仍禁止重複上傳"),
        QUEUE_EDITING_OBSERVED("曾於官方管理頁辨識既有草稿編輯中；尚未核對送審，繼續唯讀核對，不重複上傳"),
        QUEUE_REVIEW_DONE("已核對本次待確認商品的明確審查狀態；不是官方回執"),
        REVIEW_WAIT("唯讀核對：等待指定商品的明確等待審核或審核中狀態"),
        REVIEW_OBSERVED("已辨識指定商品顯示等待審核或審核中；非官方回執，禁止重送"),
        CHECKPOINT_ERROR("無法保存安全續接紀錄；未操作"),
        NAV_WAIT("等待官方頁面轉換；不重複點擊"),
        CHOOSER_DIRECT_WAIT("已辨識唯一貼圖類型頁；等待同一 Chrome 視窗再次安全核對，未操作"),
        CHOOSER_DIRECT_REQUESTED("已請求唯一貼圖選項的安全短觸；等待正式詳細表單，尚未填寫或送審"),
        CHOOSER_PROOF_TIMEOUT("貼圖選項的連續安全核驗逾時；未觸控，ZIP 與續接紀錄保留"),
        CHOOSER_WAIT("已請求新增，等待唯一貼圖類型頁；尚未填表"),
        DETAILS_WAIT("已請求貼圖類型，等待貼圖詳細表單；尚未填表"),
        NEW_STILL_MANAGER("新增請求後仍是項目管理頁；核對後最多重試一次"),
        TYPE_STILL_CHOOSER("貼圖類型請求後仍是選擇頁；核對後最多重試一次"),
        NEW_RETRY_EXHAUSTED("仍停留項目管理頁；一次安全備援已用完，未觀察到新商品"),
        TYPE_RETRY_EXHAUSTED("仍停留商品類型頁；一次安全備援已用完，未觀察到新商品"),
        NEW_RETRY("已重新核對項目管理頁，準備唯一控制的備援導航；尚未建立商品"),
        NAV_TAP_BLOCKED("已辨識官方頁，但備援導航安全條件不足或系統未接受；已停止"),
        NAV_TAP_CAPABILITY("系統未提供本機輔助的手勢能力；未執行備援導航"),
        NAV_TAP_BOUNDS("唯一官方控制或標籤的即時可見範圍不完整；未執行備援導航"),
        NAV_TAP_AMBIGUOUS("唯一官方控制內含其他操作或不明文字；未執行備援導航"),
        NAV_TAP_WINDOW("官方 Chrome 前景或控制可觸點未獲安全證明；未執行備援導航"),
        NAV_TAP_OVERLAP("唯一官方控制與其他操作／視窗重疊；未執行備援導航"),
        NAV_TAP_STALE("官方控制在觸控前已改變或原授權已逾時；未執行備援導航"),
        NEW_TAP_REQUESTED("已請求唯一新增控制的安全短觸；等待官方類型頁，尚未建立商品"),
        TYPE_TAP_REQUESTED("已請求唯一貼圖控制的安全短觸；等待官方表單，尚未填寫"),
        TYPE_RETRY("已重新核對商品類型頁，僅一次重試開啟貼圖表單；尚未建立商品"),
        INTERRUPTED("Android 中斷輔助；已停止，素材仍保留"),
        BROWSER_LAUNCH_FAILED("無法開啟指定 Chrome 視窗；已停止，ZIP 與續接資料保留"),
        CONNECTION_LOST("本機輔助連線已失效；已停止，素材仍保留"),
        FIELDS("找不到三個唯一可填欄位；未操作"),
        FILL_AMBIGUOUS("官方欄位對應不唯一；不填入任何其他欄位"),
        FORM_CACHE_RECHECK("官方表單欄位尚未完整呈現；限次重新擷取 Android 快照，不重複填寫"),
        FIELD_FOCUS_REQUESTED("已限次聚焦唯一已核對的欄位；等待新的可寫入證明，尚未填寫"),
        NATIVE_ROW_SECOND_WAIT("已重新讀回原生欄位；等待第二次安全核驗，不重複填寫"),
        FIELD_GEOMETRY_WAIT("已辨識兩個欄位的精確標籤及字數計數；等待第二次安全核對，尚未填寫"),
        FIELD_GEOMETRY_BLOCKED("已辨識欄位結構但未取得即時可見／前景證明；未填寫"),
        FIELD_GEOMETRY_REVEAL("已限次請求呈現唯一欄位；等待全新安全快照，尚未填寫"),
        FILL_TITLE_MISSING("等待辨識唯一貼圖標題欄；尚未填寫"),
        FILL_DESCRIPTION_MISSING("等待辨識唯一貼圖說明欄；尚未完成填寫"),
        FILL_TITLE_REQUESTED("已請求填入貼圖標題；等待實際讀回"),
        FILL_DESCRIPTION_REQUESTED("已核對標題並請求填入貼圖說明；等待實際讀回"),
        FILL_COPYRIGHT_REQUESTED("已核對標題、說明並請求填入版權；等待實際讀回"),
        COPYRIGHT_REVEAL("已核對標題及說明；已限次請求呈現唯一版權欄，尚未填寫版權"),
        COPYRIGHT_FOCUS("標題與說明已核對；官方尚未提供版權欄，已限一次請求說明欄原生焦點，未變更文字"),
        COPYRIGHT_BLUR("已核對標題及說明；限一次解除說明欄輸入焦點，等待官方完整欄位，未變更文字"),
        COPYRIGHT_SCROLL("已核對標題及說明；限一次請求官方表單原生向下捲動，等待重新辨識版權欄，未變更文字"),
        COPYRIGHT_GEOMETRY_WAIT("已辨識版權同行精確標籤；等待第二次安全核對，尚未填寫版權"),
        FILL_COPYRIGHT_WAIT("標題及說明已實際核對；等待官方版權欄出現，尚未儲存送審"),
        OCCUPIED("欄位已有不同資料；已保留原內容"),
        DRAFT("未確認指定套組、編輯中或張數；未操作"),
        COUNT_REQUESTED("已請求新草稿的核准貼圖張數；等待實際選取狀態，尚未上傳"),
        COUNT_VERIFY_WAIT("等待核對指定貼圖張數；不重複變更選項"),
        COUNT_OWNER_CHECK("指定貼圖張數尚未核對；既有草稿或無法證明空白圖片時，不自動變更張數"),
        UPLOAD_BUTTON("未辨識唯一 ZIP 上傳按鍵；未操作"),
        UPLOAD_EDITOR_RECHECK("官方編輯頁即時商品、張數或控制證明尚未一致；等待安全重新核對，不選檔、不重複上傳"),
        PICKER("等待 Android 系統選檔畫面"),
        PICKER_ENTRY_UNCERTAIN("Android 未明確接受開啟選檔請求；在原時限內等待實際系統選檔畫面，不重複點擊"),
        PICKER_ROOT("等待 Android 唯一私密 ZIP 根目錄；未選檔"),
        PICKER_ROOT_REQUESTED("已請求 Android 私密 ZIP 根目錄導航；尚未選檔"),
        PICKER_NAV_RECHECK("Android 選檔器轉場：等待同一原生控制穩定及全新視窗核驗；未點擊"),
        PICKER_NAV_UNCERTAIN("Android 未明確接受根目錄導航；等待實際切換，不重送、不選取其他檔案"),
        PICKER_FILE("未辨識唯一的指定核准 ZIP；未選取"),
        ZIP_EXPIRED("核准 ZIP 不再有效；未操作"),
        EXPIRED("本機輔助已逾時；未繼續操作"),
        FILL_TREE_RECHECK("已安全要求重新讀取詳細表單；不重複填寫"),
        FILL_ACTION_READBACK("Android 未明確接受填入請求；唯讀等待指定欄位的實際結果，不重複填寫"),
        PICKER_FILE_RECHECK("已辨識唯一核准私密 ZIP；等待再次核驗原生選檔視窗，尚未選取"),
        FILL_VERIFY_WAIT("等待三欄實際讀回核對；不重複填寫"),
        FILL_VERIFIED("已核對三欄實際內容；待本人確認儲存，尚未送審"),
        FORM_UPLOAD_READBACK_REQUIRED("三欄尚未完整核對；請先回詳細內容，不能選檔或上傳"),
        FILL_REQUESTED("已請求填入三欄；請核對，尚未儲存或送審"),
        PARTIAL("部分填入請求未成功；已停止，尚未送審"),
        FILE_REQUESTED("已請求選取指定 ZIP；尚未核驗上傳或送審"),
        ACTION_FAILED("系統未接受操作；已停止"),
        UNSAFE("畫面無法安全辨識；已停止"),
        CANCELLED("已停止本機輔助");
        final String message;
        Step(String message) { this.message=message; }
    }
    private Step step=Step.IDLE;
    private Step lastSpecific=Step.IDLE;
    private String probe="";
    private String windowProbe="";
    private String formProbe="",uploadProbe="",uploadCaptureProbe="",treeProbe="",missingTreeProbe="";
    private String visualProbe="",visualGate="",copyrightProbe="",nativeLiveProbe="",nativePairProbe="",nativeDispatchProbe="",nativeShellProbe="",nativeForegroundProbe="",nativePostWriteProbe="",nativePreWriteProbe="",nativeWindowRootProbe="",nativeMissingWindowProbe="",nativePreWriteRouteProbe="";
    private long deadline;
    private boolean active;
    synchronized void start(long now,long duration) {
        if(duration<=0 || now<0 || now>Long.MAX_VALUE-duration) throw new IllegalArgumentException();
        deadline=now+duration; active=true; step=Step.WAITING;lastSpecific=Step.IDLE;probe="";windowProbe="";formProbe="";uploadProbe="";uploadCaptureProbe="";treeProbe="";missingTreeProbe="";visualProbe="";visualGate="";copyrightProbe="";nativeLiveProbe="";nativePairProbe="";nativeDispatchProbe="";nativeShellProbe="";nativeForegroundProbe="";nativePostWriteProbe="";nativePreWriteProbe="";nativeWindowRootProbe="";nativeMissingWindowProbe="";nativePreWriteRouteProbe="";
    }
    synchronized void note(Step next,long now) {
        expire(now);
        if(active){
            step=next;
            if(next!=Step.WAITING&&next!=Step.WINDOW_TRANSITION&&next!=Step.LINE_LOGIN_WAIT&&next!=Step.LINE_LOGIN_NAV_WAIT)lastSpecific=next;
        }
    }
    synchronized void clearProbe(long now){expire(now);if(active)probe="";}
    /** Counts and fixed semantic flags only: no URL, actual text or personal data. */
    synchronized void treeProbe(int count,int limit,int reasons,boolean fresh,long now){
        expire(now);
        if(active)treeProbe="\n完整樹補讀：節點 "+count+"/"+limit+"；節點上限 "+((reasons&1)!=0?1:0)
            +"／深度 "+((reasons&2)!=0?1:0)+"／缺子節點 "+((reasons&4)!=0?1:0)
            +"／讀取逾時 "+((reasons&8)!=0?1:0)+"；新讀 "+(fresh?1:0)+"；不操作不完整畫面";
    }
    synchronized void missingTreeRetryProbe(int attempt,boolean complete,long now){
        expire(now);
        if(active)missingTreeProbe="\n缺節點獨立重讀："+attempt+"/2；完整快照 "+(complete?1:0)+"；仍需正常安全核驗";
    }
    synchronized void clearTreeProbe(long now){expire(now);if(active)treeProbe="";}
    synchronized void nativeRowProbe(int roles,int proven,int visible,int ambiguous,long now){
        expire(now);if(active)probe+="\n原生結構逐欄：角色 "+roles+"；證明 "+Integer.bitCount(proven)+"/3；可操作 "
            +Integer.bitCount(visible)+"/3；衝突 "+Integer.bitCount(ambiguous)+"；只使用獨立原生欄位證據";
    }
    synchronized void postTypeProbe(int visibleMarkers,int rawMarkers,int roles,int auxiliary,boolean candidate,boolean fresh,long now){
        expire(now);if(active)probe+="\n選類完成後表單續接：可見標記 "+visibleMarkers+"／原生結構標記 "+rawMarkers
            +"；文字角色 "+roles+"／已排除 "+auxiliary+"；結構候選 "+(candidate?1:0)+"；本次新讀 "+(fresh?1:0)+"；只補讀不重點選類型";
    }
    synchronized void missingRowProbe(int strict,int alternate,int mode,int proven,int actionable,long now){
        expire(now);if(active)probe+="\n三欄原生證明：標題 "+((proven&1)!=0?1:0)+"／說明 "+((proven&2)!=0?1:0)
            +"／版權 "+((proven&4)!=0?1:0)+"；獨立字數 "+Integer.bitCount(strict)+"/3；補證 "
            +((alternate&1)!=0?"標題":(alternate&2)!=0?"說明":(alternate&4)!=0?"版權":"無")
            +" "+(mode==1?"分段計數":mode==2?"原生同行關聯":"無")+"；可操作 "+Integer.bitCount(actionable)+"/3";
    }
    synchronized void nativeExcessProbe(int total,int excluded,int unassigned,int conflict,boolean ready,long now){
        expire(now);if(active)probe+="\n額外欄位安全核對：角色 "+total+"；已排除 "+excluded+"；未配對 "+unassigned
            +"；疑似目標衝突 "+conflict+"；三欄完整證明 "+(ready?1:0)+"；未配對欄位不寫入";
    }
    synchronized void nativeRowSequenceProbe(int proven,int actionable,long now){
        expire(now);if(active)probe+="\n逐欄安全續接：結構證明 "+Integer.bitCount(proven)+"/3；目前可操作 "
            +Integer.bitCount(actionable)+"/3；畫面外只核對或顯示，不寫入";
    }
    synchronized void clearNativeShellProbe(long now){expire(now);if(active)nativeShellProbe="";}
    synchronized void nativeInitialRootProbe(boolean exists,boolean chrome,boolean sameWindow,boolean cacheDisabled,long now){
        expire(now);
        if(active)nativeForegroundProbe+="\n首次即時根：存在 "+(exists?1:0)+"；Chrome "+(chrome?1:0)
            +"；同窗 "+(sameWindow?1:0)+"；停用快取 "+(cacheDisabled?1:0);
    }
    synchronized void nativeWindowRootProbe(boolean preferred,boolean first,boolean returned,boolean refreshed,
            boolean activeAlternate,boolean second,long now){
        expire(now);if(active)nativeWindowRootProbe="\n即時根雙路取證：視窗優先 "+(preferred?1:0)+"；視窗證明 "+(first?1:0)
            +"；原生視窗根 "+(returned?1:0)+"；新根刷新 "+(refreshed?1:0)
            +"；無預取活動根 "+(activeAlternate?1:0)+"；第二次視窗證明 "+(second?1:0)+"；不以舊根授權";
    }
    synchronized void nativeRootFallbackProbe(boolean defaultOnly,boolean standardActive,long now){
        expire(now);if(active)nativeWindowRootProbe+="；單螢幕視窗備援 "+(defaultOnly?1:0)+"；常規活動根 "+(standardActive?1:0);
    }
    synchronized void nativeRootOrderProbe(boolean postWriteOrder,int attempted,int returned,int refreshed,long now){
        expire(now);if(active)nativeWindowRootProbe+="；寫後常規優先 "+(postWriteOrder?1:0)
            +"；路徑嘗試 "+attempted+"／取得 "+returned+"／刷新 "+refreshed;
    }
    synchronized void nativeWindowMetadataProbe(boolean primary,boolean fallback,boolean topology,int windows,int matches,
            boolean app,boolean display,boolean activeWindow,boolean focused,boolean point,int otherApps,int overlays,int activeApps,
            boolean secondPrimary,boolean secondProven,long now){
        expire(now);if(active)nativeWindowRootProbe+="；視窗清單主路 "+(primary?1:0)+"；備援 "+(fallback?1:0)
            +"；單螢幕重證 "+(topology?1:0)+"；清單 "+windows+"/相符 "+matches
            +"；應用 "+(app?1:0)+"/主螢幕 "+(display?1:0)+"/活動 "+(activeWindow?1:0)+"/焦點 "+(focused?1:0)
            +"/錨點 "+(point?1:0)+"；其他前景 "+otherApps+"/遮擋 "+overlays
            +"；清單活動應用 "+activeApps+"；第二清單主路 "+(secondPrimary?1:0)+"/證明 "+(secondProven?1:0);
    }
    synchronized void nativePreWriteRouteProbe(int phase,boolean first,boolean root,boolean last,long now){
        expire(now);if(active)nativePreWriteRouteProbe="\n寫前原窗續接："+(phase==1?"拒絕本次；記住原文件":phase==2?"限次獨立快照":phase==4?"原視窗ID缺失；記住同文件":"同文件視窗優先")
            +"；首證 "+(first?1:0)+"/新根 "+(root?1:0)+"/末證 "+(last?1:0)+"；不以異窗寫入";
    }
    synchronized void nativeFormMissingWindowProbe(boolean post,boolean sourceOrdinary,boolean sourceAll,boolean cache,
            boolean pending,int attempts,boolean activeRoot,boolean ordinary,boolean all,boolean root,long now){
        expire(now);if(active)nativeMissingWindowProbe="\n同文件視窗ID缺失續接："+(post?"寫後":"寫前")
            +"；來源普通 "+(sourceOrdinary?1:0)+"/全螢幕 "+(sourceAll?1:0)+"；清快取 "+(cache?1:0)
            +"；延時新讀 "+attempts+"/2；等待 "+(pending?1:0)+"；活動根 "+(activeRoot?1:0)
            +"；普通清單 "+(ordinary?1:0)+"/全螢幕清單 "+(all?1:0)+"/新根 "+(root?1:0)+"；不重送";
    }
    synchronized void nativeRootRouteProbe(boolean normalWindow,boolean contradiction,long now){
        expire(now);if(active)nativeWindowRootProbe+="；常規視窗根備援 "+(normalWindow?1:0)+"；異窗拒絕 "+(contradiction?1:0);
    }
    synchronized void nativePreWriteProbe(int phase,long now){
        expire(now);
        if(active)nativePreWriteProbe="\n首次寫入前安全續接："+(phase==0?"完整快照後恢復正常根讀取":phase==1?"同文件限次補讀":"等待同文件新讀")
            +"；只補讀，不重送；仍需雙次獨立核驗";
    }
    synchronized void nativeShellProbe(int count,boolean complete,int documents,int matching,boolean address,int security,
            boolean panel,boolean blocked,long now){
        expire(now);
        if(active)nativeShellProbe="\n即時原生外框：節點 "+count+"；完整 "+(complete?1:0)+"；文件 "+documents+"／同一 "+matching
            +"；網址相符 "+(address?1:0)+"；安全正證 "+((security&1)!=0?1:0)+"／負證 "+((security&2)!=0?1:0)
            +"；本輪面板證明 "+(panel?1:0)+"；面板或選單遮擋 "+(blocked?1:0);
    }
    synchronized void nativeDocumentProbe(int identity,int fresh,int bounds,long now){
        expire(now);
        if(active)nativeShellProbe+="\n即時文件重證：同一節點 "+identity+"；新節點刷新 "+fresh
            +"；非空範圍相符 "+bounds+"；不以舊文件授權";
    }
    synchronized void nativeForegroundProbe(boolean firstWindow,boolean currentRoot,boolean currentWindow,
            boolean sameRoot,boolean secondShell,boolean exclusiveWindow,long now){
        expire(now);
        if(active)nativeForegroundProbe="\n即時前景重證：起始同窗 "+(firstWindow?1:0)+"；新根存在 "+(currentRoot?1:0)
            +"；新根同窗 "+(currentWindow?1:0)+"；根身分相符 "+(sameRoot?1:0)
            +"；替代根完整重證 "+(secondShell?1:0)+"；獨立前景 "+(exclusiveWindow?1:0);
    }
    synchronized void nativeLiveProbe(int phase,int target,FormAssistPolicy.NativeLiveGate gate,long now){
        expire(now);
        if(active)nativeLiveProbe="\n逐欄即時核驗："+(phase==0?"讀回":phase==1?"顯示":phase==2?"寫入前":"最後核驗")
            +"；目標 "+(target==0?"標題":target==1?"說明":target==2?"版權":"三欄")
            +"；"+gate.label+"；"+(gate==FormAssistPolicy.NativeLiveGate.PASS?"未代表寫入成功":"只等待重新讀取，不重送寫入");
    }
    synchronized void nativeRowPairProbe(boolean stable,boolean fresh,boolean held,long now){
        expire(now);
        if(active)nativePairProbe="\n原生讀回續接：第二次核驗 "+(stable?"通過":"等待")+"；快取新讀 "+(fresh?1:0)
            +"；同文件間隔保留 "+(held?1:0)+"；單次讀回不授權寫入";
    }
    synchronized void nativePostWriteProbe(int phase,int mask,boolean interrupted,boolean resumed,long now){
        expire(now);
        if(active&&phase==0)nativeMissingWindowProbe="";
        if(active)nativePostWriteProbe="\n寫後安全讀回："+(phase==0?"延遲補讀":phase==1?"前景中斷保留請求":phase==2?"獨立快照後恢復正常根讀取":"同文件限次續接")
            +"；請求欄數 "+Integer.bitCount(mask)+"；曾中斷 "+(interrupted?1:0)+"；續接已用 "+(resumed?1:0)+"；不重送"+(phase==3?"；先安排唯讀補證，下一次寫入仍須完整即時證明":"");
    }
    synchronized void nativeDispatchProbe(int target,boolean accepted,long now){
        expire(now);
        if(active)nativeDispatchProbe="\n最近寫入請求："+(target==0?"標題":target==1?"說明":"版權")
            +"；Android 回傳 "+(accepted?"接受":"未確認")+"；等待獨立讀回，不重送";
    }
    synchronized void auxiliaryFormProbe(int excluded,long now){
        expire(now);if(active)probe+="\n已獨立辨識並排除非目標欄位 "+excluded+"；不會寫入";
    }
    synchronized void pageProbe(int total,int visible,boolean manager,int titles,boolean traffic,boolean military,
            int newActions,int chooserTitles,int formMarkers,long now){
        expire(now);
        if(active)probe="安全頁辨識：節點 "+total+"／可見 "+visible+"；管理 "+(manager?1:0)+"／頁首 "+titles+
            "；舊商品 "+((traffic?1:0)+(military?1:0))+"；新增控制 "+newActions+"；類型頁首 "+chooserTitles+
            "；表單標記 "+formMarkers;
    }
    synchronized void geometryProbe(int headings,boolean traffic,boolean military,int controls,boolean existing,
            boolean incompatible,boolean geometry,boolean evidence,long now){
        expire(now);
        if(active)probe+="\n補辨識：管理頁首 "+headings+"／舊商品 "+((traffic?1:0)+(military?1:0))+"／新增 "+controls
            +"；同名 "+(existing?1:0)+"／衝突 "+(incompatible?1:0)+"／幾何 "+(geometry?1:0)+"／證明 "+(evidence?1:0);
    }
    synchronized void windowProbe(int windows,int matches,boolean app,boolean display,boolean active,boolean focused,
            boolean root,boolean touchable,int otherApps,int overlaps,int competing,int phase,int subtreeCount,int conflicts,
            boolean allowed,long now){
        expire(now);
        if(this.active)windowProbe="\n視窗核驗：視窗 "+windows+"／相符 "+matches+"；應用 "+(app?1:0)+"／主螢幕 "+(display?1:0)
            +"；活動 "+(active?1:0)+"／焦點 "+(focused?1:0)+"；根相符 "+(root?1:0)+"／可觸點 "+(touchable?1:0)
            +"；其他前景 "+otherApps+"／遮擋 "+overlaps+"／其他控制 "+competing
            +"；導航 "+phase+"／控制節點 "+subtreeCount+"／衝突 "+conflicts+"；本次證明 "+(allowed?"通過":"未通過");
    }
    synchronized void cacheProbe(int manager,int old,int add,int attempts,boolean fresh,long now){
        expire(now);
        if(active)probe+="\n快取補讀：原始管理 "+manager+"／舊商品 "+old+"／新增標籤 "+add+"；已用策略 "+attempts+"/2；本次新讀 "+(fresh?1:0);
    }
    enum VisualGate {
        API("系統版本"), SCOPE("非原始任務範圍"), ADDRESS("官方管理網址未核對"),
        ADDRESS_ORIGIN("Chrome 僅提供官方網域，未提供管理路徑"),
        ADDRESS_PATH("官方網址非已核對的管理清單路徑"),
        ADDRESS_QUERY("管理網址含未核准的篩選或頁碼"),
        ADDRESS_FRAGMENT("管理網址含未核准的片段"),
        ADDRESS_UNTRUSTED("管理網址無法安全核對"),
        NOT_SPARSE("原生結構已有資訊"), WINDOW("前景視窗證明不足"), RETRY_SCOPE("等待原視窗"),
        EXHAUSTED("辨識次數已用完"), CAPTURE("本機辨識中"), INTERRUPTED("前景改變，丟棄舊畫面"),
        REJECTED("辨識未通過"), PROVED("兩張畫面已核對"), DISPATCHED("已請求唯一新增");
        final String label;
        VisualGate(String label){this.label=label;}
    }
    synchronized void visualGate(VisualGate gate,int attempts,long now){
        expire(now);
        if(active&&gate!=null)visualGate="\n本機視覺續接："+gate.label+"；已開始 "+Math.max(0,Math.min(2,attempts))+"/2";
    }
    synchronized void visualProbe(int headings,int old,int adds,int previews,int pages,int footers,int conflicts,int frames,boolean valid,long now){
        expire(now);
        if(active)visualProbe="\n本機視覺：畫面 "+frames+"/2；管理 "+headings+"／舊商品 "+old+"／新增 "+adds
            +"／預覽 "+previews+"／頁碼 "+pages+"／頁尾 "+footers+"／衝突 "+conflicts+"／證明 "+(valid?1:0);
    }
    synchronized void formCacheProbe(int attempts,int pending,boolean fresh,long now){
        expire(now);
        if(active)probe+="\n表單快取補讀：已用策略 "+attempts+"/2；待新讀 "+pending+"；本次新讀 "+(fresh?1:0);
    }
    synchronized void formStructureProbe(int total,int roles,int editable,int settable,int visible,int bounds,
            int title,int description,int limit40,int limit160,int counter40,int counter160,boolean fresh,long now){
        expire(now);
        if(active)probe+="\n欄位結構：節點 "+total+"／文字角色 "+roles+"／編輯 "+editable+"／可設定 "+settable+"／可見 "+visible+"／範圍 "+bounds
            +"；標籤 "+title+"/"+description+"；字數限制 "+limit40+"/"+limit160+"；空白計數 "+counter40+"/"+counter160+"；本次新讀 "+(fresh?1:0);
    }
    synchronized void pairedFormProbe(int roles,int metadata,int titleRows,int descriptionRows,int counterMask,int shape,boolean verified,long now){
        expire(now);
        if(active)probe+="\n雙欄原生核對：角色 "+roles+"／相容配對 "+metadata+"／同行標籤 "+titleRows+"/"+descriptionRows
            +"／字數證據 "+(counterMask&3)+"／形狀 "+shape+"／證明 "+(verified?1:0);
    }
    synchronized void geometryFormProbe(boolean pair,boolean titleVisible,boolean descriptionVisible,long now){
        expire(now);
        if(active)probe+="\n表單補辨識：雙欄 "+(pair?1:0)+"／標題可見 "+(titleVisible?1:0)+"／說明可見 "+(descriptionVisible?1:0);
    }
    synchronized void copyrightProbe(int roles,int labels,int shown,int hidden,int reveal,int geometry,
            boolean focus,boolean scroll,boolean usedReveal,boolean usedBlur,boolean focusAction,boolean usedFocus,boolean usedScroll,long now){
        expire(now);
        if(active)copyrightProbe="\n版權續接：文字角色 "+roles+"／精確標籤 "+labels+"／可見標籤 "+shown+"／隱藏角色 "+hidden
            +"；可呈現 "+reveal+"／同行證明 "+geometry+"；說明焦點 "+(focus?1:0)+"／文件可捲動 "+(scroll?1:0)
            +"；呈現 "+(usedReveal?1:0)+"/1／解除焦點 "+(usedBlur?1:0)+"/1／原生焦點可請求 "+(focusAction?1:0)+"／已請求 "+(usedFocus?1:0)+"/1／文件捲動 "+(usedScroll?1:0)+"/1";
    }
    synchronized void clearFormProbe(long now){expire(now);if(active){formProbe="";copyrightProbe="";uploadProbe="";uploadCaptureProbe="";}}
    synchronized void uploadCaptureProbe(boolean primaryComplete,boolean retried,boolean retryComplete,long now){
        expire(now);if(active)uploadCaptureProbe="\n上傳編輯器完整補讀：首讀 "+(primaryComplete?1:0)
            +"；正常子節點補讀 "+(retried?1:0)+"；補讀完整 "+(retryComplete?1:0);
    }
    synchronized void uploadProbe(int count,int target,boolean stable,long now){
        expire(now);
        if(active)uploadProbe=count>=0&&count<=target&&FormAssistPolicy.countOptionBit(target)!=0
            ?"\n最後核對官方畫面張數 "+count+"/"+target+"；完整張數兩次核對 "+(stable?"通過":"未通過")+"；非官方回執":"";
    }
    synchronized void formProbe(int present,int matching,int occupied,int ambiguous,int requested,long now){
        expire(now);
        if(active)formProbe="\n三欄核對：已辨識 "+Integer.bitCount(present&7)+"/3；實際相符 "+Integer.bitCount(matching&7)
            +"/3；已請求 "+Integer.bitCount(requested&7)+"；已有不同內容 "+Integer.bitCount(occupied&7)
            +"；歧義 "+Integer.bitCount(ambiguous&7);
    }
    synchronized void finish(Step next,long now) {
        expire(now);
        if(active){active=false;step=next;}
    }
    synchronized Step snapshot(long now) {
        expire(now);
        return step;
    }
    synchronized String description(long now){
        Step current=snapshot(now);
        if((current==Step.WINDOW_TRANSITION||current==Step.LINE_LOGIN_WAIT||current==Step.LINE_LOGIN_NAV_WAIT||current==Step.LINE_LOGIN_REQUIRED||current==Step.LINE_LOGIN_REPEATED||current==Step.EXPIRED||current==Step.CONNECTION_LOST||current==Step.INTERRUPTED||current==Step.CANCELLED||current==Step.WINDOW_ERROR)
            &&lastSpecific!=Step.IDLE&&lastSpecific!=current)
            return current.message+"\n最後具體辨識狀態："+lastSpecific.message+(probe.isEmpty()?"":"\n"+probe)+nativeLiveProbe+nativeShellProbe+nativeForegroundProbe+nativePairProbe+nativeDispatchProbe+nativePostWriteProbe+nativePreWriteProbe+nativeWindowRootProbe+nativeMissingWindowProbe+nativePreWriteRouteProbe+windowProbe+formProbe+visualProbe+visualGate+copyrightProbe+uploadProbe+uploadCaptureProbe+treeProbe+missingTreeProbe;
        return current.message+(probe.isEmpty()?"":"\n"+probe)+nativeLiveProbe+nativeShellProbe+nativeForegroundProbe+nativePairProbe+nativeDispatchProbe+nativePostWriteProbe+nativePreWriteProbe+nativeWindowRootProbe+nativeMissingWindowProbe+nativePreWriteRouteProbe+windowProbe+formProbe+visualProbe+visualGate+copyrightProbe+uploadProbe+uploadCaptureProbe+treeProbe+missingTreeProbe;
    }
    private void expire(long now) {
        if(active && now>=deadline){active=false;step=Step.EXPIRED;}
    }
}
