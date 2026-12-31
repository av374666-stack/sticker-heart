package tw.stickerheart.verification;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.util.AtomicFile;
import android.widget.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import android.media.MediaPlayer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Independent private native creative input. Never touches LINE, an approved ZIP, or a signing key. */
public final class CreativeInputActivity extends Activity {
    private static final int PICK_IMAGE=71,PICK_AUDIO=72,PICK_INK=73,PICK_VOICE=74,PICK_CAMERA=75,PICK_DICTATION=76,PICK_PACK=77,PICK_BATCH=78,PICK_TEXT=79,PICK_VIDEO=80;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private EditText draft,ocr;
    private TextView status;
    private Button choose,batchImages,importText,aiCreate,aiDraw,aiMulti,aiEdit,aiCutout,aiCombined,merge,save,addAudio,addVideo,extractVideo,preview,recognizeExisting,remove,newInk,editInk,recordVoice,takePhoto,dictate,makePack;
    private Spinner assetPicker;
    private CreativeAssetStore assetStore;
    private CreativeAiProvenance provenance;
    private List<CreativeAssetStore.Asset> assets=Collections.emptyList();
    private MediaPlayer playing;
    private Uri pendingUri;
    private List<Uri> pendingBatch;
    private int pendingRequest;
    private String pendingInk,pendingVoice,pendingCameraAsset;
    private boolean openingVoice,openingCamera,openingDictation,openingPack,openingDocument;
    private AlertDialog imageDialog,aiDialog;
    private boolean busy,closed,loaded,resumed,assetsReady;
    private String saved="";
    private AtomicFile file;
    private static final int BG=0xff101014,TEXT=0xfffff0df,GOLD=0xffe7bf82;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        file=new AtomicFile(new File(getNoBackupFilesDir(),"creative-text-v1.txt"));
        assetStore=new CreativeAssetStore(new File(getNoBackupFilesDir(),"creative-case-assets-v1"));
        provenance=new CreativeAiProvenance(this);
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(16*getResources().getDisplayMetrics().density);
        content.setPadding(pad,pad,pad,pad);content.setBackgroundColor(BG);
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(BG);scroll.setFillViewport(true);scroll.addView(content);
        // Respect system bars on current Android devices without requiring a new permission.
        scroll.setOnApplyWindowInsetsListener((view,insets)->{
            content.setPadding(pad+insets.getSystemWindowInsetLeft(),pad+insets.getSystemWindowInsetTop(),pad+insets.getSystemWindowInsetRight(),pad+insets.getSystemWindowInsetBottom());return insets;
        });
        TextView title=label("AI 本機創作案件",28);title.setTextColor(GOLD);content.addView(title);
        content.addView(label("同一個本機案件：文字、選取圖片、直接拍照、原音檔、直接錄音、影片畫格、本機語音聽寫及可編輯手寫筆跡。選取素材存私密原始副本。",18));
        draft=editor("創作草稿");content.addView(draft);
        choose=button("照片／筆跡圖片辨識");content.addView(choose);
        batchImages=button("一次加入多張圖片");content.addView(batchImages);
        importText=button("匯入文字檔");content.addView(importText);
        takePhoto=button("直接拍照／辨識");content.addView(takePhoto);
        addAudio=button("加入原音檔");content.addView(addAudio);
        addVideo=button("加入影片素材");content.addView(addVideo);
        recordVoice=button("直接錄音");content.addView(recordVoice);
        dictate=button("本機語音聽寫");content.addView(dictate);
        aiCombined=button("AI 一鍵創作8張貼圖");content.addView(aiCombined);
        aiCreate=button("AI 創作 8 句貼圖");content.addView(aiCreate);
        aiDraw=button("AI 自主繪圖");content.addView(aiDraw);
        aiMulti=button("AI 多圖構圖");content.addView(aiMulti);
        aiEdit=button("AI 圖片再創作");content.addView(aiEdit);
        aiCutout=button("AI 主體去背");content.addView(aiCutout);
        makePack=button("製作靜態貼圖草稿");content.addView(makePack);
        newInk=button("直接手寫／畫圖");content.addView(newInk);
        assetPicker=new Spinner(this);assetPicker.setContentDescription("已保存的原始素材");assetPicker.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GOLD));assetPicker.setMinimumHeight((int)(56*getResources().getDisplayMetrics().density));content.addView(assetPicker);
        preview=button("預覽選取素材");content.addView(preview);
        extractVideo=button("擷取影片畫格");content.addView(extractVideo);
        recognizeExisting=button("辨識選取圖片／筆跡");content.addView(recognizeExisting);
        editInk=button("再編輯選取筆跡");content.addView(editInk);
        remove=button("移除選取副本");content.addView(remove);
        ocr=editor("辨識結果（可修正）");content.addView(ocr);
        merge=button("加入創作草稿");content.addView(merge);
        save=button("保存本機創作文字");content.addView(save);
        status=label("未執行辨識",18);content.addView(status);
        setContentView(scroll);
        try(FileInputStream in=file.openRead()){
            saved=CreativeTextDraft.read(in);loaded=true;
        }catch(FileNotFoundException absent){
            loaded=!file.getBaseFile().exists();
        }catch(IOException failure){loaded=false;}
        draft.setText(state==null?saved:state.getString("draft",saved));
        if(state!=null){ocr.setText(state.getString("ocr",""));String uri=state.getString("pendingUri");if(uri!=null){pendingUri=Uri.parse(uri);pendingRequest=state.getInt("pendingRequest");}pendingInk=state.getString("pendingInk");pendingVoice=state.getString("pendingVoice");openingVoice=state.getBoolean("openingVoice");pendingCameraAsset=state.getString("pendingCameraAsset");openingCamera=state.getBoolean("openingCamera");openingDictation=state.getBoolean("openingDictation");openingPack=state.getBoolean("openingPack");openingDocument=state.getBoolean("openingDocument");
            ArrayList<String> batch=state.getStringArrayList("pendingBatch");if(batch!=null)try{pendingBatch=CreativeSourceSelection.restore(batch);}catch(IllegalArgumentException ignored){}
        }
        if(!loaded)status.setText("原草稿無法讀取；保留原檔，暫停保存");
        choose.setOnClickListener(v->{
            if(busy||!assetsReady)return;
            confirmOcr(()->pick(PICK_IMAGE));
        });
        batchImages.setOnClickListener(v->{if(!busy&&assetsReady&&!openingDocument)pick(PICK_BATCH);});
        importText.setOnClickListener(v->{if(!busy&&assetsReady&&!openingDocument)pick(PICK_TEXT);});
        merge.setOnClickListener(v->{
            try{
                if(ocr.length()==0){status.setText("沒有可加入的辨識文字");return;}
                draft.setText(CreativeTextDraft.merge(draft.getText().toString(),ocr.getText().toString()));
                ocr.setText("");status.setText("已加入創作草稿，尚未保存");
            }catch(IllegalArgumentException over){status.setText("超過 12,000 字元；兩份文字均保留，請先整理。");}
        });
        takePhoto.setOnClickListener(v->{if(!busy&&assetsReady&&!openingCamera)confirmOcr(()->{stopAudio();openingCamera=true;updateControls();startActivityForResult(new Intent(this,CreativeCameraActivity.class).putExtra(CreativeCameraActivity.OPEN_NOW,true),PICK_CAMERA);});});
        save.setOnClickListener(v->saveDraft());
        save.setEnabled(loaded);
        addAudio.setOnClickListener(v->{if(!busy&&assetsReady)pick(PICK_AUDIO);});
        addVideo.setOnClickListener(v->{if(!busy&&assetsReady)pick(PICK_VIDEO);});
        extractVideo.setOnClickListener(v->{CreativeAssetStore.Asset a=selected();if(!busy&&assetsReady&&a!=null&&a.kind==CreativeAssetStore.Kind.VIDEO)chooseVideoFrame(a);});
        aiCombined.setOnClickListener(v->chooseCombined());
        aiCreate.setOnClickListener(v->chooseAiInput());
        aiDraw.setOnClickListener(v->chooseAiDrawing());
        aiMulti.setOnClickListener(v->chooseMultiDrawing());
        aiEdit.setOnClickListener(v->chooseAiEdit());
        aiCutout.setOnClickListener(v->chooseCutout());
        makePack.setOnClickListener(v->{if(!busy&&assetsReady&&!openingPack){stopAudio();CreativeAssetStore.Asset asset=selected();Intent intent=new Intent(this,CreativeStaticPackActivity.class).putExtra(CreativeStaticPackActivity.DRAFT,draft.getText().toString());if(still(asset))intent.putExtra(CreativeStaticPackActivity.ASSET_NAME,asset.name());openingPack=true;updateControls();startActivityForResult(intent,PICK_PACK);}});
        dictate.setOnClickListener(v->{if(!busy&&assetsReady&&!openingDictation){stopAudio();openingDictation=true;updateControls();startActivityForResult(new Intent(this,CreativeDictationActivity.class).putExtra(CreativeDictationActivity.INITIAL_TEXT,ocr.getText().toString()),PICK_DICTATION);}});
        recordVoice.setOnClickListener(v->{if(!busy&&assetsReady&&!openingVoice){stopAudio();openingVoice=true;updateControls();startActivityForResult(new Intent(this,CreativeRecordActivity.class),PICK_VOICE);}});
        newInk.setOnClickListener(v->{if(!busy&&assetsReady)openInk(null);});
        editInk.setOnClickListener(v->{CreativeAssetStore.Asset a=selected();if(!busy&&assetsReady&&a!=null&&a.kind==CreativeAssetStore.Kind.INK)openInk(a);});
        preview.setOnClickListener(v->{if(playing!=null){stopAudio();status.setText("已停止原音預覽");return;}CreativeAssetStore.Asset a=selected();if(a!=null&&!busy)preview(a);});
        recognizeExisting.setOnClickListener(v->{CreativeAssetStore.Asset a=selected();if(still(a)&&!busy)confirmOcr(()->recognize(a));});
        remove.setOnClickListener(v->{CreativeAssetStore.Asset a=selected();if(a!=null&&!busy)new AlertDialog.Builder(this).setMessage("只移除這份本機案件副本，原始檔案及其他素材不變。")
            .setNegativeButton("取消",null).setPositiveButton("移除",(d,w)->remove(a)).show();});
        assetPicker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(android.widget.AdapterView<?> p,android.view.View v,int position,long id){updateControls();}
            public void onNothingSelected(android.widget.AdapterView<?> p){updateControls();}
        });
        setBusy(true);
        worker.execute(()->refreshAssets(null,"本機案件素材已載入"));
    }
    private TextView label(String text,int size){TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(TEXT);t.setPadding(0,12,0,12);return t;}
    private EditText editor(String hint){EditText t=new EditText(this);t.setTextSize(22);t.setTextColor(TEXT);t.setHintTextColor(0xffc4b5aa);t.setHint(hint);t.setMinLines(4);t.setFilters(new android.text.InputFilter[]{(source,start,end,dest,dstart,dend)->{
        if(dest.length()-(dend-dstart)+(end-start)>CreativeTextDraft.LIMIT){
            if(status!=null)status.setText("超過 12,000 字元，本次新增內容未加入，既有文字保留。");
            return dest.subSequence(dstart,dend);
        }
        return null;
    }});t.setGravity(android.view.Gravity.TOP);t.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);return t;}
    private Button button(String text){Button b=new Button(this);b.setText(text);b.setTextSize(24);b.setTextColor(TEXT);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff513044));b.setMinHeight((int)(64*getResources().getDisplayMetrics().density));return b;}
    private void chooseCombined(){
        if(busy||!resumed||!assetsReady||openingPack||openingDocument)return;
        final String brief=draft.getText().toString();final CreativeAssetStore.Asset chosen=selected(),visual=still(chosen)?chosen:null;
        boolean words=!brief.trim().isEmpty(),multiple=visualSources().size()>=CreativeAiReferenceBoard.MIN;
        if(brief.length()>Math.min(CreativeAiCaptionPolicy.BRIEF_LIMIT,CreativeAiDrawingPlan.MAX_BRIEF)||(!words&&visual==null&&!multiple)){
            status.setText("請準備1,200字元內的構想或圖片／筆跡；原稿保留");return;
        }
        if(chosen!=null&&chosen.kind==CreativeAssetStore.Kind.VIDEO&&!multiple&&!words){status.setText("影片請先擷取畫格；不會自動擅取影片。");return;}
        final String consent="僅用您同意的構想及參考素材，由 Gemini Nano 生成8句文案及透明幾何插畫；預設共用一張插畫，也可選8張各自構圖。不是寫實生圖。不讀其它圖片、原音、影片、販售ZIP或帳密。兩項均完成才顯示核對；採用才保存，不自動送審。";
        if(!multiple){
            CheckBox series=seriesChoice();
            AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("AI 一鍵創作8張貼圖").setMessage(consent).setView(series).setNegativeButton("取消",null);
            if(visual!=null&&words)dialog.setNeutralButton("同意只用文字",(d,w)->generateCombined(brief,null,series.isChecked()));
            if(visual!=null)dialog.setPositiveButton("同意文字／圖片",(d,w)->generateCombined(brief,visual,series.isChecked()));
            else dialog.setPositiveButton("同意本機創作",(d,w)->generateCombined(brief,null,series.isChecked()));
            aiDialog=dialog.create();aiDialog.show();return;
        }
        List<String> labels=new ArrayList<>();List<CreativeAssetStore.Asset> inputs=new ArrayList<>();
        if(words){labels.add("使用文字構想");inputs.add(null);}
        if(visual!=null){labels.add("使用目前圖片／筆跡與構想");inputs.add(visual);}
        labels.add("選取2至4張參考素材（先預覽）");
        aiDialog=new AlertDialog.Builder(this).setTitle("AI 一鍵創作8張貼圖")
            .setItems(labels.toArray(new String[0]),(d,i)->{
                if(closed||busy||!resumed||openingPack||openingDocument)return;
                if(i>=0&&i<labels.size()){
                    if(i==labels.size()-1){chooseMultiDrawing(true);return;}
                    final CreativeAssetStore.Asset approved=inputs.get(i);
                    CheckBox series=seriesChoice();
                    aiDialog=new AlertDialog.Builder(this).setTitle("同意本機 AI 創作").setMessage(consent).setView(series)
                        .setNegativeButton("取消",null).setPositiveButton("同意並創作",(confirm,w)->generateCombined(brief,approved,series.isChecked())).create();aiDialog.show();
                }
            }).setNegativeButton("取消",null).create();aiDialog.show();
    }
    private CheckBox seriesChoice(){
        CheckBox box=new CheckBox(this);box.setTextSize(20);boolean room=assets.size()<=CreativeAssetStore.COUNT_LIMIT-CreativeAiSeries.COUNT;
        box.setText(room?"8張各有不同AI插畫（較慢）":"8張不同插畫需要8個素材空位；保留原素材，目前可用共用插畫");
        box.setEnabled(room);return box;
    }
    private void generateCombined(String brief,CreativeAssetStore.Asset visual,boolean series){
        if(busy||!resumed||openingPack)return;stopAudio();setBusy(true);status.setText("正由本機 AI 生成文案及插畫；兩項均成功才預覽…");
        worker.execute(()->{
            Bitmap reference=null,drawing=null;
            try{
                if(visual!=null){
                    try(FileInputStream in=assetStore.openVerified(visual)){reference=visualBitmap(visual,in);}
                    int high=Math.max(reference.getWidth(),reference.getHeight());
                    if(high>768){Bitmap resized=Bitmap.createScaledBitmap(reference,Math.max(1,reference.getWidth()*768/high),Math.max(1,reference.getHeight()*768/high),true);if(resized!=reference)reference.recycle();reference=resized;}
                }
                String captions=CreativeAiNano.generate(brief,reference);
                if(series){generateSeriesPreview(brief,captions,reference,0);return;}
                drawing=CreativeAiDrawingRenderer.render(CreativeAiNano.draw(brief,reference));
                byte[] png=CreativeAiDrawingRenderer.png(drawing);Bitmap image=drawing;drawing=null;
                runOnUiThread(()->{if(closed||!resumed){image.recycle();if(!closed)complete("離開創作預覽；未保存新草稿");return;}
                    complete("已生成文案和插畫；請一次核對採用");reviewCombined(captions,image,png);});
            }catch(CreativeAiNano.NotReady missing){runOnUiThread(()->{if(!closed){complete(aiStateText(missing.state));if(resumed&&missing.state==CreativeAiNano.State.DOWNLOADABLE)offerAiDownload();}});}
            catch(Exception|LinkageError failure){runOnUiThread(()->{if(!closed)complete("兩項AI結果未全部通過；未產生假文案或假圖，未保存新草稿，原資料保留");});}
            finally{if(reference!=null)reference.recycle();if(drawing!=null)drawing.recycle();}
        });
    }
    private void reviewCombined(String text,Bitmap bitmap,byte[] png){
        ScrollView scroll=new ScrollView(this);LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);scroll.addView(panel);
        ImageView image=new ImageView(this);image.setImageBitmap(bitmap);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setBackgroundColor(0xffdddddd);
        panel.addView(image,new LinearLayout.LayoutParams(-1,(int)(220*getResources().getDisplayMetrics().density)));
        TextView captions=new TextView(this);captions.setTextSize(22);captions.setText(text);panel.addView(captions);
        TextView note=new TextView(this);note.setTextSize(18);note.setText("同一插畫搭配以上8句不同文案。採用即保存獨立 AI 素材、草稿並製作8張供預覽；原稿保留，須如實申報AI使用，沒有自動上傳或送審。");panel.addView(note);
        aiDialog=new AlertDialog.Builder(this).setTitle("一次核對文案與插畫").setView(scroll)
            .setNegativeButton("不採用",null).setPositiveButton("採用並製作8張",(d,w)->adoptCombined(text,png)).create();
        aiDialog.setOnDismissListener(d->{image.setImageDrawable(null);bitmap.recycle();});aiDialog.show();
    }
    private void generateSeriesPreview(String brief,String captions,Bitmap reference,int boardCount)throws Exception{
        List<Bitmap> images=new ArrayList<>();List<byte[]> pngs=new ArrayList<>();boolean delivered=false;
        try{
            for(List<CreativeAiDrawingPlan.Shape> plan:CreativeAiNano.drawSeries(brief,captions,reference,boardCount)){
                Bitmap image=CreativeAiDrawingRenderer.render(plan);images.add(image);pngs.add(CreativeAiDrawingRenderer.png(image));
            }
            CreativeAiCombinedDraft.validateSeries(pngs);
            runOnUiThread(()->{
                if(closed||!resumed){for(Bitmap image:images)image.recycle();if(!closed)complete("已離開系列預覽，沒有保存新草稿");return;}
                complete("8張不同AI插畫與文案已通過核對；請一次採用");reviewSeries(captions,images,pngs);
            });delivered=true;
        }finally{if(!delivered)for(Bitmap image:images)image.recycle();}
    }
    private void reviewSeries(String captions,List<Bitmap> images,List<byte[]> pngs){
        ScrollView scroll=new ScrollView(this);LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);scroll.addView(panel);
        List<String> labels=CreativeStaticPack.captions(captions);List<ImageView> views=new ArrayList<>();
        TextView note=new TextView(this);note.setTextSize(18);note.setText("逐張核對8幅原創透明幾何插畫及文案。採用才保存獨立素材和草稿，接續產生實際8張貼圖；不自動上傳或送審。");panel.addView(note);
        for(int i=0;i<images.size();i++){
            TextView label=new TextView(this);label.setTextSize(22);label.setText(labels.get(i));panel.addView(label);
            ImageView view=new ImageView(this);view.setImageBitmap(images.get(i));view.setScaleType(ImageView.ScaleType.FIT_CENTER);view.setBackgroundColor(0xffdddddd);
            panel.addView(view,new LinearLayout.LayoutParams(-1,(int)(180*getResources().getDisplayMetrics().density)));views.add(view);
        }
        aiDialog=new AlertDialog.Builder(this).setTitle("一次核對8張不同插畫").setView(scroll)
            .setNegativeButton("不採用",null).setPositiveButton("採用並製作8張",(d,w)->adoptCombined(captions,pngs)).create();
        aiDialog.setOnDismissListener(d->{for(ImageView view:views)view.setImageDrawable(null);for(Bitmap image:images)image.recycle();});aiDialog.show();
    }
    private void adoptCombined(String text,byte[] png){adoptCombined(text,Collections.singletonList(png));}
    private void adoptCombined(String text,List<byte[]> pngs){
        if(busy||!resumed||openingPack)return;
        setBusy(true);status.setText("保存獨立 AI 素材與8句草稿…");
        worker.execute(()->{
            try{
                CreativeStaticDraftStore draftStore=new CreativeStaticDraftStore(new File(getNoBackupFilesDir(),"creative-static-drafts-v1"));
                String id=UUID.randomUUID().toString();long now=System.currentTimeMillis();
                CreativeStaticDraftCodec.Snapshot saved=pngs.size()==1
                    ?CreativeAiCombinedDraft.adopt(assetStore,draftStore,provenance,id,text,pngs.get(0),now)
                    :CreativeAiCombinedDraft.adoptSeries(assetStore,draftStore,provenance,id,text,pngs,now);
                CreativeAssetStore.Asset image=null;
                for(CreativeAssetStore.Asset a:assetStore.list())if(a.name().equals(saved.source)){image=a;break;}
                refreshAssets(image,"AI 組合草稿已保存；接續產生8張預覽");
                runOnUiThread(()->{
                    if(closed||!resumed||busy||openingPack)return;
                    Intent intent=new Intent(this,CreativeStaticPackActivity.class).putExtra(CreativeStaticPackActivity.DRAFT,saved.text)
                        .putExtra(CreativeStaticPackActivity.ASSET_NAME,saved.source).putExtra(CreativeStaticPackActivity.AI_DRAFT_ID,saved.id)
                        .putExtra(CreativeStaticPackActivity.AUTO_PREVIEW,true);
                    openingPack=true;updateControls();
                    try{startActivityForResult(intent,PICK_PACK);}catch(RuntimeException unavailable){openingPack=false;updateControls();status.setText("草稿已保存；請由製作貼圖的已存草稿續接預覽");}
                });
            }catch(Exception failure){refreshAssets(null,"組合草稿未完整保存；原資料保留，已保存的獨立AI圖仍可使用");}
        });
    }
    private void chooseAiInput(){
        if(busy||!assetsReady||!resumed)return;
        final String brief=draft.getText().toString();
        final CreativeAssetStore.Asset chosen=selected();
        final CreativeAssetStore.Asset visual=still(chosen)?chosen:null;
        if(brief.length()>CreativeAiCaptionPolicy.BRIEF_LIMIT|| (brief.trim().isEmpty()&&visual==null)){
            status.setText("請先準備 1,200 字元以內的構想或選取圖片；原草稿保留");return;
        }
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("本機 Gemini Nano AI 創作")
            .setMessage("僅使用目前創作草稿"+(visual!=null?"；可同意包含目前選取的一張圖片／筆跡":"")+"。不使用原音、其他圖片、私密販售 ZIP 或登入資料。AI 只生成8句文案，不繪製新圖，不會自動送審。")
            .setNegativeButton("取消",null);
        if(visual!=null&&!brief.trim().isEmpty())dialog.setNeutralButton("只用文字",(d,w)->generateAi(brief,null));
        if(visual!=null)dialog.setPositiveButton("使用文字／圖片",(d,w)->generateAi(brief,visual));
        else if(!brief.trim().isEmpty())dialog.setPositiveButton("確認生成",(d,w)->generateAi(brief,null));
        aiDialog=dialog.create();aiDialog.show();
    }
    private void generateAi(String brief,CreativeAssetStore.Asset visual){
        if(busy||!resumed)return;stopAudio();setBusy(true);status.setText("核對本機 AI 模型並生成文案…");
        worker.execute(()->{
            Bitmap bitmap=null;
            try{
                if(visual!=null){
                    try(FileInputStream in=assetStore.openVerified(visual)){bitmap=visualBitmap(visual,in);}
                    int high=Math.max(bitmap.getWidth(),bitmap.getHeight());
                    if(high>768){Bitmap resized=Bitmap.createScaledBitmap(bitmap,Math.max(1,bitmap.getWidth()*768/high),Math.max(1,bitmap.getHeight()*768/high),true);if(resized!=bitmap)bitmap.recycle();bitmap=resized;}
                }
                String result=CreativeAiNano.generate(brief,bitmap);
                runOnUiThread(()->{if(!closed){complete("已取得本機 AI 文案，請核對後使用");if(resumed)reviewAi(result,visual);}});
            }catch(CreativeAiNano.NotReady missing){runOnUiThread(()->{if(!closed){complete(aiStateText(missing.state));if(resumed&&missing.state==CreativeAiNano.State.DOWNLOADABLE)offerAiDownload();}});}
            catch(Exception|LinkageError failure){runOnUiThread(()->{if(!closed)complete("本機 AI 未取得符合規格的8句結果；沒有替代假文案，原資料保留");});}
            finally{if(bitmap!=null)bitmap.recycle();}
        });
    }
    static String aiStateText(CreativeAiNano.State state){
        switch(state){
            case READY:return "本機 AI 已就緒；可按 AI 創作";
            case DOWNLOADABLE:return "本機 AI 模型尚未下載；須本人確認才開始下載";
            case DOWNLOADING:return "本機 AI 模型下載中，稍後再試";
            default:return "此裝置目前不支援 Gemini Nano；既有創作功能仍可用";
        }
    }
    private void offerAiDownload(){
        aiDialog=new AlertDialog.Builder(this).setTitle("下載本機 AI 模型")
            .setMessage("系統模型下載可能占用較多儲存空間及網路流量。請在 Wi-Fi 和電量足夠時自行確認。下載不會傳送創作內容。")
            .setNegativeButton("暫不下載",null).setPositiveButton("確認下載",(d,w)->{
                if(busy||!resumed)return;setBusy(true);status.setText("正在確認／下載本機 AI 模型…");
                worker.execute(()->{
                    try{CreativeAiNano.State state=CreativeAiNano.downloadWithConsent();runOnUiThread(()->{if(!closed)complete(aiStateText(state));});}
                    catch(Exception|LinkageError error){runOnUiThread(()->{if(!closed)complete("模型下載未完成或暫時不可用；原素材保留，未自動重試");});}
                });
            }).create();aiDialog.show();
    }
    private void reviewAi(String result,CreativeAssetStore.Asset visual){
        aiDialog=new AlertDialog.Builder(this).setTitle("AI 生成文案（8句）")
            .setMessage(result+"\n\n請確認文案和使用權利。若採用此文案，官方商品資料須如實申報使用 AI；原創作草稿不變。")
            .setNegativeButton("不使用",null).setPositiveButton("採用並製作貼圖",(d,w)->{
                if(busy||!resumed||openingPack)return;
                String id=UUID.randomUUID().toString();
                try{provenance.markDraft(id);}catch(IOException|RuntimeException error){status.setText("AI 來源無法保存，未建立貼圖草稿");return;}
                Intent intent=new Intent(this,CreativeStaticPackActivity.class).putExtra(CreativeStaticPackActivity.DRAFT,result).putExtra(CreativeStaticPackActivity.AI_DRAFT_ID,id);
                if(visual!=null)intent.putExtra(CreativeStaticPackActivity.ASSET_NAME,visual.name());
                openingPack=true;updateControls();startActivityForResult(intent,PICK_PACK);
            }).create();aiDialog.show();
    }
    private void chooseAiDrawing(){
        if(busy||!resumed||!assetsReady)return;
        final String brief=draft.getText().toString();
        final CreativeAssetStore.Asset chosen=selected(),visual=still(chosen)?chosen:null;
        if(brief.length()>CreativeAiDrawingPlan.MAX_BRIEF||(brief.trim().isEmpty()&&visual==null)){
            status.setText("請準備1,200字元內的構想或選取參考圖片");return;
        }
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("AI 自主繪圖｜簡約插畫")
            .setMessage("本機 Gemini Nano 自主決定圖形、構圖與顏色，再繪製透明 PNG；不是寫實生圖。只使用目前文字及您明示選擇的一張參考圖，不讀販售 ZIP 或音檔。")
            .setNegativeButton("取消",null);
        if(visual!=null&&!brief.trim().isEmpty())dialog.setNeutralButton("只用文字",(d,w)->generateDrawing(brief,null));
        if(visual!=null)dialog.setPositiveButton("使用文字／圖片",(d,w)->generateDrawing(brief,visual));
        else dialog.setPositiveButton("確認繪圖",(d,w)->generateDrawing(brief,null));
        aiDialog=dialog.create();aiDialog.show();
    }
    private void generateDrawing(String brief,CreativeAssetStore.Asset visual){
        if(busy||!resumed)return;stopAudio();setBusy(true);status.setText("本機 AI 正在構圖與繪畫…");
        worker.execute(()->{
            Bitmap reference=null,drawing=null;
            try{
                if(visual!=null){
                    try(FileInputStream in=assetStore.openVerified(visual)){reference=visualBitmap(visual,in);}
                    int high=Math.max(reference.getWidth(),reference.getHeight());
                    if(high>768){Bitmap resized=Bitmap.createScaledBitmap(reference,Math.max(1,reference.getWidth()*768/high),Math.max(1,reference.getHeight()*768/high),true);if(resized!=reference)reference.recycle();reference=resized;}
                }
                drawing=CreativeAiDrawingRenderer.render(CreativeAiNano.draw(brief,reference));
                byte[] png=CreativeAiDrawingRenderer.png(drawing);Bitmap preview=drawing;drawing=null;
                runOnUiThread(()->{if(closed||!resumed){preview.recycle();if(!closed)complete("離開預覽，AI 圖片未保存");return;}complete("AI 插畫已繪製，請核對後保存");reviewDrawing(preview,png);});
            }catch(CreativeAiNano.NotReady missing){runOnUiThread(()->{if(!closed){complete(aiStateText(missing.state));if(resumed&&missing.state==CreativeAiNano.State.DOWNLOADABLE)offerAiDownload();}});}
            catch(Exception|LinkageError failure){runOnUiThread(()->{if(!closed)complete("未取得有效 AI 插畫；無固定模板替代，原始資料保留");});}
            finally{if(reference!=null)reference.recycle();if(drawing!=null)drawing.recycle();}
        });
    }
    private List<CreativeAssetStore.Asset> visualSources(){
        List<CreativeAssetStore.Asset> result=new ArrayList<>();for(CreativeAssetStore.Asset a:assets)if(still(a))result.add(a);
        return result;
    }
    private void chooseMultiDrawing(){chooseMultiDrawing(false);}
    private void chooseMultiDrawing(boolean combined){
        if(busy||!resumed||!assetsReady||openingPack||openingDocument)return;
        final String brief=draft.getText().toString();
        int limit=combined?Math.min(CreativeAiCaptionPolicy.BRIEF_LIMIT,CreativeAiDrawingPlan.MAX_BRIEF):CreativeAiDrawingPlan.MAX_BRIEF;
        if(brief.length()>limit){status.setText("請將本次構想整理至1,200字元內；原稿不截斷");return;}
        final List<CreativeAssetStore.Asset> options=visualSources();
        if(options.size()<CreativeAiReferenceBoard.MIN){status.setText("請先加入至少2張圖片／筆跡");return;}
        String[] labels=new String[options.size()];final boolean[] checked=new boolean[options.size()];
        for(int i=0;i<options.size();i++){CreativeAssetStore.Asset a=options.get(i);
            labels[i]=(a.kind==CreativeAssetStore.Kind.INK?"筆跡":"圖片")+"｜"+a.digest.substring(0,8);}
        aiDialog=new AlertDialog.Builder(this).setTitle("選取2至4張參考素材").setMultiChoiceItems(labels,checked,(d,i,ticked)->checked[i]=ticked)
            .setNegativeButton("取消",null).setPositiveButton("預覽參考板",null).create();
        aiDialog.show();
        aiDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            List<CreativeAssetStore.Asset> chosen=new ArrayList<>();for(int i=0;i<checked.length;i++)if(checked[i])chosen.add(options.get(i));
            try{CreativeAiReferenceBoard.checked(chosen);}catch(IllegalArgumentException error){status.setText("請選取2至4張不同的圖片／筆跡");Toast.makeText(this,"請選取2至4張素材",Toast.LENGTH_LONG).show();return;}
            aiDialog.dismiss();prepareMultiBoard(brief,chosen,combined);
        });
    }
    private void prepareMultiBoard(String brief,List<CreativeAssetStore.Asset> chosen,boolean combined){
        if(busy||!resumed)return;stopAudio();setBusy(true);status.setText("逐張核對原圖並建立私密參考板…");
        worker.execute(()->{
            try{
                Bitmap board=CreativeAiReferenceBoard.build(assetStore,chosen);
                runOnUiThread(()->{if(closed||!resumed){board.recycle();if(!closed)complete("已取消參考板，素材保留");return;}
                    complete("請核對本次 AI 參考素材");reviewMultiBoard(brief,board,chosen.size(),combined);});
            }catch(IOException|RuntimeException failure){runOnUiThread(()->{if(!closed)complete("有素材缺失、損壞或無法解碼；未呼叫 AI，既有素材保留");});}
        });
    }
    private void reviewMultiBoard(String brief,Bitmap board,int count,boolean combined){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        ImageView image=new ImageView(this);image.setImageBitmap(board);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription("即將送入本機 AI 的確切參考板");
        panel.addView(image,new LinearLayout.LayoutParams(-1,(int)(300*getResources().getDisplayMetrics().density)));
        TextView explanation=new TextView(this);explanation.setTextSize(18);
        explanation.setText("只將以上 "+count+" 張圖片／筆跡的參考板及本次文字構想交給本機 Gemini Nano；不讀取其它圖片、影片、原音或販售ZIP。生成的是幾何插畫，不是寫實擴散圖像。參考板不另存。"+(combined?" 同一確認參考板用於8句文案及幾何插畫；可選共用插畫或8張不同插畫。全部成功才供採用。":""));panel.addView(explanation);
        TextView request=new TextView(this);request.setTextSize(18);request.setText(brief.isEmpty()?"構想：未額外輸入文字":"本次構想：\n"+brief);panel.addView(request);
        CheckBox series=seriesChoice();if(combined)panel.addView(series);
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);
        final boolean[] transferred={false};
        aiDialog=new AlertDialog.Builder(this).setTitle(combined?"核對一鍵創作參考板":"核對多圖構圖參考板").setView(scroll).setNegativeButton("取消",null)
            .setPositiveButton(combined?"同意本機 AI 一鍵創作":"同意本機 AI 繪圖",(d,w)->{
                if(busy||!resumed||closed)return;
                image.setImageDrawable(null);transferred[0]=true;
                if(combined)generateCombinedBoard(brief,board,count,series.isChecked());else generateMultiDrawing(brief,board,count);
            }).create();
        aiDialog.setOnDismissListener(d->{image.setImageDrawable(null);if(!transferred[0])board.recycle();});aiDialog.show();
    }
    private void generateCombinedBoard(String brief,Bitmap board,int count,boolean series){
        if(busy||closed||!resumed||openingPack||openingDocument){board.recycle();return;}
        stopAudio();setBusy(true);status.setText("本機 AI 綜合已確認的參考板創作文案與插畫…");
        worker.execute(()->{
            Bitmap drawing=null;
            try{
                String captions=CreativeAiNano.generateMulti(brief,board,count);
                if(series){generateSeriesPreview(brief,captions,board,count);return;}
                drawing=CreativeAiDrawingRenderer.render(CreativeAiNano.drawMulti(brief,board,count));
                byte[] png=CreativeAiDrawingRenderer.png(drawing);Bitmap image=drawing;drawing=null;
                runOnUiThread(()->{if(closed||!resumed){image.recycle();if(!closed)complete("離開創作預覽；未保存新草稿");return;}
                    complete("多圖文案及插畫均已生成；請一次核對採用");reviewCombined(captions,image,png);});
            }catch(CreativeAiNano.NotReady missing){runOnUiThread(()->{if(!closed){complete(aiStateText(missing.state));if(resumed&&missing.state==CreativeAiNano.State.DOWNLOADABLE)offerAiDownload();}});}
            catch(Exception|LinkageError failure){runOnUiThread(()->{if(!closed)complete("兩項AI結果未全部通過；未保存新草稿，不使用假文案、假圖或模板替代");});}
            finally{board.recycle();if(drawing!=null)drawing.recycle();}
        });
    }
    private void generateMultiDrawing(String brief,Bitmap board,int count){
        stopAudio();setBusy(true);status.setText("本機 AI 綜合已確認的參考素材構圖…");
        worker.execute(()->{
            Bitmap drawing=null;
            try{
                drawing=CreativeAiDrawingRenderer.render(CreativeAiNano.drawMulti(brief,board,count));
                byte[] png=CreativeAiDrawingRenderer.png(drawing);Bitmap preview=drawing;drawing=null;
                runOnUiThread(()->{if(closed||!resumed){preview.recycle();if(!closed)complete("離開預覽，AI 圖片未保存");return;}
                    complete("AI 多圖插畫已繪製，請核對後保存");reviewImage(preview,png,"AI 多圖插畫預覽","本次參考："+count+" 張已確認的原始素材。");});
            }catch(CreativeAiNano.NotReady missing){runOnUiThread(()->{if(!closed){complete(aiStateText(missing.state));if(resumed&&missing.state==CreativeAiNano.State.DOWNLOADABLE)offerAiDownload();}});}
            catch(Exception|LinkageError failure){runOnUiThread(()->{if(!closed)complete("未取得有效 AI 多圖插畫；沒有假結果或模板替代，原始素材保留");});}
            finally{board.recycle();if(drawing!=null)drawing.recycle();}
        });
    }
    private void chooseAiEdit(){
        if(busy||!resumed||!assetsReady)return;
        final CreativeAssetStore.Asset source=selected();if(!still(source))return;
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(16*getResources().getDisplayMetrics().density);panel.setPadding(pad,pad,pad,pad);
        TextView note=label("AI 以您選取的一張圖片／筆跡及本次文字構想規劃裁切、旋轉、飽和度與對比。保留原始素材。不生成新人物或背景、不讀取其他素材／販售 ZIP。",18);panel.addView(note);
        EditText brief=editor("例如：取中央主體、轉正、柔和配色");brief.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(CreativeAiImageEdit.MAX_BRIEF)});panel.addView(brief);
        aiDialog=new AlertDialog.Builder(this).setTitle("AI 圖片再創作").setView(panel).setNegativeButton("取消",null)
            .setPositiveButton("同意以本張圖片生成編修方案",null).create();aiDialog.show();
        aiDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String request=brief.getText().toString();if(request.trim().isEmpty()){brief.setError("請輸入編修構想");return;}
            aiDialog.dismiss();generateEdit(source,request);
        });
    }
    private void generateEdit(CreativeAssetStore.Asset asset,String brief){
        if(busy||!resumed||!still(asset))return;stopAudio();setBusy(true);status.setText("核對原圖並由本機 AI 規劃編修…");
        worker.execute(()->{
            Bitmap source=null,reference=null,result=null;
            try{
                try(FileInputStream in=assetStore.openVerified(asset)){source=visualBitmap(asset,in);}
                reference=source;int high=Math.max(source.getWidth(),source.getHeight());
                if(high>768)reference=Bitmap.createScaledBitmap(source,Math.max(1,source.getWidth()*768/high),Math.max(1,source.getHeight()*768/high),true);
                CreativeAiImageEdit plan=CreativeAiNano.edit(brief,reference);
                result=plan.render(source);byte[] png=CreativeAiDrawingRenderer.png(result);Bitmap preview=result;result=null;
                runOnUiThread(()->{if(closed||!resumed){preview.recycle();if(!closed)complete("離開預覽，編修圖未保存");return;}
                    complete("AI 編修已完成，請核對後保存");reviewImage(preview,png,"AI 圖片編修預覽",plan.describe());});
            }catch(CreativeAiNano.NotReady missing){runOnUiThread(()->{if(!closed){complete(aiStateText(missing.state));if(resumed&&missing.state==CreativeAiNano.State.DOWNLOADABLE)offerAiDownload();}});}
            catch(Exception|LinkageError failure){runOnUiThread(()->{if(!closed)complete("未取得有效 AI 編修方案或圖像；沒有替代假結果，原始素材保留");});}
            finally{if(reference!=null&&reference!=source)reference.recycle();if(source!=null)source.recycle();if(result!=null)result.recycle();}
        });
    }
    private void chooseCutout(){
        if(busy||!resumed||!assetsReady)return;
        CreativeAssetStore.Asset asset=selected();if(!still(asset))return;
        aiDialog=new AlertDialog.Builder(this).setTitle("本機 AI 主體去背")
            .setMessage("只使用目前選取的一張圖片或筆跡，由 Google ML Kit 本機主體分割模型推論，保留主體及原始色彩、移除背景。需要可用的 Google Play 服務模型，沒有模型時不會自動下載、不會假造結果。原稿及販售 ZIP 不變。")
            .setNegativeButton("取消",null).setPositiveButton("同意本機去背",(d,w)->runCutout(asset)).create();aiDialog.show();
    }
    private void runCutout(CreativeAssetStore.Asset asset){
        if(busy||!resumed||!still(asset))return;stopAudio();setBusy(true);status.setText("核對素材及本機去背模型…");
        worker.execute(()->{
            Bitmap source=null,reference=null,result=null;
            try{
                try(FileInputStream in=assetStore.openVerified(asset)){source=visualBitmap(asset,in);}
                reference=source;int high=Math.max(source.getWidth(),source.getHeight());
                if(high>CreativeSubjectCutout.SIDE)reference=Bitmap.createScaledBitmap(source,Math.max(1,source.getWidth()*CreativeSubjectCutout.SIDE/high),Math.max(1,source.getHeight()*CreativeSubjectCutout.SIDE/high),true);
                result=CreativeSubjectCutout.run(getApplicationContext(),reference);
                byte[] png=CreativeAiDrawingRenderer.png(result);Bitmap preview=result;result=null;
                runOnUiThread(()->{if(closed||!resumed){preview.recycle();if(!closed)complete("離開去背預覽，沒有保存新圖");return;}
                    complete("本機 AI 去背完成，請核對後保存");reviewImage(preview,png,"AI 主體去背預覽","原圖保留。請確認主體邊緣、背景透明及內容完整；不自動送審。");});
            }catch(CreativeSubjectCutout.ModelMissing missing){runOnUiThread(()->{if(!closed){complete("本機去背模型尚未準備；原素材保留");if(resumed)offerCutoutDownload();}});}
            catch(Exception|LinkageError failure){runOnUiThread(()->{if(!closed)complete("去背模型不可用、逾時或未獲有效透明主體；不以假圖替代，原素材保留。");});}
            finally{if(reference!=null&&reference!=source)reference.recycle();if(source!=null)source.recycle();if(result!=null)result.recycle();}
        });
    }
    private void offerCutoutDownload(){
        if(busy||!resumed||closed)return;
        aiDialog=new AlertDialog.Builder(this).setTitle("下載本機去背模型？")
            .setMessage("僅在您同意後，委由 Google Play 服務安裝主體分割模型；可能使用網路及儲存空間。本次不傳入任何圖片，不上傳創作或販售資料。不保證裝置支援。")
            .setNegativeButton("暫不下載",null).setPositiveButton("同意下載模型",(d,w)->{
                if(busy||closed||!resumed)return;setBusy(true);status.setText("正在向 Google Play 服務請求去背模型…");
                worker.execute(()->{
                    String message;
                    try{CreativeSubjectCutout.requestDownload(getApplicationContext());message="已提出模型安裝請求，尚未確認可用；稍後再按AI主體去背檢查。";}
                    catch(Exception|LinkageError failure){message="去背模型請求未完成或裝置不支援；原素材保留。";}
                    String text=message;runOnUiThread(()->{if(!closed)complete(text);});
                });
            }).create();aiDialog.show();
    }
    private void reviewDrawing(Bitmap bitmap,byte[] png){reviewImage(bitmap,png,"AI 原創插畫預覽","");}
    private void reviewImage(Bitmap bitmap,byte[] png,String title,String details){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        ImageView image=new ImageView(this);image.setImageBitmap(bitmap);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setBackgroundColor(0xffdddddd);
        panel.addView(image,new LinearLayout.LayoutParams(-1,(int)(300*getResources().getDisplayMetrics().density)));
        TextView note=new TextView(this);note.setTextSize(18);note.setText((details.isEmpty()?"":details+"\n")+"採用後將另存 PNG 及 AI 來源標記，原始素材不變，商品須如實申報。");panel.addView(note);
        aiDialog=new AlertDialog.Builder(this).setTitle(title).setView(panel)
            .setNegativeButton("不採用",null).setPositiveButton("採用並保存私密素材",(d,w)->saveDrawing(png)).create();
        aiDialog.setOnDismissListener(d->{image.setImageDrawable(null);bitmap.recycle();});aiDialog.show();
    }
    private void saveDrawing(byte[] png){
        if(busy||!resumed)return;setBusy(true);status.setText("保存獨立 PNG 及 AI 來源…");
        worker.execute(()->{
            try{
                byte[] hash=MessageDigest.getInstance("SHA-256").digest(png);StringBuilder hex=new StringBuilder();
                for(byte b:hash)hex.append(String.format(Locale.ROOT,"%02x",b&255));
                String name="image-"+hex+".asset";
                provenance.markAsset(name); // Mark before private image commit; never leave an unmarked AI image.
                CreativeAssetStore.Asset asset=assetStore.importOriginal(CreativeAssetStore.Kind.IMAGE,new ByteArrayInputStream(png),CreativeMedia::validateImage);
                if(!name.equals(asset.name()))throw new IOException("image identity");
                refreshAssets(asset,"AI 圖像已保存，可接續製作貼圖；原資料保留");
            }catch(Exception failure){refreshAssets(null,"AI 圖像保存未完成／容量不足；既有資料保留");}
        });
    }
    private void confirmOcr(Runnable action){
        if(ocr.length()==0){action.run();return;}
        new AlertDialog.Builder(this).setMessage("目前辨識文字尚未加入草稿。只有成功辨識才取代目前結果。")
            .setNegativeButton("取消",null).setPositiveButton("繼續",(d,w)->action.run()).show();
    }
    private void pick(int request){
        stopAudio();
        if(openingDocument)return;
        String mime=request==PICK_IMAGE||request==PICK_BATCH?"image/*":request==PICK_TEXT?"text/plain":request==PICK_VIDEO?"video/*":"audio/*";
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(mime).addCategory(Intent.CATEGORY_OPENABLE);
        if(request==PICK_BATCH)intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        openingDocument=true;updateControls();
        try{startActivityForResult(intent,request);}catch(android.content.ActivityNotFoundException|SecurityException missing){openingDocument=false;updateControls();status.setText("本機素材選擇器無法使用");}
    }
    private void openInk(CreativeAssetStore.Asset asset){
        stopAudio();Intent intent=new Intent(this,CreativeInkActivity.class);
        if(asset!=null)intent.putExtra(CreativeInkActivity.ASSET_NAME,asset.name());
        startActivityForResult(intent,PICK_INK);
    }
    private CreativeAssetStore.Asset selected(){
        int i=assetPicker.getSelectedItemPosition();return i>=0&&i<assets.size()?assets.get(i):null;
    }
    private static boolean still(CreativeAssetStore.Asset a){return a!=null&&(a.kind==CreativeAssetStore.Kind.IMAGE||a.kind==CreativeAssetStore.Kind.INK);}
    private void updateControls(){
        CreativeAssetStore.Asset a=selected();
        choose.setEnabled(!busy&&assetsReady&&!openingDocument);batchImages.setEnabled(!busy&&assetsReady&&!openingDocument);importText.setEnabled(!busy&&assetsReady&&!openingDocument);addAudio.setEnabled(!busy&&assetsReady&&!openingDocument);addVideo.setEnabled(!busy&&assetsReady&&!openingDocument);extractVideo.setEnabled(!busy&&assetsReady&&a!=null&&a.kind==CreativeAssetStore.Kind.VIDEO);newInk.setEnabled(!busy&&assetsReady);recordVoice.setEnabled(!busy&&assetsReady&&!openingVoice);takePhoto.setEnabled(!busy&&assetsReady&&!openingCamera);dictate.setEnabled(!busy&&assetsReady&&!openingDictation);makePack.setEnabled(!busy&&assetsReady&&!openingPack&&(a==null||a.kind!=CreativeAssetStore.Kind.VIDEO));aiCreate.setEnabled(!busy&&assetsReady&&!openingPack&&!openingDocument&&(a==null||a.kind!=CreativeAssetStore.Kind.VIDEO));aiDraw.setEnabled(!busy&&assetsReady&&!openingPack&&!openingDocument&&(a==null||a.kind!=CreativeAssetStore.Kind.VIDEO));
        aiCombined.setEnabled(!busy&&assetsReady&&!openingPack&&!openingDocument);
        aiMulti.setEnabled(!busy&&assetsReady&&!openingPack&&!openingDocument&&visualSources().size()>=CreativeAiReferenceBoard.MIN);
        aiEdit.setEnabled(!busy&&assetsReady&&!openingPack&&!openingDocument&&still(a));
        aiCutout.setEnabled(!busy&&assetsReady&&!openingPack&&!openingDocument&&still(a));
        editInk.setEnabled(!busy&&assetsReady&&a!=null&&a.kind==CreativeAssetStore.Kind.INK);
        merge.setEnabled(!busy);ocr.setEnabled(!busy);
        assetPicker.setEnabled(!busy&&assetsReady&&!assets.isEmpty());
        preview.setEnabled(!busy&&assetsReady&&(a!=null||playing!=null));
        preview.setText(playing!=null?"停止原音預覽":"預覽選取素材");
        recognizeExisting.setEnabled(!busy&&assetsReady&&still(a));
        remove.setEnabled(!busy&&assetsReady&&a!=null);
    }
    private void setBusy(boolean value){busy=value;updateControls();}
    private void complete(String message){setBusy(false);status.setText(message);}
    /** Runs on the worker; no filesystem scan on the UI thread. */
    private void refreshAssets(CreativeAssetStore.Asset select,String message){
        try{
            List<CreativeAssetStore.Asset> fresh=assetStore.list();
            runOnUiThread(()->{
                if(closed)return;
                assets=fresh;assetsReady=true;
                List<String> labels=new ArrayList<>();int img=0,audio=0,ink=0,video=0,index=0,selected=0;
                for(CreativeAssetStore.Asset asset:fresh){
                    String type=asset.kind==CreativeAssetStore.Kind.IMAGE?(provenance.asset(asset.name())?"AI 圖片 ":"圖片 ")+(++img):asset.kind==CreativeAssetStore.Kind.AUDIO?"原音 "+(++audio):asset.kind==CreativeAssetStore.Kind.VIDEO?"影片 "+(++video):"筆跡 "+(++ink);
                    labels.add(type+"｜"+String.format(Locale.TAIWAN,"%.2f MiB",asset.size/(1024.0*1024.0)));
                    if(select!=null&&asset.name().equals(select.name()))selected=index;
                    index++;
                }
                if(labels.isEmpty())labels.add("尚無保存素材");
                ArrayAdapter<String> adapter=new ArrayAdapter<String>(this,android.R.layout.simple_spinner_item,labels){
                    @Override public android.view.View getView(int pos,android.view.View reused,android.view.ViewGroup parent){android.view.View v=super.getView(pos,reused,parent);if(v instanceof TextView){((TextView)v).setTextColor(TEXT);((TextView)v).setTextSize(22);}return v;}
                    @Override public android.view.View getDropDownView(int pos,android.view.View reused,android.view.ViewGroup parent){android.view.View v=super.getDropDownView(pos,reused,parent);if(v instanceof TextView){((TextView)v).setTextColor(TEXT);((TextView)v).setTextSize(22);v.setBackgroundColor(BG);}return v;}
                };
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                assetPicker.setAdapter(adapter);assetPicker.setSelection(selected);
                complete(message+"｜圖片 "+img+"、原音 "+audio+"、筆跡 "+ink+"、影片 "+video+"（最多 12 份）"+(loaded?"":"；原文字草稿無法讀取"));
                if(pendingCameraAsset!=null)consumePendingCamera();else if(pendingVoice!=null)consumePendingVoice();else if(pendingInk!=null)consumePendingInk();else if(pendingBatch!=null)consumePendingBatch();else if(pendingUri!=null)consumePendingImport();
            });
        }catch(IOException|RuntimeException error){runOnUiThread(()->{if(!closed){assetsReady=false;complete("無法讀取案件素材；保留原資料，停止素材操作。");}});}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==PICK_PACK){openingPack=false;updateControls();return;}
        if(request==PICK_DICTATION){
            openingDictation=false;updateControls();
            if(result==RESULT_OK&&data!=null){String base=data.getStringExtra(CreativeDictationActivity.BASE_TEXT),text=data.getStringExtra(CreativeDictationActivity.RESULT_TEXT);
                if(base!=null&&base.equals(ocr.getText().toString())&&text!=null&&!text.trim().isEmpty()&&text.length()<=CreativeTextDraft.LIMIT){ocr.setText(text);status.setText("聽寫文字已加入辨識欄；請核對後合併至草稿");}
                else status.setText("未套用聽寫結果；既有辨識文字保留");
            }return;
        }
        if(request==PICK_CAMERA){
            openingCamera=false;updateControls();
            if(result==RESULT_OK&&data!=null){String name=data.getStringExtra(CreativeCameraActivity.ASSET_NAME);if(name!=null&&name.matches("image-[0-9a-f]{64}\\.asset")){pendingCameraAsset=name;if(!busy)consumePendingCamera();return;}}
            if(!busy){setBusy(true);worker.execute(()->refreshAssets(null,"本機案件素材已載入"));}
            return;
        }
        if(request==PICK_VOICE){
            openingVoice=false;updateControls();
            if(result==RESULT_OK&&data!=null){String name=data.getStringExtra(CreativeRecordActivity.ASSET_NAME);if(name!=null&&name.matches("audio-[0-9a-f]{64}\\.asset")){pendingVoice=name;if(!busy)consumePendingVoice();return;}}
            // A save may have completed during child recreation; always rescan on return.
            if(!busy){setBusy(true);worker.execute(()->refreshAssets(null,"本機案件素材已載入"));}return;
        }
        if(request==PICK_INK){
            if(result==RESULT_OK&&data!=null){String name=data.getStringExtra(CreativeInkActivity.ASSET_NAME);if(name!=null&&name.matches("ink-[0-9a-f]{64}\\.asset")){pendingInk=name;if(!busy)consumePendingInk();}}
            return;
        }
        if(request!=PICK_IMAGE&&request!=PICK_AUDIO&&request!=PICK_BATCH&&request!=PICK_TEXT&&request!=PICK_VIDEO)return;
        openingDocument=false;updateControls();
        if(result!=RESULT_OK||data==null)return;
        if(pendingUri!=null||pendingBatch!=null){status.setText("前一批素材尚未處理；保留原選擇");return;}
        List<Uri> selected;
        try{selected=CreativeSourceSelection.fromResult(data,request==PICK_BATCH?CreativeAssetStore.COUNT_LIMIT:1);}
        catch(IllegalArgumentException invalid){status.setText("選取無效或超過上限；原素材保留");return;}
        if(request==PICK_BATCH){pendingBatch=selected;if(!busy)consumePendingBatch();return;}
        pendingUri=selected.get(0);pendingRequest=request;
        // Activity recreation can deliver a picker result before the initial case scan completes.
        if(!busy)consumePendingImport();
    }
    private void consumePendingCamera(){
        if(pendingCameraAsset==null||busy)return;String name=pendingCameraAsset;pendingCameraAsset=null;
        setBusy(true);status.setText("核對並辨識原始相片…");worker.execute(()->{
            try{CreativeAssetStore.Asset match=null;for(CreativeAssetStore.Asset a:assetStore.list())if(a.kind==CreativeAssetStore.Kind.IMAGE&&a.name().equals(name)){match=a;break;}
                if(match==null){refreshAssets(null,"沒有找到新增相片；既有資料保留");return;}
                recognizeOnWorker(match);
            }catch(IOException|RuntimeException e){refreshAssets(null,"相片清單未能核對；既有資料保留");}
        });
    }
    private void consumePendingVoice(){
        if(pendingVoice==null||busy)return;String name=pendingVoice;pendingVoice=null;
        setBusy(true);worker.execute(()->{
            try{CreativeAssetStore.Asset match=null;for(CreativeAssetStore.Asset a:assetStore.list())if(a.kind==CreativeAssetStore.Kind.AUDIO&&a.name().equals(name)){match=a;break;}
                if(match!=null)try(FileInputStream in=assetStore.openVerified(match)){}
                refreshAssets(match,match!=null?"原音錄音已保存；尚未轉錄":"沒有找到新錄音；既有資料保留");
            }catch(IOException|RuntimeException error){refreshAssets(null,"原音清單未能核對");}
        });
    }
    private void consumePendingInk(){
        if(pendingInk==null||busy)return;String name=pendingInk;pendingInk=null;
        setBusy(true);worker.execute(()->{
            try{CreativeAssetStore.Asset match=null;for(CreativeAssetStore.Asset a:assetStore.list())if(a.kind==CreativeAssetStore.Kind.INK&&a.name().equals(name)){match=a;break;}
                if(match!=null)try(FileInputStream in=assetStore.openVerified(match)){CreativeInkDocument.decode(in);}
                refreshAssets(match,match!=null?"可編輯原始筆跡已保存":"沒有找到新筆跡；既有資料保留");
            }catch(IOException|RuntimeException error){refreshAssets(null,"筆跡清單未能核對");}
        });
    }
    private void consumePendingBatch(){
        if(pendingBatch==null||busy||!assetsReady)return;
        List<Uri> chosen=pendingBatch;pendingBatch=null;
        stopAudio();setBusy(true);status.setText("逐份核對並保存 "+chosen.size()+" 張圖片…");
        worker.execute(()->{
            CreativeSourceSelection.Batch batch=CreativeSourceSelection.importImages(chosen,assetStore,uri->getContentResolver().openInputStream(uri));
            refreshAssets(batch.last,"圖片已核對 "+batch.accepted+"/"+chosen.size()+"（含既有相同副本）；未加入 "+batch.failed+" 張。辨識文字未變更，可選取需要辨識的圖片");
        });
    }
    private void consumePendingImport(){
        if(pendingUri==null||busy)return;
        if(!assetsReady){status.setText("案件暫時無法讀取，原始選取檔未更改。");return;}
        final Uri uri=pendingUri;final int request=pendingRequest;pendingUri=null;pendingRequest=0;
        if(!CreativeSourceSelection.valid(uri)||(request!=PICK_IMAGE&&request!=PICK_AUDIO&&request!=PICK_TEXT&&request!=PICK_VIDEO)){status.setText("無法讀取選定素材");return;}
        if(request==PICK_TEXT){
            final String before=ocr.getText().toString();
            setBusy(true);status.setText("讀取 UTF-8 文字檔…");
            worker.execute(()->{
                try{
                    String imported;
                    try(InputStream in=getContentResolver().openInputStream(uri)){imported=CreativeTextDraft.readImported(in);}
                    String combined=CreativeTextDraft.merge(before,imported);
                    runOnUiThread(()->{if(!closed){
                        if(before.equals(ocr.getText().toString())){ocr.setText(combined);complete("文字檔已加入辨識欄；核對後可合併，原檔及草稿未變更");}
                        else complete("辨識文字已變更；未套用匯入，原文字保留");
                    }});
                }catch(IOException|RuntimeException failure){runOnUiThread(()->{if(!closed)complete("文字檔無法匯入（須 UTF-8 純文字且合計不超過 12,000 字元）；既有文字保留");});}
            });return;
        }
        CreativeAssetStore.Kind kind=request==PICK_IMAGE?CreativeAssetStore.Kind.IMAGE:request==PICK_VIDEO?CreativeAssetStore.Kind.VIDEO:CreativeAssetStore.Kind.AUDIO;
        setBusy(true);status.setText("保存私密原始素材…");
        worker.execute(()->{
            CreativeAssetStore.Asset asset;
            try(InputStream in=getContentResolver().openInputStream(uri)){
                if(in==null)throw new IOException("missing content");
                asset=assetStore.importOriginal(kind,in,kind==CreativeAssetStore.Kind.IMAGE?CreativeMedia::validateImage:kind==CreativeAssetStore.Kind.VIDEO?CreativeVideoFrames::validate:CreativeMedia::validateAudio);
            }catch(IOException|RuntimeException error){refreshAssets(null,"素材未加入，既有副本保留（格式、讀取或容量限制）");return;}
            if(kind==CreativeAssetStore.Kind.IMAGE)recognizeOnWorker(asset);
            else refreshAssets(asset,kind==CreativeAssetStore.Kind.VIDEO?"原始影片已保存；請選擇擷取畫格":"原音已保存；尚未轉錄");
        });
    }
    private void recognize(CreativeAssetStore.Asset asset){
        stopAudio();setBusy(true);status.setText("本機辨識中…");worker.execute(()->recognizeOnWorker(asset));
    }
    private Bitmap visualBitmap(CreativeAssetStore.Asset asset,FileInputStream in) throws IOException {
        if(asset.kind==CreativeAssetStore.Kind.INK)return CreativeInkRenderer.bitmap(CreativeInkDocument.decode(in));
        if(asset.kind==CreativeAssetStore.Kind.IMAGE)return LocalCreativeOcr.decode(in);
        throw new IOException("not visual material");
    }
    private void recognizeOnWorker(CreativeAssetStore.Asset asset){
        try(FileInputStream in=assetStore.openVerified(asset)){
            Bitmap bitmap=visualBitmap(asset,in);
            LocalCreativeOcr.recognize(bitmap).addOnCompleteListener(task->{
                if(closed)return;
                String result=task.isSuccessful()?task.getResult():null;
                boolean valid=result!=null&&!result.trim().isEmpty()&&result.length()<=CreativeTextDraft.LIMIT;
                if(valid)ocr.setText(result);
                // The copy was committed before OCR, so failure cannot erase the source or old text.
                worker.execute(()->refreshAssets(asset,valid?"原始素材已保存，辨識完成；請核對文字":"原始素材已保存；沒有可用辨識文字，舊文字保留"));
            });
        }catch(IOException|RuntimeException error){refreshAssets(asset,"素材辨識未完成；既有素材和文字保留");}
    }
    private void chooseVideoFrame(CreativeAssetStore.Asset asset){
        if(busy||!resumed||asset==null||asset.kind!=CreativeAssetStore.Kind.VIDEO)return;
        new AlertDialog.Builder(this).setTitle("擷取影片素材")
            .setItems(new String[]{"開頭附近畫格","中央附近畫格","尾段附近畫格"},(d,i)->previewVideoFrame(asset,i,true)).setNegativeButton("取消",null).show();
    }
    private void previewVideoFrame(CreativeAssetStore.Asset asset,int position,boolean allowSave){
        if(busy||!resumed)return;stopAudio();setBusy(true);status.setText("核對原始影片並解碼最近畫格…");
        worker.execute(()->{
            try(FileInputStream in=assetStore.openVerified(asset)){
                Bitmap bitmap=CreativeVideoFrames.frame(in,position);byte[] png;
                try{png=allowSave?CreativeVideoFrames.png(bitmap):null;}catch(IOException error){bitmap.recycle();throw error;}
                runOnUiThread(()->{
                    if(closed||!resumed){bitmap.recycle();if(!closed)complete("影片畫格預覽取消");return;}
                    ImageView image=new ImageView(this);image.setImageBitmap(bitmap);image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("影片的最近可解碼畫格").setView(image).setNegativeButton("關閉",null);
                    if(allowSave)dialog.setPositiveButton("採用並保存獨立圖片",(d,w)->saveVideoFrame(png));
                    imageDialog=dialog.create();imageDialog.setOnDismissListener(d->{image.setImageDrawable(null);bitmap.recycle();imageDialog=null;});imageDialog.show();complete("原始影片不變；可核對畫格");
                });
            }catch(IOException|RuntimeException failure){runOnUiThread(()->{if(!closed)complete("影片畫格無法解碼；原始素材不變");});}
        });
    }
    private void saveVideoFrame(byte[] png){
        if(busy||!resumed||png==null)return;setBusy(true);status.setText("保存擷取圖片…");
        worker.execute(()->{
            try{CreativeAssetStore.Asset still=assetStore.importOriginal(CreativeAssetStore.Kind.IMAGE,new ByteArrayInputStream(png),CreativeMedia::validateImage);
                refreshAssets(still,"影片畫格已成獨立圖片，可接續AI／貼圖製作；原始影片保留");
            }catch(IOException|RuntimeException error){refreshAssets(null,"畫格保存未完成／容量不足；原始影片保留");}
        });
    }
    private void preview(CreativeAssetStore.Asset asset){
        if(asset.kind==CreativeAssetStore.Kind.VIDEO){previewVideoFrame(asset,1,false);return;}
        stopAudio();setBusy(true);status.setText("核對私密素材…");
        worker.execute(()->{
            try(FileInputStream in=assetStore.openVerified(asset)){
                if(asset.kind!=CreativeAssetStore.Kind.AUDIO){
                    Bitmap bitmap=visualBitmap(asset,in);
                    runOnUiThread(()->{
                        if(closed||!resumed){bitmap.recycle();if(!closed)complete("預覽已取消");return;}
                        ImageView image=new ImageView(this);image.setImageBitmap(bitmap);image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                        imageDialog=new AlertDialog.Builder(this).setTitle(asset.kind==CreativeAssetStore.Kind.INK?"本機手寫筆跡預覽":"本機圖片預覽").setView(image).setPositiveButton("關閉",null).create();
                        imageDialog.setOnDismissListener(d->{image.setImageDrawable(null);bitmap.recycle();imageDialog=null;});
                        imageDialog.show();complete("素材已核對並預覽");
                    });
                }else{
                    MediaPlayer player=CreativeMedia.prepareAudio(in);
                    runOnUiThread(()->{
                        if(closed||!resumed){player.release();if(!closed)complete("預覽已取消");return;}
                        playing=player;
                        player.setOnCompletionListener(done->{if(playing==done){stopAudio();status.setText("原音播放完成");}});
                        player.setOnErrorListener((error,what,extra)->{if(playing==error){stopAudio();status.setText("原音播放未完成");}return true;});
                        try{player.start();complete("正在本機播放原音");}
                        catch(RuntimeException failure){stopAudio();complete("原音播放未完成");}
                    });
                }
            }catch(IOException|RuntimeException error){runOnUiThread(()->{if(!closed)complete("素材無法核對或預覽；原副本未更改。");});}
        });
    }
    private void remove(CreativeAssetStore.Asset asset){
        stopAudio();setBusy(true);
        worker.execute(()->{
            try{assetStore.remove(asset);refreshAssets(null,"選取的私密副本已移除，原始檔案不變");}
            catch(IOException|RuntimeException error){refreshAssets(asset,"無法移除副本；其他素材保留");}
        });
    }
    private void stopAudio(){
        MediaPlayer player=playing;playing=null;
        if(player!=null)player.release();
        if(preview!=null)updateControls();
    }
    @Override protected void onResume(){super.onResume();resumed=true;}
    @Override protected void onPause(){resumed=false;stopAudio();super.onPause();}
    private void saveDraft(){
        if(!loaded)return;
        FileOutputStream out=null;
        String text=draft.getText().toString();
        try{
            byte[] bytes=CreativeTextDraft.encode(text);
            out=file.startWrite();out.write(bytes);file.finishWrite(out);
            saved=text;status.setText("創作文字已保存於手機私有儲存；未上傳、未送審。");
        }catch(IOException|IllegalArgumentException error){
            if(out!=null)file.failWrite(out);
            status.setText("保存未完成；原草稿及目前文字保留。");
        }
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        // Inputs are bounded before insertion to fit in the saved state.
        if(draft.length()<=CreativeTextDraft.LIMIT)out.putString("draft",draft.getText().toString());
        if(ocr.length()<=CreativeTextDraft.LIMIT)out.putString("ocr",ocr.getText().toString());
        if(pendingUri!=null){out.putString("pendingUri",pendingUri.toString());out.putInt("pendingRequest",pendingRequest);}
        if(pendingBatch!=null){ArrayList<String> docs=new ArrayList<>();for(Uri uri:pendingBatch)docs.add(uri.toString());out.putStringArrayList("pendingBatch",docs);}
        out.putBoolean("openingDocument",openingDocument);
        if(pendingInk!=null)out.putString("pendingInk",pendingInk);
        if(pendingVoice!=null)out.putString("pendingVoice",pendingVoice);out.putBoolean("openingVoice",openingVoice);
        if(pendingCameraAsset!=null)out.putString("pendingCameraAsset",pendingCameraAsset);out.putBoolean("openingCamera",openingCamera);out.putBoolean("openingDictation",openingDictation);out.putBoolean("openingPack",openingPack);
    }
    @Override public void onBackPressed(){
        if(busy){status.setText("正在處理素材，請等候完成；既有資料不變。");return;}
        if(!draft.getText().toString().equals(saved)||ocr.length()>0){
            new AlertDialog.Builder(this).setMessage("還有未保存的創作文字或辨識結果。離開將放棄未保存內容，已保存草稿不變。")
                .setNegativeButton("繼續編輯",null).setPositiveButton("離開",(d,w)->finish()).show();
        }else finish();
    }
    @Override protected void onDestroy(){closed=true;stopAudio();if(imageDialog!=null)imageDialog.dismiss();if(aiDialog!=null)aiDialog.dismiss();worker.shutdown();super.onDestroy();}
}


