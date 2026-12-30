package tw.stickerheart.verification;

import android.Manifest;
import android.app.*;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;

/** Explicit, private on-device capture and preview. No speech recognition or background recording. */
public final class CreativeRecordActivity extends Activity {
    static final String ASSET_NAME="voiceAsset";
    private static final int MIC=81,BG=0xff101014,TEXT=0xfffff0df;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private CreativeVoiceCapture capture;
    private CreativeAssetStore store;
    private CreativeVoiceCapture.Session session;
    private Button start,stop,preview,save,discard;
    private TextView status;
    private MediaPlayer playing;
    private boolean resumed,closed,busy,pending,ready;
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        capture=new CreativeVoiceCapture(new File(getNoBackupFilesDir(),"creative-voice-pending-v1"));
        store=new CreativeAssetStore(new File(getNoBackupFilesDir(),"creative-case-assets-v1"));
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setBackgroundColor(BG);
        int pad=(int)(16*getResources().getDisplayMetrics().density);body.setPadding(pad,pad,pad,pad);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(body);
        scroll.setOnApplyWindowInsetsListener((v,i)->{body.setPadding(pad+i.getSystemWindowInsetLeft(),pad+i.getSystemWindowInsetTop(),pad+i.getSystemWindowInsetRight(),pad+i.getSystemWindowInsetBottom());return i;});
        TextView title=label("本機直接錄音",28);title.setTextColor(0xffe7bf82);body.addView(title);
        body.addView(label("最多 120 秒。離開畫面自動停止；錄音先暫存於手機，按保存才加入案件。未轉錄、未上傳。",20));
        start=button("開始錄音");stop=button("停止錄音");preview=button("預聽原音");save=button("保存至創作案件");discard=button("放棄暫存錄音");
        for(Button b:new Button[]{start,stop,preview,save,discard})body.addView(b);
        status=label("讀取本機暫存錄音…",20);body.addView(status);setContentView(scroll);
        start.setOnClickListener(v->begin());stop.setOnClickListener(v->stopRecording());
        preview.setOnClickListener(v->{if(playing!=null){stopPlaying();status.setText("已停止預聽");}else play();});
        save.setOnClickListener(v->save());discard.setOnClickListener(v->{
            if(!resumed||busy||!pending)return;
            new AlertDialog.Builder(this).setMessage("只放棄未加入案件的暫存錄音，其他資料保留。").setNegativeButton("取消",null)
                .setPositiveButton("放棄",(d,w)->discard()).show();});
        busy=true;controls();worker.execute(()->refresh("可開始本機錄音","有一份尚未保存的錄音，可預聽或保存"));
    }
    private TextView label(String text,int size){TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(TEXT);t.setPadding(0,12,0,12);return t;}
    private Button button(String text){Button b=new Button(this);b.setText(text);b.setTextSize(24);b.setTextColor(TEXT);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff513044));b.setMinHeight((int)(64*getResources().getDisplayMetrics().density));return b;}
    private void controls(){
        start.setEnabled(resumed&&ready&&!busy&&!pending);stop.setEnabled(session!=null);
        preview.setEnabled(resumed&&ready&&!busy&&pending);preview.setText(playing==null?"預聽原音":"停止預聽");
        save.setEnabled(resumed&&ready&&!busy&&pending);discard.setEnabled(resumed&&ready&&!busy&&pending);
    }
    private void refresh(String absent,String present){
        final boolean fresh=capture.hasPending();
        runOnUiThread(()->{if(closed)return;pending=fresh;ready=true;busy=false;session=null;status.setText(fresh?present:absent);controls();});
    }
    private void begin(){
        if(!resumed||busy||!ready||pending)return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC);return;
        }
        stopPlaying();busy=true;CreativeVoiceCapture.Session active=new CreativeVoiceCapture.Session();session=active;
        status.setText("正在啟動錄音；請說話，完成後按停止");controls();
        worker.execute(()->{
            try{capture.capture(getApplicationContext(),active);refresh("沒有錄音","錄音完成。請預聽或保存至創作案件");}
            catch(IOException|RuntimeException e){refresh("錄音未完成（權限、麥克風或錄音過短）；既有素材保留","保留先前暫存錄音，請預聽或保存");}
        });
    }
    private void stopRecording(){if(session!=null){session.requestStop();status.setText("停止錄音並保留有效原音…");}}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==MIC&&!closed)status.setText(results.length==1&&results[0]==PackageManager.PERMISSION_GRANTED?"已授權麥克風，請按開始錄音":"未授權麥克風；仍可使用原音檔匯入");
    }
    private void play(){
        if(!resumed||busy||!pending)return;
        busy=true;controls();worker.execute(()->{
            try{MediaPlayer player=capture.preview();runOnUiThread(()->{
                if(closed||!resumed){player.release();if(!closed){busy=false;controls();}return;}
                playing=player;busy=false;
                player.setOnCompletionListener(done->{if(playing==done){stopPlaying();status.setText("預聽完成");}});
                player.setOnErrorListener((error,what,extra)->{if(playing==error){stopPlaying();status.setText("預聽未完成；原音保留");}return true;});
                try{player.start();status.setText("正在本機預聽");controls();}catch(RuntimeException e){stopPlaying();status.setText("預聽未完成；原音保留");}
            });}catch(IOException|RuntimeException e){refresh("沒有錄音","無法預聽；暫存原音保留");}
        });
    }
    private void save(){
        if(!resumed||busy||!pending)return;
        stopPlaying();busy=true;controls();worker.execute(()->{
            try{CreativeAssetStore.Asset asset=capture.save(store);runOnUiThread(()->{
                if(closed)return;setResult(RESULT_OK,new Intent().putExtra(ASSET_NAME,asset.name()));finish();
            });}catch(IOException|RuntimeException e){refresh("保存未完成","案件容量或讀取受限，暫存錄音保留，可稍後再試");}
        });
    }
    private void discard(){
        if(!resumed||busy||!pending)return;stopPlaying();busy=true;controls();worker.execute(()->{
            try{capture.discard();refresh("已放棄暫存錄音","暫存仍保留");}
            catch(IOException e){refresh("沒有暫存錄音","無法放棄暫存；原音保留");}
        });
    }
    private void stopPlaying(){MediaPlayer p=playing;playing=null;if(p!=null)p.release();if(preview!=null)controls();}
    @Override protected void onResume(){super.onResume();resumed=true;controls();}
    @Override protected void onPause(){resumed=false;if(session!=null)session.requestStop();stopPlaying();controls();super.onPause();}
    @Override public void onBackPressed(){
        if(session!=null){stopRecording();return;}
        if(busy){status.setText("正在處理原音，請稍候");return;}
        finish();
    }
    @Override protected void onDestroy(){closed=true;if(session!=null)session.requestStop();stopPlaying();worker.shutdown();super.onDestroy();}
}
