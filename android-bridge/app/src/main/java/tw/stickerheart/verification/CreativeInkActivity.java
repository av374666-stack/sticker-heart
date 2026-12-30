package tw.stickerheart.verification;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;

 /** Private handwriting editor; explicit save creates an immutable stroke asset. */
public final class CreativeInkActivity extends Activity {
    static final String ASSET_NAME="creativeInkAsset";
    private static final int BG=0xff101014,TEXT=0xfffff0df,GOLD=0xffe7bf82;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private CreativeAssetStore store;
    private CreativeInkPad pad;
    private TextView status;
    private Button undo,clear,save;
    private boolean ready,busy,dirty,closed;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        store=new CreativeAssetStore(new File(getNoBackupFilesDir(),"creative-case-assets-v1"));
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        int inset=dp(16);content.setPadding(inset,inset,inset,inset);content.setBackgroundColor(BG);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);scroll.addView(content);
        scroll.setOnApplyWindowInsetsListener((v,i)->{
            content.setPadding(inset+i.getSystemWindowInsetLeft(),inset+i.getSystemWindowInsetTop(),inset+i.getSystemWindowInsetRight(),inset+i.getSystemWindowInsetBottom());return i;
        });
        TextView title=label("本機手寫創作",28);title.setTextColor(GOLD);content.addView(title);
        content.addView(label("直接在白色區域書寫或畫圖。保存的是可再編輯的筆畫座標，不會自動上傳或覆寫舊筆跡。",18));
        pad=new CreativeInkPad(this);content.addView(pad,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,dp(320)));
        undo=button("復原一筆");content.addView(undo);clear=button("清空目前筆跡");content.addView(clear);
        save=button("保存可編輯筆跡");content.addView(save);
        status=label("正在載入手寫案件…",18);content.addView(status);setContentView(scroll);
        pad.setListener((edited,message)->{if(edited)dirty=true;update(message);});
        undo.setOnClickListener(v->{if(ready&&!busy)pad.undo();});
        clear.setOnClickListener(v->{if(ready&&!busy&&!pad.drawing()&&pad.snapshot().strokeCount()>0)new AlertDialog.Builder(this)
            .setMessage("清空目前編輯副本？已保存的其他原始筆跡不變。").setNegativeButton("取消",null)
            .setPositiveButton("清空",(d,w)->pad.clear()).show();});
        save.setOnClickListener(v->save());controls();
        if(state!=null&&state.getByteArray("ink")!=null){
            try{pad.load(CreativeInkDocument.decode(new ByteArrayInputStream(state.getByteArray("ink"))));dirty=state.getBoolean("dirty");ready=true;update("已恢復目前編輯筆跡");}
            catch(IOException|RuntimeException error){update("無法恢復目前筆跡；保留既有原件，暫停編輯");}
        }else{
            String name=getIntent().getStringExtra(ASSET_NAME);
            if(name==null){ready=true;update("開始手寫");}
            else worker.execute(()->{
                try{
                    CreativeAssetStore.Asset match=null;
                    for(CreativeAssetStore.Asset asset:store.list())if(asset.kind==CreativeAssetStore.Kind.INK&&asset.name().equals(name)){match=asset;break;}
                    if(match==null)throw new IOException("ink not found");
                    CreativeInkDocument original;
                    try(FileInputStream in=store.openVerified(match)){original=CreativeInkDocument.decode(in);}
                    if(original.strokeCount()==0)throw new IOException("empty ink asset");
                    runOnUiThread(()->{if(!closed){pad.load(original);ready=true;update("原始筆跡已核對；編輯會另存副本");}});
                }catch(IOException|RuntimeException error){runOnUiThread(()->{if(!closed)update("既有筆跡無法核對，保留原件，暫停編輯");});}
            });
        }
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(String text,int size){TextView t=new TextView(this);t.setText(text);t.setTextColor(TEXT);t.setTextSize(size);t.setPadding(0,dp(6),0,dp(6));return t;}
    private Button button(String name){Button b=new Button(this);b.setText(name);b.setTextColor(TEXT);b.setTextSize(24);b.setMinHeight(dp(64));b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff513044));return b;}
    private void controls(){
        boolean enabled=ready&&!busy;pad.setEnabled(enabled);
        boolean actions=enabled&&!pad.drawing()&&pad.snapshot().strokeCount()>0;
        undo.setEnabled(actions);clear.setEnabled(actions);save.setEnabled(actions);
    }
    private void update(String text){controls();status.setText(text+"｜"+pad.snapshot().strokeCount()+" 筆、"+pad.snapshot().pointCount()+" 點");}
    private void save(){
        if(!ready||busy||pad.drawing()||pad.snapshot().strokeCount()==0)return;
        CreativeInkDocument snapshot=pad.snapshot();busy=true;update("保存私密原始筆跡…");
        worker.execute(()->{
            try{
                CreativeAssetStore.Asset asset=store.importOriginal(CreativeAssetStore.Kind.INK,new ByteArrayInputStream(snapshot.encode()),CreativeInkDocument::validateFile);
                runOnUiThread(()->{if(!closed){dirty=false;busy=false;setResult(RESULT_OK,new Intent().putExtra(ASSET_NAME,asset.name()));finish();}});
            }catch(IOException|RuntimeException error){runOnUiThread(()->{if(!closed){busy=false;update("保存未完成，編輯筆跡保留；請檢查案件容量");}});}
        });
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        if(ready)try{out.putByteArray("ink",pad.snapshot().encode());out.putBoolean("dirty",dirty);}
        catch(IOException failure){update("目前筆跡無法暫存，請先保存");}
    }
    @Override public void onBackPressed(){
        if(busy){update("正在保存，請稍候");return;}
        if(dirty)new AlertDialog.Builder(this).setMessage("目前手寫修改尚未保存。離開將放棄編輯副本，已保存原件仍保留。")
            .setNegativeButton("繼續編輯",null).setPositiveButton("離開",(d,w)->finish()).show();
        else finish();
    }
    @Override protected void onDestroy(){closed=true;worker.shutdown();super.onDestroy();}
}
