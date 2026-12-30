package tw.stickerheart.verification;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;

/** User-invoked Android camera handoff. Full output is private; no network or camera permission here. */
public final class CreativeCameraActivity extends Activity {
    static final String ASSET_NAME="cameraAsset",OPEN_NOW="openCameraNow";
    private static final int CAMERA=82,BG=0xff101014,TEXT=0xfffff0df;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private CreativePhotoCapture capture;
    private CreativeAssetStore store;
    private Button take,preview,save,discard,recover;
    private TextView status;
    private String shotName;
    private boolean ready,busy,resumed,closed,awaiting,autoOpen;
    private AlertDialog imageDialog;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        capture=new CreativePhotoCapture(new File(getFilesDir(),CreativePhotoCapture.DIRECTORY));
        store=new CreativeAssetStore(new File(getNoBackupFilesDir(),"creative-case-assets-v1"));
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setBackgroundColor(BG);
        int pad=(int)(16*getResources().getDisplayMetrics().density);body.setPadding(pad,pad,pad,pad);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(body);
        scroll.setOnApplyWindowInsetsListener((v,i)->{body.setPadding(pad+i.getSystemWindowInsetLeft(),pad+i.getSystemWindowInsetTop(),pad+i.getSystemWindowInsetRight(),pad+i.getSystemWindowInsetBottom());return i;});
        TextView title=label("本機直接拍照",28);title.setTextColor(0xffe7bf82);body.addView(title);
        body.addView(label("開啟手機相機，確認拍照後保存原始相片並試行本機辨識。相機只取得一個暫存檔案的權限。",20));
        take=button("開啟相機");preview=button("預覽暫存照片");save=button("保存至創作案件");discard=button("放棄暫存照片");recover=button("恢復相機暫存");
        for(Button b:new Button[]{take,preview,save,discard,recover})body.addView(b);
        status=label("讀取本機拍照暫存…",20);body.addView(status);setContentView(scroll);
        take.setOnClickListener(v->begin());preview.setOnClickListener(v->preview());save.setOnClickListener(v->save());
        recover.setOnClickListener(v->{if(awaiting&&resumed){awaiting=false;autoOpen=false;recoverExisting();}});
        discard.setOnClickListener(v->{if(busy||awaiting||!resumed||shotName==null)return;
            new AlertDialog.Builder(this).setMessage("只放棄尚未加入案件的暫存照片，其他資料保留。").setNegativeButton("取消",null)
                .setPositiveButton("放棄",(d,w)->discard()).show();});
        autoOpen=state==null&&getIntent().getBooleanExtra(OPEN_NOW,false);
        if(state!=null){shotName=state.getString("shotName");awaiting=state.getBoolean("awaiting");}
        if(awaiting&&shotName!=null){busy=true;ready=true;status.setText("等候手機相機返回");controls();}
        else{awaiting=false;load();}
    }
    private TextView label(String text,int size){TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(TEXT);t.setPadding(0,12,0,12);return t;}
    private Button button(String text){Button b=new Button(this);b.setText(text);b.setTextSize(24);b.setTextColor(TEXT);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff513044));b.setMinHeight((int)(64*getResources().getDisplayMetrics().density));return b;}
    private void controls(){
        boolean enabled=resumed&&ready&&!busy&&!awaiting;
        take.setEnabled(enabled&&shotName==null);preview.setEnabled(enabled&&shotName!=null);
        save.setEnabled(enabled&&shotName!=null);discard.setEnabled(enabled&&shotName!=null);
        recover.setEnabled(resumed&&awaiting);recover.setVisibility(awaiting?android.view.View.VISIBLE:android.view.View.GONE);
    }
    private void load(){
        ready=false;busy=true;controls();worker.execute(()->{
            try{
                String name=capture.pending();
                // When recovering without an active camera request, remove old URI grants before making the photo actionable.
                if(name!=null)capture.revoke(this,name);
                loaded(name,name==null?"可開啟手機相機":"有一份暫存照片；可預覽、保存或放棄",true);
            }catch(IOException|RuntimeException e){loaded(null,"無法檢查拍照暫存；保留既有資料",false);}
        });
    }
    private void loaded(String name,String message,boolean valid){
        runOnUiThread(()->{if(closed)return;shotName=name;busy=false;ready=valid;status.setText(message);controls();maybeAutoOpen();});
    }
    private void maybeAutoOpen(){
        if(autoOpen&&resumed&&ready&&!busy&&!awaiting){autoOpen=false;if(shotName==null)begin();}
    }
    private void begin(){
        if(busy||awaiting||!resumed||!ready||shotName!=null)return;
        autoOpen=false;busy=true;controls();worker.execute(()->{
            String name=null;
            try{
                name=capture.create();Intent intent=capture.intent(this,name);String created=name;
                runOnUiThread(()->{
                    if(closed)return;shotName=created;
                    if(!resumed){busy=false;status.setText("相機未開啟；暫存保留，可放棄後重試");controls();return;}
                    awaiting=true;status.setText("請在手機相機確認拍照");controls();
                    try{startActivityForResult(intent,CAMERA);}
                    catch(RuntimeException failure){awaiting=false;autoOpen=false;recoverExisting();}
                });
            }catch(IOException|RuntimeException e){loaded(name,"無法開啟相機；既有暫存保留",true);}
        });
    }
    private void recoverExisting(){load();}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=CAMERA||!awaiting||shotName==null)return;
        String name=shotName;awaiting=false;autoOpen=false;busy=true;controls();
        worker.execute(()->{
            try{
                capture.revoke(this,name);
                if(result!=RESULT_OK){
                    if(capture.size(name)==0){capture.discard(name);loaded(null,"未拍照，原案件保留",true);}
                    else loaded(name,"相機已取消；未自動加入照片，暫存可預覽或放棄",true);
                    return;
                }
                commit(name);
            }catch(IOException|RuntimeException e){loaded(name,"相片未加入；暫存保留，請預覽或重試",true);}
        });
    }
    private void save(){
        if(!resumed||busy||awaiting||shotName==null)return;
        String name=shotName;busy=true;controls();worker.execute(()->{
            try{capture.revoke(this,name);commit(name);}
            catch(IOException|RuntimeException e){loaded(name,"無法保存（格式、容量或讀取受限）；暫存保留",true);}
        });
    }
    private void commit(String name)throws IOException{
        CreativeAssetStore.Asset asset=capture.save(store,name);
        runOnUiThread(()->{if(closed)return;setResult(RESULT_OK,new Intent().putExtra(ASSET_NAME,asset.name()));finish();});
    }
    private void preview(){
        if(!resumed||busy||awaiting||shotName==null)return;
        String name=shotName;busy=true;controls();worker.execute(()->{
            try{
                Bitmap bitmap=capture.preview(name);runOnUiThread(()->{
                    if(closed||!resumed){bitmap.recycle();if(!closed){busy=false;controls();}return;}
                    ImageView image=new ImageView(this);image.setImageBitmap(bitmap);image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    imageDialog=new AlertDialog.Builder(this).setTitle("本機暫存照片").setView(image).setPositiveButton("關閉",null).create();
                    imageDialog.setOnDismissListener(d->{image.setImageDrawable(null);bitmap.recycle();imageDialog=null;});
                    imageDialog.show();busy=false;status.setText("照片可預覽，尚未加入創作案件");controls();
                });
            }catch(IOException|RuntimeException e){loaded(name,"暫存無法預覽（可能無照片或容量超限）",true);}
        });
    }
    private void discard(){
        if(!resumed||busy||awaiting||shotName==null)return;
        String name=shotName;busy=true;controls();worker.execute(()->{
            try{capture.revoke(this,name);capture.discard(name);loaded(null,"暫存照片已放棄",true);}
            catch(IOException|RuntimeException e){loaded(name,"無法放棄；原始暫存保留",true);}
        });
    }
    @Override protected void onResume(){super.onResume();resumed=true;controls();maybeAutoOpen();}
    @Override protected void onPause(){resumed=false;if(imageDialog!=null)imageDialog.dismiss();controls();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);out.putString("shotName",shotName);out.putBoolean("awaiting",awaiting);
    }
    @Override public void onBackPressed(){
        if(busy||awaiting){status.setText(awaiting?"相機未返回；可恢復暫存":"正在處理照片，請稍候");return;}
        finish();
    }
    @Override protected void onDestroy(){closed=true;if(imageDialog!=null)imageDialog.dismiss();worker.shutdown();super.onDestroy();}
}
