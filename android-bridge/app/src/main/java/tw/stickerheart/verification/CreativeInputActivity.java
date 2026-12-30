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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Independent private native creative input. Never touches LINE, an approved ZIP, or a signing key. */
public final class CreativeInputActivity extends Activity {
    private static final int PICK_IMAGE=71;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private EditText draft,ocr;
    private TextView status;
    private Button choose,merge,save;
    private boolean busy,closed,loaded;
    private String saved="";
    private AtomicFile file;
    private static final int BG=0xff101014,TEXT=0xfffff0df,GOLD=0xffe7bf82;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        file=new AtomicFile(new File(getNoBackupFilesDir(),"creative-text-v1.txt"));
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(16*getResources().getDisplayMetrics().density);
        content.setPadding(pad,pad,pad,pad);content.setBackgroundColor(BG);
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(BG);scroll.setFillViewport(true);scroll.addView(content);
        TextView title=label("AI 本機創作文字",28);title.setTextColor(GOLD);content.addView(title);
        content.addView(label("選擇照片或手寫圖片，離線辨識文字。先核對辨識結果，再加入創作草稿。原始檔案不變。",18));
        draft=editor("創作草稿");content.addView(draft);
        choose=button("照片／筆跡圖片辨識");content.addView(choose);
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
        if(state!=null)ocr.setText(state.getString("ocr",""));
        if(!loaded)status.setText("原草稿無法讀取；保留原檔，暫停保存");
        choose.setOnClickListener(v->{
            if(busy)return;
            if(ocr.length()>0)new AlertDialog.Builder(this).setMessage("目前辨識文字尚未加入草稿。是否選擇另一張圖片？只有成功辨識才取代目前結果。")
                .setNegativeButton("取消",null).setPositiveButton("選擇",(d,w)->pick()).show();
            else pick();
        });
        merge.setOnClickListener(v->{
            try{
                if(ocr.length()==0){status.setText("沒有可加入的辨識文字");return;}
                draft.setText(CreativeTextDraft.merge(draft.getText().toString(),ocr.getText().toString()));
                ocr.setText("");status.setText("已加入創作草稿，尚未保存");
            }catch(IllegalArgumentException over){status.setText("超過 12,000 字元；兩份文字均保留，請先整理。");}
        });
        save.setOnClickListener(v->saveDraft());
        save.setEnabled(loaded);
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
    private void pick(){
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try{startActivityForResult(intent,PICK_IMAGE);}catch(android.content.ActivityNotFoundException missing){status.setText("本機圖片選擇器無法使用");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=PICK_IMAGE||result!=RESULT_OK||data==null||busy)return;
        Uri uri=data.getData();
        if(uri==null||!"content".equals(uri.getScheme())){status.setText("無法讀取選定圖片");return;}
        busy=true;choose.setEnabled(false);merge.setEnabled(false);ocr.setEnabled(false);status.setText("本機辨識中…");
        worker.execute(()->{
            try(InputStream in=getContentResolver().openInputStream(uri)){
                Bitmap bitmap=LocalCreativeOcr.decode(in);
                LocalCreativeOcr.recognize(bitmap).addOnCompleteListener(task->{
                    if(closed)return;
                    if(task.isSuccessful()&&!task.getResult().trim().isEmpty()&&task.getResult().length()<=CreativeTextDraft.LIMIT){
                        ocr.setText(task.getResult());
                        complete("辨識完成，請核對文字；手寫或混合語言可能不準確。");
                    }else complete("未取得可用文字，舊結果及原圖均保留。");
                });
            }catch(IOException|RuntimeException error){runOnUiThread(()->{if(!closed)complete("圖片無法辨識（最多 16 MiB），舊結果及原圖保留。");});}
        });
    }
    private void complete(String message){busy=false;choose.setEnabled(true);merge.setEnabled(true);ocr.setEnabled(true);status.setText(message);}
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
    }
    @Override public void onBackPressed(){
        if(busy||!draft.getText().toString().equals(saved)||ocr.length()>0){
            new AlertDialog.Builder(this).setMessage("還有未保存的創作文字或辨識結果。離開將放棄未保存內容，已保存草稿不變。")
                .setNegativeButton("繼續編輯",null).setPositiveButton("離開",(d,w)->finish()).show();
        }else finish();
    }
    @Override protected void onDestroy(){closed=true;worker.shutdown();super.onDestroy();}
}
