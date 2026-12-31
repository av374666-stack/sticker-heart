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
    private static final int EXPORT=87;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Button generate,play,export,product,sale,revoke;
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
        sourceName=getIntent().getStringExtra(SOURCE);count=getIntent().getIntExtra(COUNT,0);
        draftId=getIntent().getStringExtra(DRAFT_ID);
        productStore=new CreativeProductStore(new File(getNoBackupFilesDir(),"creative-animated-product-details-v1"));
        provenance=new CreativeAiProvenance(this);
        draftStore=new CreativeStaticDraftStore(new File(getNoBackupFilesDir(),"creative-static-drafts-v1"));
        if(state!=null){packName=state.getString("pack");exportName=state.getString("export");selected=state.getInt("selected");awaiting=state.getBoolean("awaiting");}
        if(selected<0||selected>count)selected=0;
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setBackgroundColor(0xff101014);
        int pad=(int)(16*getResources().getDisplayMetrics().density);body.setPadding(pad,pad,pad,pad);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(body);
        scroll.setOnApplyWindowInsetsListener((v,i)->{body.setPadding(pad+i.getSystemWindowInsetLeft(),pad+i.getSystemWindowInsetTop(),pad+i.getSystemWindowInsetRight(),pad+i.getSystemWindowInsetBottom());return i;});
        body.addView(label("製作動態貼圖草稿",28));
        body.addView(label("以已核對的靜態貼圖做本機上下移動動畫，保留原靜態作品。每張5畫格、每次1秒、播放2次；不是AI生成或有聲貼圖。",20));
        generate=button("產生動態 APNG 與 ZIP");body.addView(generate);
        select=new Spinner(this);List<String> names=new ArrayList<>();
        if(CreativeAnimatedPack.supported(count)){
            for(int i=1;i<=count;i++)names.add(String.format(Locale.ROOT,"貼圖 %02d",i));names.add("主要圖片");
        }else names.add("只支援8／16／24張");
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);select.setAdapter(adapter);
        select.setSelection(selected);select.setContentDescription("選擇要實際播放的動態貼圖");body.addView(select);
        image=new ImageView(this);image.setBackgroundColor(0xffcccccc);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription("動態APNG實際畫格");body.addView(image,new LinearLayout.LayoutParams(-1,(int)(270*getResources().getDisplayMetrics().density)));
        play=button("播放本張動畫");body.addView(play);export=button("另存動態 ZIP");body.addView(export);
        product=button("動態商品資料／複製");body.addView(product);
        sale=button("準備動態貼圖販售");body.addView(sale);
        revoke=button("撤回動態 ZIP 交接");body.addView(revoke);
        status=label("尚未產生。原始素材、靜態草稿及四套官方貼圖不變。",20);body.addView(status);setContentView(scroll);
        generate.setOnClickListener(v->build());play.setOnClickListener(v->startPlayback());
        product.setOnClickListener(v->showAnimatedProduct(false));sale.setOnClickListener(v->showAnimatedProduct(true));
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
        generate.setEnabled(idle&&CreativeAnimatedPack.supported(count)&&sourceName!=null);
        select.setEnabled(idle&&packName!=null);play.setEnabled(ready());export.setEnabled(ready());
        product.setEnabled(productReady());sale.setEnabled(productReady());
        revoke.setEnabled(idle&&CreativeAnimatedDraftZipProvider.activeFiles(this,System.currentTimeMillis()).length>0);
    }
    private void clearFrames(){handler.removeCallbacks(tick);image.setImageDrawable(null);for(Bitmap b:frames)b.recycle();frames=Collections.emptyList();}
    private void startPlayback(){if(!ready())return;handler.removeCallbacks(tick);playback=0;tick.run();}
    private void build(){
        if(!resumed||busy||awaiting||!CreativeAnimatedPack.supported(count))return;
        clearFrames();packName=null;busy=true;controls();status.setText("本機製作並檢查所有 APNG 畫格；可能需要一點時間…");
        final int index=selected;
        worker.execute(()->{
            try{
                File src=CreativeStaticPack.exact(sourceFolder,sourceName);
                File pack=CreativeAnimatedPack.build(src,count,folder);
                List<Bitmap> images=CreativeAnimatedPack.preview(pack,count,index);
                present(pack.getName(),index,images);
            }catch(IOException|RuntimeException e){failed("動態草稿未通過本機檢查，可能為素材過於複雜或來源失效；原作品保留。可返回調整素材。");}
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
            status.setText("已產生 "+count+" 張 APNG＋動態主圖／靜態標籤。逐格像素、透明邊、時長、檔案大小及ZIP完整性檢查通過。請逐張播放核對，官方審核仍待完成。");
            controls();
        });
    }
    private void failed(String message){runOnUiThread(()->{if(!closed){clearFrames();busy=false;packName=null;status.setText(message);controls();}});}
    private boolean productReady(){return ready()&&CreativeStaticDraftCodec.validId(draftId);}
    /** Save a distinct animated product record, never overwrite static metadata or source files. */
    AlertDialog showAnimatedProduct(boolean handoff){
        if(!productReady()||productDialog!=null)return null;
        if(handoff&&LocalFormAssistService.consentActive()){status.setText("原有貼圖輔助進行中，未開啟動態交接。");return null;}
        final String id=draftId,name=packName;final int items=count;
        final CreativeProductDetails prior;final boolean knownAi;
        try{CreativeStaticDraftCodec.Snapshot snapshot=draftStore.read(id);prior=productStore.read(id);
            knownAi=provenance.any(id,snapshot.source,snapshot.overrides);if(knownAi)provenance.markDraft(id);}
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
        if(knownAi){no.setEnabled(false);aiLabel.setText("本動態作品採用AI文案／素材；請如實確認");}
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
    private void chooseDestination(){
        if(!ready())return;exportName=packName;awaiting=true;controls();
        try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_TITLE,"StickerHeart-animated-"+count+"-draft.zip"),EXPORT);}
        catch(RuntimeException e){awaiting=false;exportName=null;status.setText("系統另存工具不可用；動態預覽保留。");controls();}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(request!=EXPORT||!awaiting)return;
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
    @Override protected void onPause(){resumed=false;handler.removeCallbacks(tick);controls();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putString("pack",packName);state.putString("export",exportName);state.putInt("selected",selected);state.putBoolean("awaiting",awaiting);}
    @Override public void onBackPressed(){if(busy||awaiting){status.setText("正在處理，請等候；原始素材保留。");return;}finish();}
    @Override protected void onDestroy(){closed=true;if(productDialog!=null)productDialog.dismiss();clearFrames();worker.shutdown();super.onDestroy();}
}
