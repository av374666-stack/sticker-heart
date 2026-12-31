package tw.stickerheart.verification;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Actual local static PNG/ZIP preparation. Exports only on explicit Android document-picker action. */
public final class CreativeStaticPackActivity extends Activity {
    static final String ASSET_NAME="visualSource",DRAFT="captionDraft",AI_DRAFT_ID="aiDraftId",AUTO_PREVIEW="reviewedAiAutoPreview";
    private static final int EXPORT=84,BG=0xff101014,TEXT=0xfffff0df;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private TextView status,draftStatus,sourceHint;
    private EditText captions;
    private Button render,export,saveDraft,resumeDraft,productDetails,prepareSale,revokeSale,animated;
    private LinearLayout gallery;
    private AlertDialog sourceDialog,productDialog,aiRevisionDialog;
    private File folder;
    private CreativeAssetStore store;
    private CreativeStaticDraftStore draftStore;
    private CreativeProductStore productStore;
    private CreativeAiProvenance provenance;
    private String draftId;
    private boolean draftDirty,draftSaved,restoringDraft;
    private final android.os.Handler draftHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable delayedSave=()->persistDraft(false);
    private String source,previewName,previewText,previewPlan,exportName;
    private final Map<String,String> overrides=new HashMap<>();
    private int previewCount,exportCount;
    private List<Bitmap> thumbnails=Collections.emptyList();
    private boolean resumed,closed,busy,awaiting,autoPreview;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        folder=new File(getCacheDir(),"creative-static-preview-v1");
        store=new CreativeAssetStore(new File(getNoBackupFilesDir(),"creative-case-assets-v1"));
        draftStore=new CreativeStaticDraftStore(new File(getNoBackupFilesDir(),"creative-static-drafts-v1"));
        productStore=new CreativeProductStore(new File(getNoBackupFilesDir(),"creative-product-details-v1"));
        provenance=new CreativeAiProvenance(this);
        source=getIntent().getStringExtra(ASSET_NAME);draftId=UUID.randomUUID().toString();
        String aiId=getIntent().getStringExtra(AI_DRAFT_ID);
        String initial=getIntent().getStringExtra(DRAFT);
        if(initial==null||initial.length()>CreativeStaticPack.MAX_INPUT)initial="";
        if(state!=null){
            String recoveredId=state.getString("draftId");if(CreativeStaticDraftCodec.validId(recoveredId)){draftId=recoveredId;draftSaved=state.getBoolean("draftSaved");draftDirty=state.getBoolean("draftDirty");source=state.getString("defaultSource",source);}
            initial=state.getString("captions",initial);previewName=state.getString("previewName");previewText=state.getString("previewText");
            previewCount=state.getInt("previewCount");previewPlan=state.getString("previewPlan");exportName=state.getString("exportName");exportCount=state.getInt("exportCount");awaiting=state.getBoolean("awaiting");
            Bundle saved=state.getBundle("overrides");if(saved!=null&&saved.size()<=40)for(String key:saved.keySet()){
                try{if(key.codePointCount(0,key.length())<=24&&!key.trim().isEmpty())overrides.put(key,CreativeStaticPackPlan.normalizedSource(saved.getString(key)));}catch(IllegalArgumentException ignored){}
            }
        }
        if(initial==null||initial.length()>CreativeStaticPack.MAX_INPUT)initial="";
        if(state==null&&getIntent().getBooleanExtra(AUTO_PREVIEW,false)){
            CreativeStaticDraftCodec.Snapshot approved=CreativeAiCombinedDraft.readySnapshot(draftStore,provenance,aiId,initial,source);
            if(approved!=null){draftId=approved.id;overrides.putAll(approved.overrides);autoPreview=true;draftSaved=true;}
        }
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setBackgroundColor(BG);
        int pad=(int)(16*getResources().getDisplayMetrics().density);body.setPadding(pad,pad,pad,pad);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(body);
        scroll.setOnApplyWindowInsetsListener((v,i)->{body.setPadding(pad+i.getSystemWindowInsetLeft(),pad+i.getSystemWindowInsetTop(),pad+i.getSystemWindowInsetRight(),pad+i.getSystemWindowInsetBottom());return i;});
        TextView title=label("製作靜態貼圖草稿",28);title.setTextColor(0xffe7bf82);body.addView(title);
        sourceHint=label(hint(),20);body.addView(sourceHint);
        captions=new EditText(this);captions.setTextColor(TEXT);captions.setHintTextColor(0xffd2c3cd);captions.setTextSize(22);
        captions.setHint("每行輸入自己創作的一句文字");captions.setMinLines(6);captions.setGravity(android.view.Gravity.TOP);
        captions.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        captions.setFilters(new InputFilter[]{(s,b,e,d,ds,de)->{
            if(d.length()-(de-ds)+(e-b)>CreativeStaticPack.MAX_INPUT){if(status!=null)status.setText("文字超限，保留既有內容");return d.subSequence(ds,de);}return null;
        }});captions.setText(initial);body.addView(captions);
        saveDraft=button("保存本機創作草稿");resumeDraft=button("續接已存草稿");body.addView(saveDraft);body.addView(resumeDraft);
        draftStatus=label(draftSaved?"已續接本機草稿":"文字及單張素材變更後自動保存，最多24份；不會刪除舊草稿。",18);body.addView(draftStatus);
         render=button("產生貼圖並預覽");export=button("另存已檢查 ZIP");body.addView(render);body.addView(export);
        productDetails=button("商品資料／複製");body.addView(productDetails);
        animated=button("製作動態貼圖草稿");body.addView(animated);
        prepareSale=button("準備新創作販售");revokeSale=button("撤回新創作交接");body.addView(prepareSale);body.addView(revokeSale);
        status=label("尚未產生貼圖。僅限您有權使用的素材；不是 AI 自動繪圖或官方審核。",20);body.addView(status);
        gallery=new LinearLayout(this);gallery.setOrientation(LinearLayout.VERTICAL);body.addView(gallery);setContentView(scroll);
        captions.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int b,int c){
                if(!restoringDraft)markDraftDirty();
                if(!s.toString().equals(previewText)){invalidatePreview();status.setText("文字已變更，請重新產生及預覽");}
                controls();
            }
            public void afterTextChanged(Editable e){}
        });
        saveDraft.setOnClickListener(v->{if(resumed&&!busy&&!awaiting)persistDraft(true);});
        resumeDraft.setOnClickListener(v->showDrafts());
        render.setOnClickListener(v->generate());
        export.setOnClickListener(v->{
            if(!eligible())return;
            new AlertDialog.Builder(this).setTitle("確認素材使用權")
                .setMessage("確認這些文字及圖像是自己創作或已取得必要授權。另存的是靜態貼圖 ZIP 草稿，不會上傳、送審或開始販售。")
                .setNegativeButton("取消",null).setPositiveButton("確認另存",(d,w)->chooseDestination()).show();
        });
        animated.setOnClickListener(v->{
            if(!eligible()||!CreativeAnimatedPack.supported(previewCount)||!persistDraft(true))return;
            try{if(provenance.any(draftId,source,overrides))provenance.markDraft(draftId);}
            catch(IOException|RuntimeException error){status.setText("AI 來源無法保存，未開啟動態草稿");return;}
            startActivity(new Intent(this,CreativeAnimatedPackActivity.class)
                .putExtra(CreativeAnimatedPackActivity.SOURCE,previewName).putExtra(CreativeAnimatedPackActivity.COUNT,previewCount)
                .putExtra(CreativeAnimatedPackActivity.DRAFT_ID,draftId));
        });
        productDetails.setOnClickListener(v->showProductDetails(false));
        prepareSale.setOnClickListener(v->{if(showQuickResume()==null)showProductDetails(true);});
        revokeSale.setOnClickListener(v->{
            if(!resumed||busy||awaiting)return;
            new AlertDialog.Builder(this).setTitle("撤回新創作 ZIP 交接").setMessage("只撤回這次15分鐘的創作交接副本。原始素材、草稿、已另存ZIP及既有四套來源不變。已由其他應用程式讀取的資料無法收回。")
                .setNegativeButton("取消",null).setPositiveButton("撤回",(d,w)->{CreativeDraftZipProvider.clear(this);status.setText("已撤回新創作交接；原始資料保留");controls();}).show();
        });
        controls();
        if(!awaiting&&previewName!=null&&initial.equals(previewText)&&planMatches())restorePreview();
    }
    private String hint(){return source==null||source.isEmpty()?"純文字貼圖｜每行一款，8／16／24／32／40 款、每款最多24字、不可重複。":
        "選取的原始圖片／手寫筆跡搭配文字｜每行一款，8／16／24／32／40 款、每款最多24字。照片不會自動去背。";}
    private void markDraftDirty(){
        draftDirty=true;draftHandler.removeCallbacks(delayedSave);
        if(draftStatus!=null)draftStatus.setText("正在保存文字與單張素材…");
        draftHandler.postDelayed(delayedSave,400);
    }
    private boolean persistDraft(boolean explicit){
        draftHandler.removeCallbacks(delayedSave);
        if(closed||captions==null)return false;
        if(!draftDirty&&!explicit)return true;
        try{
            CreativeStaticDraftCodec.Snapshot snapshot=new CreativeStaticDraftCodec.Snapshot(draftId,captions.getText().toString(),source,overrides,System.currentTimeMillis());
            draftStore.save(snapshot);draftDirty=false;draftSaved=true;
            draftStatus.setText("本機草稿已保存並讀回核對；可退出後續接，不含上傳或送審。");return true;
        }catch(IOException|RuntimeException e){
            draftDirty=true;draftStatus.setText("草稿未能保存；原有記錄保留。請勿直接切換草稿；可重試保存。");return false;
        }
    }
    private void showDrafts(){
        if(!resumed||busy||awaiting||!persistDraft(false))return;
        busy=true;controls();
        worker.execute(()->{
            try{
                CreativeStaticDraftStore.Catalog catalog=draftStore.catalog();
                runOnUiThread(()->{
                    if(closed)return;busy=false;controls();if(!resumed)return;
                    if(catalog.drafts.isEmpty()){draftStatus.setText(catalog.unreadable>0?"有無法核對的舊草稿；原檔保留。":"尚未保存本機創作草稿");return;}
                    List<String> labels=new ArrayList<>();
                    for(CreativeStaticDraftCodec.Snapshot s:catalog.drafts){
                        String first=s.text.trim().replaceAll("[\\r\\n]+"," ");
                        if(first.length()>36)first=first.substring(0,36)+"…";
                        labels.add((first.isEmpty()?"未命名草稿":first)+"｜"+new java.text.SimpleDateFormat("MM/dd HH:mm",Locale.TAIWAN).format(new Date(s.updated)));
                    }
                    AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(catalog.unreadable>0?"續接草稿（部分舊檔無法核對，已保留）":"選擇要續接的本機草稿")
                        .setItems(labels.toArray(new String[0]),(d,i)->resumeSavedDraft(catalog.drafts.get(i).id)).setNegativeButton("取消",null);
                    builder.show();
                });
            }catch(IOException|RuntimeException e){runOnUiThread(()->{if(!closed){busy=false;draftStatus.setText("無法讀取私密草稿清單；既有資料保留");controls();}});}
        });
    }
    // Shared by the actual resume selection and the Android instrumentation test.
    void resumeSavedDraft(String id){
        if(!resumed||busy||awaiting||!persistDraft(false))return;
        try{
            CreativeStaticDraftCodec.Snapshot snapshot=draftStore.read(id);
            restoringDraft=true;invalidatePreview();draftId=snapshot.id;source=snapshot.source;overrides.clear();overrides.putAll(snapshot.overrides);
            captions.setText(snapshot.text);sourceHint.setText(hint());draftDirty=false;draftSaved=true;
            draftStatus.setText("已續接本機草稿；請重新產生並核對預覽後另存。");
            status.setText("先前草稿文字與每張素材已恢復，未自動使用舊ZIP。");
        }catch(IOException|RuntimeException e){draftStatus.setText("無法核對指定草稿；此刻編輯內容保留");}
        finally{restoringDraft=false;controls();}
    }
    private TextView label(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(TEXT);t.setPadding(0,12,0,12);return t;}
    private Button button(String s){Button b=new Button(this);b.setText(s);b.setTextSize(24);b.setTextColor(TEXT);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff513044));b.setMinHeight((int)(64*getResources().getDisplayMetrics().density));return b;}
    private boolean planMatches(){
        try{List<String> labels=CreativeStaticPack.captions(captions.getText().toString());return previewPlan!=null&&previewPlan.equals(CreativeStaticPackPlan.identity(labels,CreativeStaticPackPlan.resolve(labels,source,overrides)));}
        catch(IllegalArgumentException e){return false;}
    }
    private boolean eligible(){return resumed&&!busy&&!awaiting&&previewName!=null&&previewText!=null&&previewText.equals(captions.getText().toString())&&planMatches()&&!thumbnails.isEmpty();}
    private void invalidatePreview(){previewName=null;previewText=null;previewPlan=null;previewCount=0;clearGallery();}
    private void controls(){
        render.setEnabled(resumed&&!busy&&!awaiting);export.setEnabled(eligible());captions.setEnabled(!busy&&!awaiting);
        saveDraft.setEnabled(resumed&&!busy&&!awaiting);resumeDraft.setEnabled(resumed&&!busy&&!awaiting);
        animated.setEnabled(eligible()&&CreativeAnimatedPack.supported(previewCount));
        productDetails.setEnabled(eligible());prepareSale.setEnabled(eligible());revokeSale.setEnabled(resumed&&!busy&&!awaiting&&CreativeDraftZipProvider.activeFiles(this,System.currentTimeMillis()).length>0);
    }
    private Bitmap loadSource(String name)throws IOException{
        if(name==null||name.isEmpty())return null;
        if(!name.matches("(image|ink)-[0-9a-f]{64}\\.asset"))throw new IOException("invalid source");
        for(CreativeAssetStore.Asset asset:store.list()){
            if(!name.equals(asset.name()))continue;
            try(FileInputStream in=store.openVerified(asset)){
                if(asset.kind==CreativeAssetStore.Kind.IMAGE)return LocalCreativeOcr.decode(in);
                if(asset.kind==CreativeAssetStore.Kind.INK)return CreativeInkRenderer.transparentBitmap(CreativeInkDocument.decode(in));
            }
        }
        throw new IOException("selected original unavailable");
    }
    private void generate(){
        if(!resumed||busy||awaiting)return;
        final String text=captions.getText().toString();final List<String> labels;
        try{labels=CreativeStaticPack.captions(text);}catch(IllegalArgumentException e){status.setText("請輸入8／16／24／32／40句不同文字，每句最多24字；既有資料保留");return;}
        final List<String> names;final String key;
        try{names=CreativeStaticPackPlan.resolve(labels,source,overrides);key=CreativeStaticPackPlan.identity(labels,names);}
        catch(IllegalArgumentException e){status.setText("圖像來源無法核對，保留既有素材");return;}
        overrides.keySet().retainAll(labels);draftDirty=true;persistDraft(false);invalidatePreview();busy=true;controls();status.setText("本機製作每張 PNG、ZIP 與完整規格檢查…");
        worker.execute(()->{
            final Bitmap[] loaded={null};final String[] previous={null};
            try{
                File file=CreativeStaticPack.buildWithSources(folder,labels,index->{
                    String name=names.get(index);
                    if(!name.equals(previous[0])){
                        if(loaded[0]!=null)loaded[0].recycle();loaded[0]=null;
                        loaded[0]=loadSource(name);previous[0]=name;
                    }return loaded[0];
                });
                List<Bitmap> images=CreativeStaticPack.previews(file,labels.size());present(file.getName(),text,key,labels.size(),images);
            }catch(IOException|RuntimeException e){failed("無法產生合規尺寸的草稿；原始素材及文字保留。請核對圖像及文字。");}
            finally{if(loaded[0]!=null)loaded[0].recycle();}
        });
    }
    private void restorePreview(){
        String name=previewName,text=previewText,key=previewPlan;int count=previewCount;if(!planMatches()){invalidatePreview();controls();return;}busy=true;controls();
        worker.execute(()->{
            try{File file=CreativeStaticPack.exact(folder,name);List<Bitmap> images=CreativeStaticPack.previews(file,count);present(name,text,key,count,images);}
            catch(IOException|RuntimeException e){failed("先前暫存預覽已失效；可重新產生，原始資料保留");}
        });
    }
    private void present(String name,String text,String key,int count,List<Bitmap> images){
        runOnUiThread(()->{
            if(closed){for(Bitmap b:images)b.recycle();return;}
            clearGallery();thumbnails=images;previewName=name;previewText=text;previewPlan=key;previewCount=count;busy=false;
            LinearLayout row=null;
            for(int i=0;i<images.size();i++){
                if(i%2==0){row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);gallery.addView(row);}
                LinearLayout tile=new LinearLayout(this);tile.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1);cell.setMargins(3,3,3,3);row.addView(tile,cell);
                tile.addView(label(i<count?String.format(Locale.ROOT,"貼圖 %02d",i+1):i==count?"主要圖片":"聊天室標籤",18));
                ImageView image=new ImageView(this);image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setBackgroundColor(0xffc9c9c9);image.setImageBitmap(images.get(i));tile.addView(image,new LinearLayout.LayoutParams(-1,(int)(134*getResources().getDisplayMetrics().density)));
                if(i<count){final int index=i;Button edit=button("編輯本張");edit.setTextSize(20);edit.setOnClickListener(v->editSingle(index));tile.addView(edit);}
            }
            status.setText("已實際產生 "+count+" 張貼圖＋主圖／標籤圖；PNG尺寸、解析度、透明留白、非空白／重複及ZIP完整性通過。每張可獨立編輯。內容、權利及官方審核仍待確認。");controls();
        });
    }
    private void editSingle(int index){
        if(!eligible())return;
        final String snapshot=captions.getText().toString();final List<String> labels;
        try{labels=CreativeStaticPack.captions(snapshot);}catch(IllegalArgumentException e){return;}
        if(index<0||index>=labels.size())return;
        final List<String> names=CreativeStaticPackPlan.resolve(labels,source,overrides);
        busy=true;controls();status.setText("讀取可用私密圖像…");
        worker.execute(()->{
            try{
                List<CreativeAssetStore.Asset> assets=store.list();
                Map<String,Bitmap> sourceImages=CreativeSourcePreview.read(store,assets);
                runOnUiThread(()->{
                    if(closed){CreativeSourcePreview.release(sourceImages);return;}busy=false;controls();
                    if(!resumed||!eligible()||!snapshot.equals(captions.getText().toString())){
                        CreativeSourcePreview.release(sourceImages);return;
                    }
                    showSingleEditor(index,labels,names,assets,sourceImages);
                });
            }catch(IOException|RuntimeException e){
                runOnUiThread(()->{if(!closed){busy=false;status.setText("無法核對圖像清單，原預覽保留");controls();}});
            }
        });
    }
    private void showSingleEditor(int index,List<String> labels,List<String> names,List<CreativeAssetStore.Asset> assets,Map<String,Bitmap> sourceImages){
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);int pad=(int)(16*getResources().getDisplayMetrics().density);
        panel.setPadding(pad,pad,pad,pad);
        ScrollView sourceScroll=new ScrollView(this);sourceScroll.addView(panel);
        EditText edit=new EditText(this);edit.setSingleLine(true);edit.setTextSize(22);edit.setText(labels.get(index));panel.addView(edit);
        Spinner select=new Spinner(this);List<String> titles=new ArrayList<>(),ids=new ArrayList<>();
        titles.add("純文字（不使用圖像）");ids.add("");
        int imageNumber=0,inkNumber=0,selected=0;String prior=names.get(index);
        for(CreativeAssetStore.Asset asset:assets){
            if((asset.kind!=CreativeAssetStore.Kind.IMAGE&&asset.kind!=CreativeAssetStore.Kind.INK)||!sourceImages.containsKey(asset.name()))continue;
            String type=asset.kind==CreativeAssetStore.Kind.IMAGE?"圖片 "+(++imageNumber):"筆跡 "+(++inkNumber);
            ids.add(asset.name());titles.add(type+"｜"+asset.digest.substring(0,8));if(asset.name().equals(prior))selected=ids.size()-1;
        }
        if(!prior.isEmpty()&&selected==0){ids.add(null);titles.add("原來源不可用，請重新選取");selected=ids.size()-1;}
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,titles);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);select.setAdapter(adapter);select.setSelection(selected);panel.addView(select);
        ImageView sourceImage=new ImageView(this);sourceImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        sourceImage.setBackgroundColor(0xffc9c9c9);
        panel.addView(sourceImage,new LinearLayout.LayoutParams(-1,(int)(140*getResources().getDisplayMetrics().density)));
        TextView sourceLabel=new TextView(this);sourceLabel.setTextSize(18);panel.addView(sourceLabel);
        select.setContentDescription("選取已核對的原始圖片或筆跡");
        select.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(AdapterView<?> parent,android.view.View view,int position,long row){
                String id=position>=0&&position<ids.size()?ids.get(position):null;
                Bitmap bmp=id==null?null:sourceImages.get(id);
                sourceImage.setImageBitmap(bmp);sourceImage.setVisibility(bmp==null?android.view.View.GONE:android.view.View.VISIBLE);
                String label=id==null?"原來源無法核對，請重新選取":id.isEmpty()?"純文字，不使用圖像":"來源預覽："+titles.get(position);
                sourceLabel.setText(label);sourceImage.setContentDescription(label);
            }
            @Override public void onNothingSelected(AdapterView<?> parent){
                sourceImage.setImageDrawable(null);sourceImage.setVisibility(android.view.View.GONE);sourceLabel.setText("請選擇圖像或純文字");
            }
        });
        TextView warning=new TextView(this);warning.setTextSize(18);warning.setText("請先核對圖像。僅變更此張，原始圖片及其他張數保留。");panel.addView(warning);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("編輯第 "+(index+1)+" 張").setView(sourceScroll)
            .setNegativeButton("取消",null).setNeutralButton("AI 重繪本張",null).setPositiveButton("確認並重新產生",null).create();
        sourceDialog=dialog;
        dialog.setOnDismissListener(d->{
            sourceImage.setImageDrawable(null);CreativeSourcePreview.release(sourceImages);
            if(sourceDialog==dialog)sourceDialog=null;
        });
        dialog.setOnShowListener(d->{
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
                dialog.dismiss();draftHandler.post(()->askAiSingleRevision(index));
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!resumed||!eligible()){dialog.dismiss();return;}
            String replacement=edit.getText().toString().trim();int choice=select.getSelectedItemPosition();
            if(choice<0||choice>=ids.size()||ids.get(choice)==null
                    ||(!ids.get(choice).isEmpty()&&!sourceImages.containsKey(ids.get(choice)))){warning.setText("請選擇已核對的圖像或純文字");return;}
            List<String> updated=new ArrayList<>(labels);updated.set(index,replacement);
            StringBuilder text=new StringBuilder();for(String s:updated){if(text.length()>0)text.append('\n');text.append(s);}
            try{if(!CreativeStaticPack.captions(text.toString()).equals(updated))throw new IllegalArgumentException();}
            catch(IllegalArgumentException e){warning.setText("文字不得空白、重複、超過24字或使用多行；原預覽保留");return;}
            overrides.remove(labels.get(index));overrides.put(replacement,ids.get(choice));overrides.keySet().retainAll(updated);markDraftDirty();
            invalidatePreview();captions.setText(text.toString());dialog.dismiss();controls();generate();
        });});dialog.show();
    }
    private boolean currentRevision(CreativeStaticDraftCodec.Snapshot base,String pack){
        return eligible()&&base!=null&&base.id.equals(draftId)&&base.text.equals(captions.getText().toString())&&
            base.source.equals(source==null?"":source)&&base.overrides.equals(overrides)&&pack.equals(previewName);
    }
    private void askAiSingleRevision(int index){
        if(!eligible()||index<0||index>=previewCount||!persistDraft(!draftSaved))return;
        final CreativeStaticDraftCodec.Snapshot base;
        final Bitmap reference;
        try{
            base=draftStore.read(draftId);
            reference=thumbnails.get(index).copy(Bitmap.Config.ARGB_8888,false);
            if(reference==null)throw new IOException("preview unavailable");
        }catch(IOException|RuntimeException error){status.setText("原草稿或本張預覽無法核對，未開始AI重繪。");return;}
        final String pack=previewName;
        if(!currentRevision(base,pack)){reference.recycle();return;}
        final String caption=CreativeStaticPack.captions(base.text).get(index);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(16*getResources().getDisplayMetrics().density);panel.setPadding(pad,pad,pad,pad);
        TextView explanation=new TextView(this);explanation.setTextSize(20);explanation.setText("只重繪「"+caption+"」的插畫，不改文字及其他張。採用才另存新版本，原草稿及商品資料保留。預設僅用文案與構想，勾選才交給本機AI下方實際預覽。");panel.addView(explanation);
        ImageView image=new ImageView(this);image.setImageBitmap(reference);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setBackgroundColor(0xffcccccc);
        image.setContentDescription("本張唯一可選AI重繪參考圖");panel.addView(image,new LinearLayout.LayoutParams(-1,(int)(180*getResources().getDisplayMetrics().density)));
        CheckBox useImage=new CheckBox(this);useImage.setTextSize(20);useImage.setText("同意使用上方本張圖片作為本機AI參考");panel.addView(useImage);
        EditText note=new EditText(this);note.setTextSize(22);note.setHint("例如：更活潑、改為微笑表情（也可留空）");
        note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(CreativeAiSingleRevision.MAX_NOTE)});panel.addView(note);
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);
        final boolean[] transferred={false};
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("AI 重繪第 "+(index+1)+" 張").setView(scroll)
            .setNegativeButton("取消",null).setPositiveButton("生成新插畫",null).create();
        dialog.setOnDismissListener(d->{image.setImageDrawable(null);if(!transferred[0]&&!reference.isRecycled())reference.recycle();if(aiRevisionDialog==dialog)aiRevisionDialog=null;});
        aiRevisionDialog=dialog;dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!currentRevision(base,pack)){dialog.dismiss();return;}
            final String request=CreativeAiSingleRevision.prompt(caption,note.getText().toString());
            Bitmap approved=useImage.isChecked()?reference:null;transferred[0]=approved!=null;
            image.setImageDrawable(null);dialog.dismiss();generateAiSingleRevision(base,pack,index,request,approved);
        });
    }
    private void generateAiSingleRevision(CreativeStaticDraftCodec.Snapshot base,String pack,int index,String brief,Bitmap reference){
        if(!currentRevision(base,pack)){if(reference!=null)reference.recycle();return;}
        busy=true;controls();status.setText("本機 AI 正在重繪此張，原作品保留…");
        worker.execute(()->{
            Bitmap result=null;
            try{
                if(!CreativeAiSingleRevision.same(base,draftStore.read(base.id)))throw new IOException("revision base changed");
                result=CreativeAiDrawingRenderer.render(CreativeAiNano.draw(brief,reference));
                byte[] png=CreativeAiDrawingRenderer.png(result);CreativeAiCombinedDraft.validatePng(png);
                Bitmap preview=result;result=null;
                runOnUiThread(()->{
                    if(closed){preview.recycle();return;}busy=false;controls();
                    if(!currentRevision(base,pack)){preview.recycle();status.setText("已離開原草稿，未採用新插畫。");return;}
                    reviewAiSingleRevision(base,pack,index,preview,png);
                });
            }catch(CreativeAiNano.NotReady error){runOnUiThread(()->{if(!closed){busy=false;controls();status.setText(CreativeInputActivity.aiStateText(error.state));}});}
            catch(Exception|LinkageError error){runOnUiThread(()->{if(!closed){busy=false;controls();status.setText("未取得有效AI插畫，原預覽及草稿保留；未使用假圖。");}});}
            finally{if(reference!=null&&!reference.isRecycled())reference.recycle();if(result!=null)result.recycle();}
        });
    }
    private void reviewAiSingleRevision(CreativeStaticDraftCodec.Snapshot base,String pack,int index,Bitmap preview,byte[] png){
        if(!currentRevision(base,pack)){preview.recycle();return;}
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        ImageView image=new ImageView(this);image.setImageBitmap(preview);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setBackgroundColor(0xffcccccc);
        panel.addView(image,new LinearLayout.LayoutParams(-1,(int)(240*getResources().getDisplayMetrics().density)));
        TextView note=new TextView(this);note.setTextSize(20);note.setText("這是新生成的透明幾何插畫。採用後只替換第 "+(index+1)+" 張的圖像，另存新草稿並重新核對整套；舊草稿、原圖、官方資料不變。");panel.addView(note);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("核對新插畫").setView(panel).setNegativeButton("不採用",null)
            .setPositiveButton("採用並另存新版本",(d,w)->adoptAiSingleRevision(base,pack,index,png)).create();
        dialog.setOnDismissListener(d->{image.setImageDrawable(null);preview.recycle();if(aiRevisionDialog==dialog)aiRevisionDialog=null;});
        aiRevisionDialog=dialog;dialog.show();
    }
    private void adoptAiSingleRevision(CreativeStaticDraftCodec.Snapshot base,String pack,int index,byte[] png){
        if(!currentRevision(base,pack))return;
        busy=true;controls();status.setText("另存新的私密草稿版本…");
        worker.execute(()->{
            try{
                CreativeStaticDraftCodec.Snapshot revised=CreativeAiSingleRevision.adopt(store,draftStore,provenance,base,UUID.randomUUID().toString(),index,png,System.currentTimeMillis());
                runOnUiThread(()->{
                    if(closed)return;busy=false;controls();
                    if(!currentRevision(base,pack)){status.setText("新草稿已保存，可由續接已存草稿開啟；原作保留。");return;}
                    restoringDraft=true;invalidatePreview();draftId=revised.id;source=revised.source;overrides.clear();overrides.putAll(revised.overrides);
                    captions.setText(revised.text);sourceHint.setText(hint());draftSaved=true;draftDirty=false;restoringDraft=false;
                    draftStatus.setText("新舊版本分別保存，可由續接草稿選擇。");status.setText("已另存新版本，原草稿及商品資料保留；接續重新產生預覽。");controls();generate();
                });
            }catch(IOException|RuntimeException error){runOnUiThread(()->{if(!closed){busy=false;controls();status.setText("新版本未完整保存（可能已達素材／草稿容量）；原草稿與商品資料保留。");}});}
        });
    }
    private void failed(String message){
        runOnUiThread(()->{if(closed)return;busy=false;awaiting=false;invalidatePreview();status.setText(message);controls();});
    }
    private void clearGallery(){gallery.removeAllViews();for(Bitmap b:thumbnails)if(!b.isRecycled())b.recycle();thumbnails=Collections.emptyList();}
    /** Product text is prepared locally, with no inferred AI declaration or website write. */
    /** Resume only the exact saved product, without re-entering fields or reopening the manager. */
    AlertDialog showQuickResume(){
        if(!eligible()||productDialog!=null||LocalFormAssistService.consentActive())return null;
        final CreativeProductDetails prior;
        try{prior=productStore.read(draftId);}
        catch(IOException|RuntimeException failure){return null;}
        if(!quickCurrent(prior))return null;
        AlertDialog dialog=CreativeProductQuickResume.create(this,prior,"靜態",
            ()->quickCurrent(prior),()->{
                if(!quickCurrent(prior)||!persistDraft(true)){status.setText("作品或本機資料未能核對；未交接。");return;}
                prepareCreativeHandoff(prior,true);
            },()->showProductDetails(true));
        productDialog=dialog;dialog.setOnDismissListener(d->{if(productDialog==dialog)productDialog=null;});dialog.show();return dialog;
    }
    private boolean quickCurrent(CreativeProductDetails prior){
        if(!eligible()||LocalFormAssistService.consentActive()||!CreativeProductQuickResume.matches(prior,draftId,previewName,previewCount,provenance.any(draftId,source,overrides)))return false;
        try{return prior.equals(productStore.read(draftId));}
        catch(IOException|RuntimeException e){return false;}
    }
    AlertDialog showProductDetails(boolean sale){
        if(!eligible()||productDialog!=null)return null;
        if(sale&&LocalFormAssistService.consentActive()){
            status.setText("既有四套販售輔助進行中；不切換 Chrome 或交接新創作，請先安全完成。");return null;
        }
        final String targetDraft=draftId,targetPack=previewName;final int targetCount=previewCount;
        final boolean knownAi=provenance.any(targetDraft,source,overrides);
        try{if(knownAi)provenance.markDraft(targetDraft);}
        catch(IOException|RuntimeException error){status.setText("AI 來源未保存，暫停商品資料交接");return null;}
        final CreativeProductDetails prior;
        try{prior=productStore.read(targetDraft);}
        catch(IOException|RuntimeException unavailable){status.setText("商品資料無法核對，原資料保留；未交接或開啟官方頁。");return null;}
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(16*getResources().getDisplayMetrics().density);panel.setPadding(pad,pad,pad,pad);
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);
        TextView warning=new TextView(this);warning.setTextSize(18);
        EditText title=productField(panel,"商品標題",prior==null?"":prior.title,CreativeProductDetails.MAX_TITLE,false,warning);
        EditText description=productField(panel,"商品說明",prior==null?"":prior.description,CreativeProductDetails.MAX_DESCRIPTION,true,warning);
        EditText copyright=productField(panel,"版權聲明",prior==null?"":prior.copyright,CreativeProductDetails.MAX_COPYRIGHT,false,warning);
        RadioGroup ai=new RadioGroup(this);ai.setOrientation(RadioGroup.VERTICAL);
        TextView aiLabel=new TextView(this);aiLabel.setTextSize(20);aiLabel.setText("本次作品是否使用 AI（須本人如實選擇）");panel.addView(aiLabel);
        RadioButton yes=new RadioButton(this),no=new RadioButton(this);
        yes.setId(android.view.View.generateViewId());yes.setText("有使用 AI");yes.setTextSize(20);
        no.setId(android.view.View.generateViewId());no.setText("未使用 AI");no.setTextSize(20);ai.addView(yes);ai.addView(no);panel.addView(ai);
        if(prior!=null&&prior.matches(targetDraft,targetPack,targetCount)&&(!knownAi||prior.ai==CreativeProductDetails.AI_USED))ai.check(prior.ai==CreativeProductDetails.AI_USED?yes.getId():no.getId());
        if(knownAi){no.setEnabled(false);aiLabel.setText("已採用AI文案／素材；請本人如實確認使用AI");}
        TextView notice=new TextView(this);notice.setTextSize(18);
        notice.setText("商品資料保存在本機；請在官方頁如實填寫及確認售價。若已建立草稿，只續接既有商品，不另建。本次交接僅取代上一份新創作交接副本，既有四套ZIP不變。");
        panel.addView(notice);
        CheckBox rights=new CheckBox(this),resumeChrome=new CheckBox(this);
        if(sale){
            resumeChrome.setText("續接 Chrome 目前頁面（已建立或正在編輯官方草稿，不重開管理頁）");
            resumeChrome.setTextSize(20);panel.addView(resumeChrome);
            rights.setText("我確認這份預覽包含的文字及圖像皆有使用權，並同意只交接此 ZIP 15 分鐘，不代送審或販售。");rights.setTextSize(18);panel.addView(rights);
        }
        warning.setText(prior!=null&&!prior.matches(targetDraft,targetPack,targetCount)?"作品已改變：請重新核對商品資料並選擇 AI 使用情形。":"請填寫資料，按個別複製鍵可帶到官方欄位。");panel.addView(warning);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(sale?"準備新創作販售｜"+targetCount+"張":"本機商品資料｜"+targetCount+"張").setView(scroll)
            .setNegativeButton("取消",null).setPositiveButton(sale?"保存並開啟官方頁":"保存商品資料",null).create();
        productDialog=dialog;
        dialog.setOnDismissListener(d->{if(productDialog==dialog)productDialog=null;});
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!eligible()||!targetDraft.equals(draftId)||!targetPack.equals(previewName)||targetCount!=previewCount){dialog.dismiss();return;}
            int checked=ai.getCheckedRadioButtonId();
            int choice=checked==yes.getId()?CreativeProductDetails.AI_USED:checked==no.getId()?CreativeProductDetails.AI_NOT_USED:-1;
            if(knownAi&&choice!=CreativeProductDetails.AI_USED){warning.setText("本草稿使用AI素材，須如實選擇使用AI");return;}
            CreativeProductDetails details;
            try{details=new CreativeProductDetails(targetDraft,targetPack,targetCount,title.getText().toString(),description.getText().toString(),copyright.getText().toString(),choice);}
            catch(IllegalArgumentException invalid){warning.setText("請填寫標題、說明、版權，並如實選擇是否使用AI；各欄不可空白或超過本機字數上限。");return;}
            if(sale&&LocalFormAssistService.consentActive()){warning.setText("既有販售輔助進行中，未交接新創作。");return;}
            if(sale&&!rights.isChecked()){warning.setText("請本人先確認素材使用權及本次交接。");return;}
            try{
                if(!persistDraft(true))throw new IOException("draft unavailable");
                productStore.save(details);
            }catch(IOException|RuntimeException failure){warning.setText("本機保存未完成；原資料保留，未開啟官方頁。");return;}
            dialog.dismiss();status.setText("商品資料已本機保存並讀回核對；未傳送LINE或送審。");
            if(sale)prepareCreativeHandoff(details,resumeChrome.isChecked());
        }));dialog.show();return dialog;
    }
    private EditText productField(LinearLayout panel,String field,String value,int limit,boolean multi,TextView warning){
        TextView caption=new TextView(this);caption.setText(field+"（本機上限 "+limit+" 字）");caption.setTextSize(20);panel.addView(caption);
        EditText input=new EditText(this);input.setTextSize(22);input.setSingleLine(!multi);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|(multi?android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE:0));
        if(multi)input.setMinLines(2);
        input.setFilters(new InputFilter[]{(src,start,end,dst,ds,de)->{
            if(dst.length()-(de-ds)+(end-start)>limit){warning.setText(field+"超過本機上限，保留原內容。");return dst.subSequence(ds,de);}return null;
        }});
        input.setText(value);panel.addView(input);
        Button copy=new Button(this);copy.setText("複製"+field);copy.setTextSize(20);panel.addView(copy);
        copy.setOnClickListener(v->{
            if(!resumed||!eligible())return;
            String raw=input.getText().toString();
            if(!CreativeProductDetails.validText(raw,limit,multi)){warning.setText("欄位不可空白或超過上限。");return;}
            String text=raw.trim();
            try{android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                if(clipboard==null){warning.setText("手機剪貼簿不可用");return;}
                clipboard.setPrimaryClip(ClipData.newPlainText(field,text));warning.setText("已複製"+field+"；請本人貼到正確官方欄位。");
            }catch(RuntimeException error){warning.setText("複製未完成；原資料保留。");}
        });return input;
    }
    private void prepareCreativeHandoff(CreativeProductDetails details,boolean resumeChrome){
        if(!eligible()||details==null||!details.matches(draftId,previewName,previewCount))return;
        if(LocalFormAssistService.consentActive()){status.setText("既有販售輔助進行中；未重新交接或切換Chrome。");return;}
        if(resumeChrome)try{
            if(creativeBrowserIntent(getPackageManager().getLaunchIntentForPackage(FormAssistPolicy.CHROME),true)==null){
                status.setText("無法續接 Chrome 目前頁面；未重新交接或另開管理頁。");return;
            }
        }catch(RuntimeException unavailable){status.setText("無法續接 Chrome 目前頁面；未重新交接或另開管理頁。");return;}
        final String name=previewName;final int count=previewCount;
        busy=true;controls();status.setText("重新檢查並準備這份新創作ZIP…");
        worker.execute(()->{
            boolean published=false;
            try{
                CreativeProductDetails saved=productStore.read(details.draftId);
                if(!details.equals(saved)||LocalFormAssistService.consentActive())throw new IOException("product details or active assistance changed");
                File pack=CreativeStaticPack.exact(folder,name);
                if(!LocalFormAssistService.consentActive())published=CreativeDraftZipProvider.publish(this,pack,count);
            }
            catch(IOException|RuntimeException ignored){}
            final boolean ready=published;
            runOnUiThread(()->{
                if(closed)return;busy=false;controls();
                if(!ready){status.setText("新創作交接未完成；舊交接與原始資料保留，未開啟官方頁");return;}
                status.setText("商品資料與新創作ZIP已準備：請在LINE官方既有或新商品正確欄位填寫，並選「貼圖傳心－新創作 ZIP」。ZIP交接15分鐘；未上傳或送審。");
                if(!resumed)return;
                // Manual new creative workflow never inherits the four-pack
                // assist session. If one began meanwhile, do not switch tabs.
                if(LocalFormAssistService.consentActive()){status.setText("新創作 ZIP 已準備；既有販售輔助進行中，未切換 Chrome 或上傳。");return;}
                try{
                    Intent browser=creativeBrowserIntent(getPackageManager().getLaunchIntentForPackage(FormAssistPolicy.CHROME),resumeChrome);
                    if(browser==null){status.setText("新創作 ZIP 已交接；無法續接 Chrome，未另開管理頁。");return;}
                    if(resumeChrome)status.setText("同一新創作 ZIP 已重新交接15分鐘。續接 Chrome 目前頁面，請本人核對是 LINE 正確草稿；不另建、不上傳或送審。");
                    startActivity(browser);
                }catch(RuntimeException e){status.setText("創作ZIP已交接；手機無法開啟Chrome。尚未上傳或送審。");}
            });
        });
    }
    /** Resume uses only the installed Chrome launcher component, no destination
     * URL, credentials, extras or URI grants; existing page is not trusted. */
    static Intent creativeBrowserIntent(Intent chromeLauncher,boolean resume){
        if(!resume)return new Intent(Intent.ACTION_VIEW,Uri.parse(FormAssistPolicy.MANAGER_ENTRY)).setPackage(FormAssistPolicy.CHROME);
        if(chromeLauncher==null||chromeLauncher.getComponent()==null
                ||!FormAssistPolicy.CHROME.equals(chromeLauncher.getComponent().getPackageName()))return null;
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(chromeLauncher.getComponent()).setPackage(FormAssistPolicy.CHROME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }
    private void chooseDestination(){
        if(!eligible())return;exportName=previewName;exportCount=previewCount;awaiting=true;controls();
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_TITLE,"StickerHeart-"+exportCount+"-draft.zip");
        try{startActivityForResult(intent,EXPORT);}
        catch(RuntimeException e){awaiting=false;exportName=null;status.setText("手機未提供檔案另存工具；私密預覽保留");controls();}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(request!=EXPORT||!awaiting)return;
        awaiting=false;String name=exportName;int count=exportCount;exportName=null;
        if(result!=RESULT_OK||data==null||data.getData()==null||!"content".equals(data.getData().getScheme())){
            status.setText("未另存，私密預覽及原始素材保留");controls();if(thumbnails.isEmpty()&&previewName!=null)restorePreview();return;
        }
        Uri uri=data.getData();busy=true;controls();status.setText("正在另存並驗證 ZIP 檔案…");
        worker.execute(()->{
            String message;
            try{
                File file=CreativeStaticPack.exact(folder,name);CreativeStaticPack.verify(file,count);
                String digest=CreativeStaticPack.digest(file);
                try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                    if(out==null)throw new IOException("destination unavailable");CreativeStaticPack.copyVerified(file,count,out);
                }
                try(InputStream in=getContentResolver().openInputStream(uri)){
                    if(in==null||!digest.equals(CreativeStaticPack.digest(in)))throw new IOException("destination readback");
                    message="另存 ZIP 成功，已逐位元核對；尚未上傳或送審";
                }catch(IOException|RuntimeException e){message="已寫入檔案，但目的端無法核對完整性；請勿直接送審";}
            }catch(IOException|RuntimeException e){message="另存未完成；原始素材及私密預覽保留";}
            final String outcome=message;
            runOnUiThread(()->{if(closed)return;busy=false;status.setText(outcome);controls();if(thumbnails.isEmpty()&&previewName!=null)restorePreview();});
        });
    }
    @Override protected void onResume(){super.onResume();resumed=true;controls();if(autoPreview){autoPreview=false;generate();}}
    @Override protected void onPause(){persistDraft(false);resumed=false;if(aiRevisionDialog!=null)aiRevisionDialog.dismiss();controls();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);out.putString("draftId",draftId);out.putBoolean("draftDirty",draftDirty);out.putBoolean("draftSaved",draftSaved);out.putString("defaultSource",source);out.putString("captions",captions.getText().toString());out.putString("previewName",previewName);
        out.putString("previewText",previewText);out.putString("previewPlan",previewPlan);Bundle saved=new Bundle();for(Map.Entry<String,String> e:overrides.entrySet())saved.putString(e.getKey(),e.getValue());out.putBundle("overrides",saved);out.putInt("previewCount",previewCount);out.putString("exportName",exportName);out.putInt("exportCount",exportCount);out.putBoolean("awaiting",awaiting);
    }
    @Override public void onBackPressed(){
        if(busy||awaiting){status.setText("正在處理 ZIP，請等候；原始素材保留");return;}
        if(persistDraft(false)){finish();return;}
        new AlertDialog.Builder(this).setTitle("本次草稿未保存").setMessage("先前保存的草稿與原始素材仍保留。離開會失去本次未保存編輯。").setNegativeButton("繼續編輯",null).setPositiveButton("仍要返回",(d,w)->finish()).show();
    }
    @Override protected void onDestroy(){closed=true;draftHandler.removeCallbacks(delayedSave);if(sourceDialog!=null)sourceDialog.dismiss();if(productDialog!=null)productDialog.dismiss();if(aiRevisionDialog!=null)aiRevisionDialog.dismiss();clearGallery();worker.shutdown();super.onDestroy();}
}


