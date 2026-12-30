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
    static final String ASSET_NAME="visualSource",DRAFT="captionDraft";
    private static final int EXPORT=84,BG=0xff101014,TEXT=0xfffff0df;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private TextView status;
    private EditText captions;
    private Button render,export;
    private LinearLayout gallery;
    private File folder;
    private CreativeAssetStore store;
    private String source,previewName,previewText,exportName;
    private int previewCount,exportCount;
    private List<Bitmap> thumbnails=Collections.emptyList();
    private boolean resumed,closed,busy,awaiting;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        folder=new File(getCacheDir(),"creative-static-preview-v1");
        store=new CreativeAssetStore(new File(getNoBackupFilesDir(),"creative-case-assets-v1"));
        source=getIntent().getStringExtra(ASSET_NAME);
        String initial=getIntent().getStringExtra(DRAFT);
        if(initial==null||initial.length()>CreativeStaticPack.MAX_INPUT)initial="";
        if(state!=null){
            initial=state.getString("captions",initial);previewName=state.getString("previewName");previewText=state.getString("previewText");
            previewCount=state.getInt("previewCount");exportName=state.getString("exportName");exportCount=state.getInt("exportCount");awaiting=state.getBoolean("awaiting");
        }
        if(initial==null||initial.length()>CreativeStaticPack.MAX_INPUT)initial="";
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setBackgroundColor(BG);
        int pad=(int)(16*getResources().getDisplayMetrics().density);body.setPadding(pad,pad,pad,pad);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(body);
        scroll.setOnApplyWindowInsetsListener((v,i)->{body.setPadding(pad+i.getSystemWindowInsetLeft(),pad+i.getSystemWindowInsetTop(),pad+i.getSystemWindowInsetRight(),pad+i.getSystemWindowInsetBottom());return i;});
        TextView title=label("製作靜態貼圖草稿",28);title.setTextColor(0xffe7bf82);body.addView(title);
        body.addView(label(source==null?"純文字貼圖｜每行一款，8／16／24／32／40 款、每款最多24字、不可重複。":
            "選取的原始圖片／手寫筆跡搭配文字｜每行一款，8／16／24／32／40 款、每款最多24字。照片不會自動去背。",20));
        captions=new EditText(this);captions.setTextColor(TEXT);captions.setHintTextColor(0xffd2c3cd);captions.setTextSize(22);
        captions.setHint("每行輸入自己創作的一句文字");captions.setMinLines(6);captions.setGravity(android.view.Gravity.TOP);
        captions.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        captions.setFilters(new InputFilter[]{(s,b,e,d,ds,de)->{
            if(d.length()-(de-ds)+(e-b)>CreativeStaticPack.MAX_INPUT){if(status!=null)status.setText("文字超限，保留既有內容");return d.subSequence(ds,de);}return null;
        }});captions.setText(initial);body.addView(captions);
        render=button("產生貼圖並預覽");export=button("另存已檢查 ZIP");body.addView(render);body.addView(export);
        status=label("尚未產生貼圖。僅限您有權使用的素材；不是 AI 自動繪圖或官方審核。",20);body.addView(status);
        gallery=new LinearLayout(this);gallery.setOrientation(LinearLayout.VERTICAL);body.addView(gallery);setContentView(scroll);
        captions.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int b,int c){
                if(!s.toString().equals(previewText)){previewName=null;previewText=null;previewCount=0;clearGallery();status.setText("文字已變更，請重新產生及預覽");}
                controls();
            }
            public void afterTextChanged(Editable e){}
        });
        render.setOnClickListener(v->generate());
        export.setOnClickListener(v->{
            if(!eligible())return;
            new AlertDialog.Builder(this).setTitle("確認素材使用權")
                .setMessage("確認這些文字及圖像是自己創作或已取得必要授權。另存的是靜態貼圖 ZIP 草稿，不會上傳、送審或開始販售。")
                .setNegativeButton("取消",null).setPositiveButton("確認另存",(d,w)->chooseDestination()).show();
        });
        controls();
        if(!awaiting&&previewName!=null&&initial.equals(previewText))restorePreview();
    }
    private TextView label(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(TEXT);t.setPadding(0,12,0,12);return t;}
    private Button button(String s){Button b=new Button(this);b.setText(s);b.setTextSize(24);b.setTextColor(TEXT);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff513044));b.setMinHeight((int)(64*getResources().getDisplayMetrics().density));return b;}
    private boolean eligible(){return resumed&&!busy&&!awaiting&&previewName!=null&&previewText!=null&&previewText.equals(captions.getText().toString())&&!thumbnails.isEmpty();}
    private void controls(){
        render.setEnabled(resumed&&!busy&&!awaiting);export.setEnabled(eligible());captions.setEnabled(!busy&&!awaiting);
    }
    private Bitmap loadSource()throws IOException{
        if(source==null)return null;
        if(!source.matches("(image|ink)-[0-9a-f]{64}\\.asset"))throw new IOException("invalid source");
        for(CreativeAssetStore.Asset asset:store.list()){
            if(!source.equals(asset.name()))continue;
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
        previewName=null;previewText=null;previewCount=0;clearGallery();busy=true;controls();status.setText("本機製作 PNG、ZIP 與完整規格檢查…");
        worker.execute(()->{
            Bitmap bitmap=null;
            try{
                bitmap=loadSource();File file=CreativeStaticPack.build(folder,bitmap,labels);
                List<Bitmap> images=CreativeStaticPack.previews(file,labels.size());present(file.getName(),text,labels.size(),images);
            }catch(IOException|RuntimeException e){failed("無法產生合規尺寸的草稿；原始素材及文字保留。請核對圖像及文字。");}
            finally{if(bitmap!=null)bitmap.recycle();}
        });
    }
    private void restorePreview(){
        String name=previewName,text=previewText;int count=previewCount;busy=true;controls();
        worker.execute(()->{
            try{File file=CreativeStaticPack.exact(folder,name);List<Bitmap> images=CreativeStaticPack.previews(file,count);present(name,text,count,images);}
            catch(IOException|RuntimeException e){failed("先前暫存預覽已失效；可重新產生，原始資料保留");}
        });
    }
    private void present(String name,String text,int count,List<Bitmap> images){
        runOnUiThread(()->{
            if(closed){for(Bitmap b:images)b.recycle();return;}
            clearGallery();thumbnails=images;previewName=name;previewText=text;previewCount=count;busy=false;
            LinearLayout row=null;
            for(int i=0;i<images.size();i++){
                if(i%2==0){row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);gallery.addView(row);}
                LinearLayout tile=new LinearLayout(this);tile.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1);cell.setMargins(3,3,3,3);row.addView(tile,cell);
                tile.addView(label(i<count?String.format(Locale.ROOT,"貼圖 %02d",i+1):i==count?"主要圖片":"聊天室標籤",18));
                ImageView image=new ImageView(this);image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setBackgroundColor(0xffc9c9c9);image.setImageBitmap(images.get(i));tile.addView(image,new LinearLayout.LayoutParams(-1,(int)(134*getResources().getDisplayMetrics().density)));
            }
            status.setText("已實際產生 "+count+" 張貼圖＋主圖／標籤圖；PNG尺寸、張數、ZIP完整性通過。內容、權利及官方審核仍待確認。");controls();
        });
    }
    private void failed(String message){
        runOnUiThread(()->{if(closed)return;busy=false;awaiting=false;previewName=null;previewText=null;previewCount=0;clearGallery();status.setText(message);controls();});
    }
    private void clearGallery(){gallery.removeAllViews();for(Bitmap b:thumbnails)if(!b.isRecycled())b.recycle();thumbnails=Collections.emptyList();}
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
    @Override protected void onResume(){super.onResume();resumed=true;controls();}
    @Override protected void onPause(){resumed=false;controls();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);out.putString("captions",captions.getText().toString());out.putString("previewName",previewName);
        out.putString("previewText",previewText);out.putInt("previewCount",previewCount);out.putString("exportName",exportName);out.putInt("exportCount",exportCount);out.putBoolean("awaiting",awaiting);
    }
    @Override public void onBackPressed(){
        if(busy||awaiting){status.setText("正在處理 ZIP，請等候；原始素材保留");return;}finish();
    }
    @Override protected void onDestroy(){closed=true;clearGallery();worker.shutdown();super.onDestroy();}
}
