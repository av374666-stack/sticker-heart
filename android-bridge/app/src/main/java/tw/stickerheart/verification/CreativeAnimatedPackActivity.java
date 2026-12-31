package tw.stickerheart.verification;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Private APNG preview, export and owner-controlled isolated handoff. No automatic official action. */
public final class CreativeAnimatedPackActivity extends Activity {
    static final String SOURCE="verifiedStaticPreview",COUNT="stickerCount",DRAFT_ID="animatedSourceDraft";
    private static final int EXPORT=87,MOVIE_EXPORT=88;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Button generate,chooseMotion,aiMotion,clipMotion,play,export,product,sale,revoke,makeMovie,playMovie,exportMovie;
    private AlertDialog motionDialog;
    private AlertDialog movieDialog;
    private VideoView movieVideo;
    private CreativeAssetStore movieAssets;
    private File movieFolder;
    private String movieName,moviePack,movieExportName;
    private int movieIndex;
    private AlertDialog productDialog;
    private CreativeProductStore productStore;
    private CreativeAiProvenance provenance;
    private CreativeStaticDraftStore draftStore;
    private Spinner select;
    private ImageView image;
    private TextView status;
    private File sourceFolder,folder;
    private String sourceName,packName,exportName,draftId;
    private int count,selected;
    private boolean resumed,closed,busy,awaiting;
    private List<Bitmap> frames=Collections.emptyList();
    private int playback;
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(closed||!resumed||frames.size()!=CreativeAnimatedPack.FRAMES)return;
            if(playback>=CreativeAnimatedPack.FRAMES*CreativeAnimatedPack.LOOPS){image.setImageBitmap(frames.get(0));return;}
            image.setImageBitmap(frames.get(playback++%frames.size()));handler.postDelayed(this,CreativeAnimatedPack.DELAY_MS);
        }
    };
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        sourceFolder=new File(getCacheDir(),"creative-static-preview-v1");folder=new File(getCacheDir(),"creative-animated-preview-v1");
        movieFolder=new File(getCacheDir(),"creative-motion-movie-v1");movieAssets=new CreativeAssetStore(new File(getNoBackupFilesDir(),"creative-case-assets-v1"));
        sourceName=getIntent().getStringExtra(SOURCE);count=getIntent().getIntExtra(COUNT,0);
        draftId=getIntent().getStringExtra(DRAFT_ID);
        productStore=new CreativeProductStore(new File(getNoBackupFilesDir(),"creative-animated-product-details-v1"));
        provenance=new CreativeAiProvenance(this);
        draftStore=new CreativeStaticDraftStore(new File(getNoBackupFilesDir(),"creative-static-drafts-v1"));
        if(state!=null){packName=state.getString("pack");exportName=state.getString("export");selected=state.getInt("selected");awaiting=state.getBoolean("awaiting");movieName=state.getString("movieName");moviePack=state.getString("moviePack");movieIndex=state.getInt("movieIndex",-1);movieExportName=state.getString("movieExportName");}
        if(selected<0||selected>count)selected=0;
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setBackgroundColor(0xff101014);
        int pad=(int)(16*getResources().getDisplayMetrics().density);body.setPadding(pad,pad,pad,pad);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(body);
        scroll.setOnApplyWindowInsetsListener((v,i)->{body.setPadding(pad+i.getSystemWindowInsetLeft(),pad+i.getSystemWindowInsetTop(),pad+i.getSystemWindowInsetRight(),pad+i.getSystemWindowInsetBottom());return i;});
        body.addView(label("製作動態貼圖草稿",28));
        body.addView(label("使用已核對的靜態貼圖，選擇動作或由本機 AI 編排5格平移／縮放。每次1秒、播放2次。保留原作，不是AI生成新影片或有聲貼圖。",20));
        generate=button("產生動態 APNG 與 ZIP");body.addView(generate);
        chooseMotion=button("選擇動態方式");body.addView(chooseMotion);
        aiMotion=button("AI 自主編排動態");body.addView(aiMotion);
        select=new Spinner(this);List<String> names=new ArrayList<>();
        if(CreativeAnimatedPack.supported(count)){
            for(int i=1;i<=count;i++)names.add(String.format(Locale.ROOT,"貼圖 %02d",i));names.add("主要圖片");
        }else names.add("只支援8／16／24張");
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);select.setAdapter(adapter);
        select.setSelection(selected);select.setContentDescription("選擇要預覽或參考的貼圖");body.addView(select);
        image=new ImageView(this);image.setBackgroundColor(0xffcccccc);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription("動態APNG實際畫格");body.addView(image,new LinearLayout.LayoutParams(-1,(int)(270*getResources().getDisplayMetrics().density)));
        play=button("播放本張動畫");body.addView(play);
        clipMotion=button("原影片轉本張動態貼圖");body.addView(clipMotion);
        export=button("另存動態 ZIP");body.addView(export);
        makeMovie=button("製作原音影音 MP4");body.addView(makeMovie);
        playMovie=button("播放影音成品");body.addView(playMovie);
        exportMovie=button("另存影音 MP4");body.addView(exportMovie);
        product=button("動態商品資料／複製");body.addView(product);
        sale=button("準備動態貼圖販售");body.addView(sale);
        revoke=button("撤回動態 ZIP 交接");body.addView(revoke);
        status=label("尚未產生。原始素材、靜態草稿及四套官方貼圖不變。",20);body.addView(status);setContentView(scroll);
        generate.setOnClickListener(v->build());chooseMotion.setOnClickListener(v->pickMotion());aiMotion.setOnClickListener(v->askMotion());play.setOnClickListener(v->startPlayback());
        clipMotion.setOnClickListener(v->chooseClip());
        makeMovie.setOnClickListener(v->chooseMovieAudio());playMovie.setOnClickListener(v->showMovie());exportMovie.setOnClickListener(v->chooseMovieDestination());
        product.setOnClickListener(v->showAnimatedProduct(false));sale.setOnClickListener(v->{if(showQuickResume()==null)showAnimatedProduct(true);});
        revoke.setOnClickListener(v->{
            if(!resumed||busy||awaiting)return;
            new AlertDialog.Builder(this).setTitle("撤回動態貼圖 ZIP 交接")
                .setMessage("僅撤回這份短期動態貼圖交接副本，靜態草稿、原始素材、原有四套及已另存的作品不變。已由其他應用程式讀取的資料無法收回。")
                .setNegativeButton("取消",null).setPositiveButton("撤回",(d,w)->{
                    CreativeAnimatedDraftZipProvider.clear(this);status.setText("動態 ZIP 交接已撤回；其他產品與原始素材保留。");controls();
                }).show();
        });
        export.setOnClickListener(v->{
            if(!ready())return;
            new AlertDialog.Builder(this).setTitle("確認動態作品權利")
                .setMessage("確認文字及圖像由您創作或已取得必要授權。這是獨立的動態貼圖ZIP，並非靜態或有聲商品。只另存，不會上傳、同意條款、送審或販售。")
                .setNegativeButton("取消",null).setPositiveButton("確認另存",(d,w)->chooseDestination()).show();
        });
        select.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(AdapterView<?> parent,android.view.View view,int position,long id){
                if(position!=selected){selected=position;if(resumed&&!busy&&!awaiting&&packName!=null)loadPreview();}
            }
            @Override public void onNothingSelected(AdapterView<?> parent){}
        });
        controls();
    }
    private TextView label(String text,int size){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(0xfffff0df);v.setPadding(0,10,0,10);return v;}
    private Button button(String text){Button b=new Button(this);b.setText(text);b.setTextSize(24);b.setTextColor(0xfffff0df);b.setMinHeight((int)(64*getResources().getDisplayMetrics().density));b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff513044));return b;}
    private boolean ready(){return resumed&&!busy&&!awaiting&&packName!=null&&frames.size()==CreativeAnimatedPack.FRAMES;}
    private void controls(){
        boolean idle=resumed&&!busy&&!awaiting;
        boolean canBuild=idle&&CreativeAnimatedPack.supported(count)&&sourceName!=null;
        generate.setEnabled(canBuild);chooseMotion.setEnabled(canBuild);aiMotion.setEnabled(canBuild);
        select.setEnabled(canBuild);play.setEnabled(ready());export.setEnabled(ready());
        clipMotion.setEnabled(ready());makeMovie.setEnabled(ready());playMovie.setEnabled(movieReady());exportMovie.setEnabled(movieReady());
        product.setEnabled(productReady());sale.setEnabled(productReady());
        revoke.setEnabled(idle&&CreativeAnimatedDraftZipProvider.activeFiles(this,System.currentTimeMillis()).length>0);
    }
    private void clearFrames(){handler.removeCallbacks(tick);image.setImageDrawable(null);for(Bitmap b:frames)b.recycle();frames=Collections.emptyList();}
    private void startPlayback(){if(!ready())return;handler.removeCallbacks(tick);playback=0;tick.run();}
    private boolean motionReady(){return resumed&&!busy&&!awaiting&&!closed&&CreativeAnimatedPack.supported(count)&&sourceName!=null;}
    private void pickMotion(){
        if(!motionReady())return;
        motionDialog=new AlertDialog.Builder(this).setTitle("選擇整套動畫動作")
            .setItems(new String[]{"上下彈跳","左右搖擺","柔和縮放"},(d,i)->build(i==0?CreativeMotionPlan.BOUNCE:i==1?CreativeMotionPlan.SWAY:CreativeMotionPlan.PULSE,false))
            .setNegativeButton("取消",null).create();motionDialog.show();
    }
    private void askMotion(){
        if(!motionReady())return;
        handler.removeCallbacks(tick);busy=true;controls();status.setText("正在核對選取的靜態作品…");
        final int index=selected;
        worker.execute(()->{
            try{
                Bitmap reference=CreativeAnimatedPack.motionReference(CreativeStaticPack.exact(sourceFolder,sourceName),count,index);
                runOnUiThread(()->{
                    if(closed){reference.recycle();return;}
                    busy=false;controls();
                    if(!resumed||index!=selected){reference.recycle();status.setText("未使用參考圖，原作保留。");return;}
                    reviewMotionReference(index,reference);
                });
            }catch(IOException|RuntimeException error){
                runOnUiThread(()->{if(!closed){busy=false;controls();status.setText("無法核對選取的靜態作品；未呼叫AI，原作保留。");}});
            }
        });
    }
    /** The bitmap shown here is the only optional bitmap handed to the local motion model. */
    AlertDialog reviewMotionReference(int index,Bitmap reference){
        if(!motionReady()||index!=selected||reference==null||reference.isRecycled()){
            if(reference!=null&&!reference.isRecycled())reference.recycle();return null;
        }
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(16*getResources().getDisplayMetrics().density);box.setPadding(pad,pad,pad,pad);
        TextView notice=new TextView(this);notice.setTextSize(20);notice.setText("Gemini Nano 本機編排五格平移與縮放。預設只使用文字構想；勾選才使用下方已核對的單張貼圖，不讀其他私密圖片、販售ZIP或原音。不是AI生成新影片。");box.addView(notice);
        ImageView preview=new ImageView(this);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);preview.setBackgroundColor(0xffcccccc);
        preview.setImageBitmap(reference);preview.setContentDescription("本次唯一可選AI動作參考圖");
        box.addView(preview,new LinearLayout.LayoutParams(-1,(int)(200*getResources().getDisplayMetrics().density)));
        CheckBox visual=new CheckBox(this);visual.setTextSize(20);visual.setText("同意使用上方這張圖片作為本機AI參考");box.addView(visual);
        EditText brief=new EditText(this);brief.setHint("例如：輕快打招呼；若同意參考圖，可留空由AI自主編排");brief.setTextSize(22);brief.setMinLines(2);
        brief.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(CreativeMotionPlan.MAX_BRIEF)});box.addView(brief);
        ScrollView scroll=new ScrollView(this);scroll.addView(box);
        final boolean[] transferred={false};
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("本機 AI 動作構想").setView(scroll).setNegativeButton("取消",null)
            .setPositiveButton("生成動作",null).create();
        dialog.setOnDismissListener(d->{preview.setImageDrawable(null);if(!transferred[0]&&!reference.isRecycled())reference.recycle();});
        motionDialog=dialog;dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String input=brief.getText().toString();
            if(!visual.isChecked()&&input.trim().isEmpty()){brief.setError("請輸入構想，或明示同意使用這張圖片");return;}
            if(!motionReady()||index!=selected){dialog.dismiss();return;}
            Bitmap approved=visual.isChecked()?reference:null;
            transferred[0]=approved!=null;preview.setImageDrawable(null);dialog.dismiss();
            generateMotion(input,index,approved);
        });return dialog;
    }
    private void generateMotion(String brief,int index,Bitmap reference){
        if(!motionReady()||index!=selected){if(reference!=null)reference.recycle();return;}
        handler.removeCallbacks(tick);busy=true;controls();status.setText("正在由本機 AI 編排動作並製作實際預覽…");
        worker.execute(()->{
            try{
                CreativeMotionPlan plan=CreativeAiNano.motion(brief,reference);
                List<Bitmap> sample=CreativeAnimatedPack.previewMotion(CreativeStaticPack.exact(sourceFolder,sourceName),count,index,plan);
                runOnUiThread(()->{
                    if(closed||!resumed){for(Bitmap b:sample)b.recycle();if(!closed){busy=false;controls();status.setText("已離開預覽，沒有採用或保存新動畫。");}return;}
                    busy=false;controls();reviewMotion(plan,index,sample);
                    status.setText("已取得本機 AI 動作及實際五格預覽，需核對後採用");
                });
            }catch(CreativeAiNano.NotReady error){runOnUiThread(()->{if(closed)return;busy=false;controls();status.setText(CreativeInputActivity.aiStateText(error.state));});}
            catch(Exception|LinkageError error){runOnUiThread(()->{if(closed)return;busy=false;controls();status.setText("未取得有效 AI 動作及實際預覽；不以固定動畫冒充 AI，先前作品保留。");});}
            finally{if(reference!=null&&!reference.isRecycled())reference.recycle();}
        });
    }
    private void reviewMotion(CreativeMotionPlan plan,int index,List<Bitmap> sample){
        if(!motionReady()||sample.size()!=CreativeAnimatedPack.FRAMES){for(Bitmap b:sample)b.recycle();return;}
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(12*getResources().getDisplayMetrics().density);box.setPadding(pad,pad,pad,pad);
        ImageView preview=new ImageView(this);preview.setBackgroundColor(0xffcccccc);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setContentDescription("實際AI動作預覽畫格");
        box.addView(preview,new LinearLayout.LayoutParams(-1,(int)(240*getResources().getDisplayMetrics().density)));
        TextView note=new TextView(this);note.setTextSize(20);
        note.setText("實際預覽："+(index<count?String.format(Locale.ROOT,"貼圖 %02d",index+1):"主要圖片")+"。五格、1秒、播放2次；同一動作套用整套。採用前不寫入新ZIP或AI來源。");
        box.addView(note);
        Button replay=new Button(this);replay.setText("重播實際動畫");replay.setTextSize(22);box.addView(replay);
        TextView coordinates=new TextView(this);coordinates.setTextSize(16);coordinates.setText(plan.describe());box.addView(coordinates);
        ScrollView scroll=new ScrollView(this);scroll.addView(box);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("核對 AI 實際動畫").setView(scroll)
            .setNegativeButton("不採用",null).setPositiveButton("採用並製作動畫",(d,w)->build(plan,true)).create();
        final int[] position={0};
        final Runnable animation=new Runnable(){
            @Override public void run(){
                if(closed||!resumed||!dialog.isShowing())return;
                if(position[0]>=CreativeAnimatedPack.FRAMES*CreativeAnimatedPack.LOOPS){preview.setImageBitmap(sample.get(0));return;}
                preview.setImageBitmap(sample.get(position[0]++%sample.size()));handler.postDelayed(this,CreativeAnimatedPack.DELAY_MS);
            }
        };
        replay.setOnClickListener(v->{handler.removeCallbacks(animation);position[0]=0;animation.run();});
        dialog.setOnDismissListener(d->{handler.removeCallbacks(animation);preview.setImageDrawable(null);for(Bitmap b:sample)b.recycle();});
        motionDialog=dialog;dialog.show();animation.run();
    }
    private void build(){build(CreativeMotionPlan.BOUNCE,false);}
    private void build(CreativeMotionPlan plan,boolean ai){
        if(!motionReady())return;
        handler.removeCallbacks(tick);busy=true;controls();status.setText("本機製作並檢查所有 APNG 畫格；可能需要一點時間…");
        final int index=selected;
        worker.execute(()->{
            try{
                File src=CreativeStaticPack.exact(sourceFolder,sourceName);
                File pack=CreativeAnimatedPack.build(src,count,folder,plan);
                if(ai)provenance.markAnimated(pack.getName()); // Mark exact digest before it can be previewed/exported.
                List<Bitmap> images=CreativeAnimatedPack.preview(pack,count,index);
                present(pack.getName(),index,images);
            }catch(IOException|RuntimeException e){runOnUiThread(()->{if(closed)return;busy=false;controls();status.setText("新動畫未通過本機檢查；先前動畫、原素材及原作品保留。");});}
        });
    }
    private void loadPreview(){
        if(packName==null||busy||awaiting)return;
        String name=packName;int index=selected;clearFrames();busy=true;controls();status.setText("讀回已核對的動態畫格…");
        worker.execute(()->{
            try{present(name,index,CreativeAnimatedPack.preview(CreativeAnimatedPack.exact(folder,name),count,index));}
            catch(IOException|RuntimeException e){failed("動態暫存已失效，請重新製作；原作品保留。");}
        });
    }
    private void present(String name,int index,List<Bitmap> images){
        runOnUiThread(()->{
            if(closed){for(Bitmap b:images)b.recycle();return;}
            clearFrames();busy=false;packName=name;
            if(index!=selected){for(Bitmap b:images)b.recycle();loadPreview();return;}
            frames=images;image.setImageBitmap(frames.get(0));
            status.setText("已產生 "+count+" 張 APNG＋動態主圖／靜態標籤。"+(provenance.animated(name)?"此動畫採用AI處理。":"")+"逐格像素、透明邊、時長、檔案大小及ZIP完整性檢查通過。請逐張播放核對，官方審核仍待完成。");
            controls();
        });
    }
    private void failed(String message){runOnUiThread(()->{if(!closed){clearFrames();busy=false;packName=null;status.setText(message);controls();}});}
    private boolean productReady(){return ready()&&CreativeStaticDraftCodec.validId(draftId);}
    AlertDialog showQuickResume(){
        if(!productReady()||productDialog!=null||LocalFormAssistService.consentActive())return null;
        final CreativeProductDetails prior;
        try{prior=productStore.read(draftId);}
        catch(IOException|RuntimeException failure){return null;}
        if(!quickCurrent(prior))return null;
        handler.removeCallbacks(tick);
        AlertDialog dialog=CreativeProductQuickResume.create(this,prior,"動態",()->quickCurrent(prior),()->{
            if(!quickCurrent(prior)){status.setText("動態作品或資料已改變；未交接。");return;}
            prepareAnimatedHandoff(prior,true);
        },()->showAnimatedProduct(true));
        productDialog=dialog;dialog.setOnDismissListener(d->{if(productDialog==dialog)productDialog=null;});dialog.show();return dialog;
    }
    private boolean quickCurrent(CreativeProductDetails prior){
        if(!productReady()||LocalFormAssistService.consentActive())return false;
        try{
            CreativeStaticDraftCodec.Snapshot snapshot=draftStore.read(draftId);
            boolean knownAi=provenance.any(draftId,snapshot.source,snapshot.overrides)||provenance.animated(packName);
            return CreativeProductQuickResume.matches(prior,draftId,packName,count,knownAi)&&prior.equals(productStore.read(draftId));
        }catch(IOException|RuntimeException e){return false;}
    }
    /** Save a distinct animated product record, never overwrite static metadata or source files. */
    AlertDialog showAnimatedProduct(boolean handoff){
        if(!productReady()||productDialog!=null)return null;
        if(handoff&&LocalFormAssistService.consentActive()){status.setText("原有貼圖輔助進行中，未開啟動態交接。");return null;}
        final String id=draftId,name=packName;final int items=count;
        final CreativeProductDetails prior;final boolean knownAi;
        try{CreativeStaticDraftCodec.Snapshot snapshot=draftStore.read(id);prior=productStore.read(id);
            boolean sourceAi=provenance.any(id,snapshot.source,snapshot.overrides);if(sourceAi)provenance.markDraft(id);
            knownAi=sourceAi||provenance.animated(name);}
        catch(IOException|RuntimeException unavailable){status.setText("原草稿或動態商品資料無法核對，未交接；原資料保留。");return null;}
        handler.removeCallbacks(tick);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);int pad=(int)(16*getResources().getDisplayMetrics().density);panel.setPadding(pad,pad,pad,pad);
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);
        TextView warning=new TextView(this);warning.setTextSize(18);
        EditText title=productField(panel,"動態商品標題",prior==null?"":prior.title,CreativeProductDetails.MAX_TITLE,false,warning);
        EditText description=productField(panel,"動態商品說明",prior==null?"":prior.description,CreativeProductDetails.MAX_DESCRIPTION,true,warning);
        EditText copyright=productField(panel,"動態版權聲明",prior==null?"":prior.copyright,CreativeProductDetails.MAX_COPYRIGHT,false,warning);
        TextView aiLabel=new TextView(this);aiLabel.setTextSize(20);aiLabel.setText("本次作品是否使用 AI（須本人如實申報）");panel.addView(aiLabel);
        RadioGroup ai=new RadioGroup(this);ai.setOrientation(RadioGroup.VERTICAL);
        RadioButton yes=new RadioButton(this),no=new RadioButton(this);yes.setId(android.view.View.generateViewId());no.setId(android.view.View.generateViewId());
        yes.setText("有使用 AI");no.setText("未使用 AI");yes.setTextSize(20);no.setTextSize(20);ai.addView(yes);ai.addView(no);panel.addView(ai);
        if(prior!=null&&prior.matches(id,name,items)&&(!knownAi||prior.ai==CreativeProductDetails.AI_USED))ai.check(prior.ai==CreativeProductDetails.AI_USED?yes.getId():no.getId());
        if(knownAi){no.setEnabled(false);aiLabel.setText("本動態作品採用AI文案／素材／動作編排；請如實確認");}
        TextView notice=new TextView(this);notice.setTextSize(18);
        notice.setText("動態商品與靜態商品分開。LINE 請選正確動態貼圖類型、如實填寫資料及確認售價；已建立者只續接原草稿。不可用於既有四套靜態貼圖。");panel.addView(notice);
        CheckBox resume=new CheckBox(this),rights=new CheckBox(this);
        if(handoff){resume.setText("續接 Chrome 目前頁面（不重開管理頁）");resume.setTextSize(20);panel.addView(resume);
            rights.setText("我核對本次動態預覽，確認素材有使用權，並同意僅交接本份動態 ZIP 15分鐘。不代上傳、送審或開始販售。");rights.setTextSize(18);panel.addView(rights);}
        warning.setText(prior!=null&&!prior.matches(id,name,items)?"動態作品已改變，請重新核對資料及 AI 使用情形。":"請填寫資料並如實選擇 AI 使用情形。");panel.addView(warning);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("動態商品資料｜"+items+"張").setView(scroll)
            .setNegativeButton("取消",null).setPositiveButton(handoff?"確認並開啟官方頁":"保存動態商品資料",null).create();
        productDialog=dialog;dialog.setOnDismissListener(d->{if(productDialog==dialog)productDialog=null;});
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!productReady()||!id.equals(draftId)||!name.equals(packName)||items!=count){dialog.dismiss();return;}
            int checked=ai.getCheckedRadioButtonId(),choice=checked==yes.getId()?CreativeProductDetails.AI_USED:checked==no.getId()?CreativeProductDetails.AI_NOT_USED:-1;
            if(knownAi&&choice!=CreativeProductDetails.AI_USED){warning.setText("已採用AI素材，須如實選擇使用AI");return;}
            CreativeProductDetails details;
            try{details=new CreativeProductDetails(id,name,items,title.getText().toString(),description.getText().toString(),copyright.getText().toString(),choice);}
            catch(IllegalArgumentException invalid){warning.setText("請填妥三欄及 AI 使用選項；不得空白或超過本機字數上限。");return;}
            if(handoff&&(LocalFormAssistService.consentActive()||!rights.isChecked())){warning.setText("請確認使用權，並先完成既有四套販售輔助。");return;}
            try{draftStore.read(id);productStore.save(details);}
            catch(IOException|RuntimeException error){warning.setText("保存未完成；原資料保留，未交接。");return;}
            dialog.dismiss();status.setText("動態商品資料已本機保存及讀回；未送往 LINE。");
            if(handoff)prepareAnimatedHandoff(details,resume.isChecked());
        }));dialog.show();return dialog;
    }
    private EditText productField(LinearLayout panel,String field,String value,int limit,boolean multi,TextView warning){
        TextView label=new TextView(this);label.setTextSize(20);label.setText(field+"（本機上限 "+limit+" 字）");panel.addView(label);
        EditText input=new EditText(this);input.setSingleLine(!multi);input.setTextSize(22);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|(multi?android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE:0));if(multi)input.setMinLines(2);
        input.setFilters(new android.text.InputFilter[]{(src,start,end,dst,ds,de)->{
            if(dst.length()-(de-ds)+(end-start)>limit){warning.setText(field+"超過本機上限，保留原內容。");return dst.subSequence(ds,de);}return null;
        }});input.setText(value);panel.addView(input);
        Button copy=new Button(this);copy.setText("複製"+field);copy.setTextSize(20);panel.addView(copy);
        copy.setOnClickListener(v->{
            if(!productReady())return;
            String raw=input.getText().toString();if(!CreativeProductDetails.validText(raw,limit,multi)){warning.setText("請核對欄位內容。");return;}
            try{android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                if(clipboard==null){warning.setText("剪貼簿不可用。");return;}
                clipboard.setPrimaryClip(ClipData.newPlainText(field,raw.trim()));warning.setText("已複製，本人可貼入正確動態商品欄位。");
            }catch(RuntimeException error){warning.setText("無法複製；原資料保留。");}
        });return input;
    }
    private void prepareAnimatedHandoff(CreativeProductDetails details,boolean resumeChrome){
        if(!productReady()||details==null||!details.matches(draftId,packName,count)||LocalFormAssistService.consentActive())return;
        try{
            if(CreativeStaticPackActivity.creativeBrowserIntent(getPackageManager().getLaunchIntentForPackage(FormAssistPolicy.CHROME),resumeChrome)==null){
                status.setText("無法續接 Chrome 原頁面，未另開管理頁。");return;}
        }catch(RuntimeException unavailable){status.setText("Chrome 不可用；未交接動態 ZIP。");return;}
        final String name=packName;final int items=count;handler.removeCallbacks(tick);busy=true;controls();status.setText("重新核對完整動態 APNG ZIP…");
        worker.execute(()->{
            boolean published=false;
            try{
                CreativeProductDetails saved=productStore.read(details.draftId);
                draftStore.read(details.draftId);
                if(!details.equals(saved)||LocalFormAssistService.consentActive())throw new IOException("product changed");
                File pack=CreativeAnimatedPack.exact(folder,name);
                if(!LocalFormAssistService.consentActive())published=CreativeAnimatedDraftZipProvider.publish(this,pack,items);
            }catch(IOException|RuntimeException failure){}
            final boolean done=published;
            runOnUiThread(()->{
                if(closed)return;busy=false;controls();
                if(!done){status.setText("動態交接未完成，先前交接及原資料保留；未開啟官方頁。");return;}
                status.setText("已準備動態貼圖 ZIP 15分鐘。請在正確 LINE 動態商品的選檔頁選「貼圖傳心－動態貼圖 ZIP」，未上傳或送審。");
                if(!resumed||LocalFormAssistService.consentActive())return;
                try{
                    Intent browser=CreativeStaticPackActivity.creativeBrowserIntent(getPackageManager().getLaunchIntentForPackage(FormAssistPolicy.CHROME),resumeChrome);
                    if(browser==null){status.setText("動態 ZIP 已準備；無法續接 Chrome，未另開管理頁。");return;}
                    startActivity(browser);
                }catch(RuntimeException unavailable){status.setText("動態 ZIP 已準備，Chrome 無法開啟；未上傳或送審。");}
            });
        });
    }
    private boolean movieReady(){return ready()&&movieName!=null&&packName.equals(moviePack)&&selected==movieIndex;}
    /** Explicit original video and one-second position, then a new verified ZIP. */
    private void chooseClip(){
        if(!ready())return;handler.removeCallbacks(tick);busy=true;controls();status.setText("讀取本機原影片清單…");
        final String pack=packName;final int index=selected;
        worker.execute(()->{
            try{
                List<CreativeAssetStore.Asset> clips=new ArrayList<>();
                for(CreativeAssetStore.Asset a:movieAssets.list())if(a.kind==CreativeAssetStore.Kind.VIDEO)clips.add(a);
                runOnUiThread(()->{
                    if(closed)return;busy=false;controls();
                    if(!ready()||!pack.equals(packName)||selected!=index)return;
                    if(clips.isEmpty()){status.setText("尚無原影片。請先在本機創作案件加入影片。");return;}
                    String[] choices=new String[clips.size()];
                    for(int i=0;i<clips.size();i++)choices[i]="影片 "+(i+1)+"｜"+String.format(Locale.TAIWAN,"%.2f MiB",clips.get(i).size/(1024.0*1024.0))+"｜"+clips.get(i).digest.substring(0,8);
                    motionDialog=new AlertDialog.Builder(this).setTitle("選取本機原影片")
                        .setItems(choices,(d,i)->confirmClip(pack,index,clips.get(i),choices[i]))
                        .setNegativeButton("取消",null).create();motionDialog.show();
                });
            }catch(IOException|RuntimeException failure){runOnUiThread(()->{if(!closed){busy=false;controls();status.setText("原影片清單無法核對，原始作品保留。");}});}
        });
    }
    private void confirmClip(String pack,int index,CreativeAssetStore.Asset clip,String name){
        if(!ready()||!pack.equals(packName)||index!=selected)return;
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(16*getResources().getDisplayMetrics().density);panel.setPadding(pad,pad,pad,pad);
        TextView message=new TextView(this);message.setTextSize(20);message.setText(name+" → "+(index==count?"主要圖片":String.format(Locale.ROOT,"貼圖 %02d",index+1))+"\n擷取指定1秒內的5格真實影像；不使用原音、不修改其它張、不自動上傳。不勾選AI去背時，僅周圍透明，影片本身背景保留。請核對素材使用權與官方規格。");panel.addView(message);
        EditText seconds=new EditText(this);seconds.setTextSize(24);seconds.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);seconds.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(3)});seconds.setHint("起始秒數（0–119）");seconds.setText("0");panel.addView(seconds);
        CheckBox cutout=new CheckBox(this);cutout.setTextSize(21);cutout.setText("本機 AI 逐格主體去背");panel.addView(cutout);
        TextView notice=new TextView(this);notice.setTextSize(18);notice.setText("勾選後，僅將指定片段五個畫格逐格交給已安裝的 Google ML Kit 本機主體分割模型。未安裝或任一格失敗均不產生新ZIP、不自動下載、不沿用未去背結果。");panel.addView(notice);
        motionDialog=new AlertDialog.Builder(this).setTitle("確認影片片段").setView(panel).setNegativeButton("取消",null).setPositiveButton("製作並預覽",null).create();motionDialog.show();
        motionDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int start;
            try{start=Integer.parseInt(seconds.getText().toString());if(start<0||start>119)throw new NumberFormatException();}
            catch(NumberFormatException invalid){seconds.setError("請輸入0至119整數秒");return;}
            boolean removeBackground=cutout.isChecked();motionDialog.dismiss();buildClip(pack,index,clip,start*1000,removeBackground);
        });
    }
    private void buildClip(String pack,int index,CreativeAssetStore.Asset clip,int startMs,boolean removeBackground){
        if(!ready()||!pack.equals(packName)||index!=selected||clip.kind!=CreativeAssetStore.Kind.VIDEO)return;
        busy=true;controls();status.setText("正核對原影片並解碼5格，建立獨立動態ZIP…");
        worker.execute(()->{
            List<Bitmap> samples=Collections.emptyList(),masked=Collections.emptyList();
            try{
                try(FileInputStream in=movieAssets.openVerified(clip)){samples=CreativeVideoFrames.clip(in,startMs);}
                if(removeBackground)masked=CreativeSubjectCutout.runClip(getApplicationContext(),samples);
                File updated=CreativeAnimatedPack.replaceFrames(CreativeAnimatedPack.exact(folder,pack),count,index,removeBackground?masked:samples,folder);
                if(removeBackground||provenance.animated(pack))provenance.markAnimated(updated.getName());
                present(updated.getName(),index,CreativeAnimatedPack.preview(updated,count,index));
            }catch(CreativeSubjectCutout.ModelMissing missing){runOnUiThread(()->{if(!closed){busy=false;controls();status.setText("本機去背模型尚未安裝，請由創作案件「AI 主體去背」明示準備模型。不以未去背作品替代，原始ZIP保留。");}});}
            catch(Exception|LinkageError failure){runOnUiThread(()->{if(!closed){busy=false;controls();status.setText(removeBackground?"逐格AI去背或動態檢查未完成；未產生替代作品，原影片與先前ZIP保留。":"影片片段不符合本機動態檢查（時長、重複畫格、檔案大小或解碼），先前ZIP與原影片均保留。");}});}
            finally{for(Bitmap sample:samples)sample.recycle();for(Bitmap frame:masked)frame.recycle();}
        });
    }
    private void chooseMovieAudio(){
        if(!ready())return;handler.removeCallbacks(tick);busy=true;controls();status.setText("讀取私人原音清單…");
        final String pack=packName;final int index=selected;
        worker.execute(()->{
            try{
                List<CreativeAssetStore.Asset> audio=new ArrayList<>();
                for(CreativeAssetStore.Asset a:movieAssets.list())if(a.kind==CreativeAssetStore.Kind.AUDIO)audio.add(a);
                runOnUiThread(()->{
                    if(closed)return;busy=false;controls();
                    if(!resumed||!ready()||!pack.equals(packName)||selected!=index)return;
                    if(audio.isEmpty()){status.setText("尚無原音。先由本機創作案件錄音，再製作影音。");return;}
                    String[] choices=new String[audio.size()];for(int i=0;i<audio.size();i++)choices[i]="原音 "+(i+1)+"｜"+String.format(Locale.TAIWAN,"%.2f MiB",audio.get(i).size/(1024.0*1024.0));
                    movieDialog=new AlertDialog.Builder(this).setTitle("選擇原音｜本機音訊")
                        .setItems(choices,(d,i)->new AlertDialog.Builder(this).setTitle("確認製作2秒影音")
                            .setMessage("使用本張動畫及選取原音前2秒，短音補靜音。白底320×320 MP4，不改原音、不改APNG、不屬LINE有聲貼圖，也不代上傳。確認素材使用權後才製作。")
                            .setNegativeButton("取消",null).setPositiveButton("確認製作",(dd,w)->buildMovie(pack,index,audio.get(i))).show())
                        .setNegativeButton("取消",null).create();movieDialog.show();status.setText("選定本機音訊；將安全解碼前2秒");
                });
            }catch(IOException|RuntimeException error){runOnUiThread(()->{if(!closed){busy=false;controls();status.setText("原音清單無法讀取；原始素材保留");}});}
        });
    }
    private void buildMovie(String pack,int index,CreativeAssetStore.Asset audio){
        if(!ready()||!pack.equals(packName)||index!=selected)return;
        busy=true;controls();status.setText("核對原音並實際編碼 H.264／AAC 影音…");
        worker.execute(()->{
            List<Bitmap> images=Collections.emptyList();
            try{
                byte[] pcm;try(FileInputStream in=movieAssets.openVerified(audio)){pcm=CreativeAudioPcm.firstTwoSeconds(in,audio.size);}
                images=CreativeAnimatedPack.preview(CreativeAnimatedPack.exact(folder,pack),count,index);
                File movie=CreativeMotionMovie.build(images,pcm,movieFolder);
                runOnUiThread(()->{if(!closed){busy=false;if(pack.equals(packName)&&selected==index){movieName=movie.getName();moviePack=pack;movieIndex=index;status.setText("已產生2秒 MP4 並核對影像／音訊兩軌，請播放確認。原音與APNG不變。");}controls();}});
            }catch(IOException|RuntimeException error){runOnUiThread(()->{if(!closed){busy=false;controls();status.setText("影音製作未完成：需要可解碼的本機純音訊及可用編碼器；原音和動態ZIP保留。");}});}
            finally{for(Bitmap image:images)image.recycle();}
        });
    }
    private void showMovie(){
        if(!movieReady())return;handler.removeCallbacks(tick);String name=movieName;busy=true;controls();
        worker.execute(()->{
            try{File f=CreativeMotionMovie.exact(movieFolder,name);
                runOnUiThread(()->{if(closed)return;busy=false;controls();if(!resumed||!movieReady()||!name.equals(movieName))return;
                    VideoView video=new VideoView(this);movieVideo=video;video.setVideoURI(Uri.fromFile(f));
                    movieDialog=new AlertDialog.Builder(this).setTitle("影音實際播放").setView(video).setPositiveButton("關閉",null).create();
                    movieDialog.setOnDismissListener(d->{video.stopPlayback();if(movieVideo==video)movieVideo=null;});
                    movieDialog.show();video.start();status.setText("播放已核對的本機 MP4");
                });
            }catch(IOException|RuntimeException e){runOnUiThread(()->{if(!closed){busy=false;controls();status.setText("影音檔已失效；原始素材保留");}});}
        });
    }
    private void chooseMovieDestination(){
        if(!movieReady())return;
        movieExportName=movieName;awaiting=true;controls();
        try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("video/mp4").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_TITLE,"StickerHeart-motion-voice.mp4"),MOVIE_EXPORT);}
        catch(RuntimeException e){awaiting=false;movieExportName=null;controls();status.setText("系統另存不可用；影音暫存保留");}
    }
    private void exportMovieResult(int result,Intent data){
        if(!awaiting||movieExportName==null)return;String name=movieExportName;movieExportName=null;awaiting=false;
        if(result!=RESULT_OK||data==null||!CreativeSourceSelection.valid(data.getData())){status.setText("取消影音另存；原始素材保留");controls();return;}
        Uri uri=data.getData();busy=true;controls();worker.execute(()->{
            String message;
            try{
                File file=CreativeMotionMovie.exact(movieFolder,name);String digest=CreativeStaticPack.digest(file);
                try(FileInputStream in=new FileInputStream(file);OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                    if(out==null)throw new IOException("destination");byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)out.write(b,0,n);out.flush();
                }
                try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null||!digest.equals(CreativeStaticPack.digest(in)))throw new IOException("readback");}
                message="MP4 已另存並完整讀回核對；非LINE動態／有聲ZIP，尚未上傳。";
            }catch(IOException|RuntimeException e){message="影音另存或讀回未完成；原始素材保留";}
            String outcome=message;runOnUiThread(()->{if(!closed){busy=false;status.setText(outcome);controls();if(frames.isEmpty()&&packName!=null)loadPreview();}});
        });
    }
    private void chooseDestination(){
        if(!ready())return;exportName=packName;awaiting=true;controls();
        try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_TITLE,"StickerHeart-animated-"+count+"-draft.zip"),EXPORT);}
        catch(RuntimeException e){awaiting=false;exportName=null;status.setText("系統另存工具不可用；動態預覽保留。");controls();}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(request==MOVIE_EXPORT){exportMovieResult(result,data);return;}if(request!=EXPORT||!awaiting)return;
        awaiting=false;String name=exportName;exportName=null;
        if(result!=RESULT_OK||data==null||data.getData()==null||!"content".equals(data.getData().getScheme())){
            status.setText("未另存，動態暫存保留。");controls();if(frames.isEmpty())loadPreview();return;
        }
        Uri uri=data.getData();busy=true;controls();
        worker.execute(()->{
            String message;
            try{
                File file=CreativeAnimatedPack.exact(folder,name);CreativeAnimatedPack.verify(file,count);
                String digest=CreativeStaticPack.digest(file);
                try(OutputStream out=getContentResolver().openOutputStream(uri,"wt");FileInputStream in=new FileInputStream(file)){
                    if(out==null)throw new IOException("destination");byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)out.write(b,0,n);out.flush();
                }
                try(InputStream in=getContentResolver().openInputStream(uri)){
                    if(in==null||!digest.equals(CreativeStaticPack.digest(in)))throw new IOException("readback");
                    message="動態ZIP已另存並逐位元核對，尚未上傳或送審。";
                }catch(IOException|RuntimeException e){message="目的端檔案未通過讀回核對，請勿直接送審。";}
            }catch(IOException|RuntimeException e){message="另存未完成，原始作品保留。";}
            String outcome=message;runOnUiThread(()->{if(!closed){busy=false;status.setText(outcome);controls();if(frames.isEmpty()&&packName!=null)loadPreview();}});
        });
    }
    @Override protected void onResume(){super.onResume();resumed=true;controls();if(packName!=null&&frames.isEmpty()&&!awaiting&&!busy)loadPreview();}
    @Override protected void onPause(){resumed=false;handler.removeCallbacks(tick);if(movieVideo!=null)movieVideo.stopPlayback();if(movieDialog!=null)movieDialog.dismiss();if(motionDialog!=null)motionDialog.dismiss();controls();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putString("pack",packName);state.putString("export",exportName);state.putInt("selected",selected);state.putBoolean("awaiting",awaiting);state.putString("movieName",movieName);state.putString("moviePack",moviePack);state.putInt("movieIndex",movieIndex);state.putString("movieExportName",movieExportName);}
    @Override public void onBackPressed(){if(busy||awaiting){status.setText("正在處理，請等候；原始素材保留。");return;}finish();}
    @Override protected void onDestroy(){closed=true;if(productDialog!=null)productDialog.dismiss();if(movieDialog!=null)movieDialog.dismiss();if(motionDialog!=null)motionDialog.dismiss();clearFrames();worker.shutdown();super.onDestroy();}
}

