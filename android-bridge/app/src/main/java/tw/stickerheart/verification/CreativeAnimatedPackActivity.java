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

/** Private preview and explicit export for a distinct animated product. No official handoff. */
public final class CreativeAnimatedPackActivity extends Activity {
    static final String SOURCE="verifiedStaticPreview",COUNT="stickerCount";
    private static final int EXPORT=87;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Button generate,play,export;
    private Spinner select;
    private ImageView image;
    private TextView status;
    private File sourceFolder,folder;
    private String sourceName,packName,exportName;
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
        status=label("尚未產生。原始素材、靜態草稿及四套官方貼圖不變。",20);body.addView(status);setContentView(scroll);
        generate.setOnClickListener(v->build());play.setOnClickListener(v->startPlayback());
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
    @Override protected void onDestroy(){closed=true;clearFrames();worker.shutdown();super.onDestroy();}
}
