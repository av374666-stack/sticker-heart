package tw.stickerheart.verification;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.speech.*;
import android.text.*;
import android.view.View;
import android.widget.*;
import java.util.*;

/** Explicit user-initiated live on-device dictation, distinct from transcribing a saved audio file. */
public final class CreativeDictationActivity extends Activity {
    static final String INITIAL_TEXT="initialText",RESULT_TEXT="resultText",BASE_TEXT="baseText";
    private static final int MIC=83,BG=0xff101014,TEXT=0xfffff0df;
    private static final int IDLE=0,CHECKING=1,LISTENING=2,FINISHING=3;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private TextView status;
    private EditText result;
    private Button start,stop,use;
    private SpeechRecognizer recognizer;
    private int phase=IDLE,epoch;
    private boolean resumed,closed,available;
    private String baseline="";
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        String initial=getIntent().getStringExtra(INITIAL_TEXT);
        baseline=initial!=null&&initial.length()<=CreativeTextDraft.LIMIT?initial:"";
        String restored=state==null?baseline:state.getString("edited",baseline);
        if(restored==null||restored.length()>CreativeTextDraft.LIMIT)restored=baseline;
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setBackgroundColor(BG);
        int pad=(int)(16*getResources().getDisplayMetrics().density);body.setPadding(pad,pad,pad,pad);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(body);
        scroll.setOnApplyWindowInsetsListener((v,i)->{body.setPadding(pad+i.getSystemWindowInsetLeft(),pad+i.getSystemWindowInsetTop(),pad+i.getSystemWindowInsetRight(),pad+i.getSystemWindowInsetBottom());return i;});
        TextView title=label("本機語音聽寫",28);title.setTextColor(0xffe7bf82);body.addView(title);
        body.addView(label("使用手機已安裝的台灣中文離線模型。這是即時聽寫，不是舊錄音轉文字；不下載模型、不切換雲端。開始後才開啟麥克風。",20));
        start=button("開始本機聽寫");stop=button("停止聽寫");use=button("確認加入辨識文字");
        body.addView(start);body.addView(stop);
        result=new EditText(this);result.setTextColor(TEXT);result.setHintTextColor(0xffd2c3cd);
        result.setTextSize(22);result.setMinLines(5);result.setHint("聽寫文字（可修正）");result.setGravity(android.view.Gravity.TOP);
        result.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        result.setFilters(new InputFilter[]{(source,begin,end,dest,dstart,dend)->{
            if(dest.length()-(dend-dstart)+(end-begin)>CreativeTextDraft.LIMIT){
                if(status!=null)status.setText("超過 12,000 字，原文字保留；請先整理內容");
                return dest.subSequence(dstart,dend);
            }
            return null;
        }});result.setText(restored);body.addView(result);body.addView(use);
        status=label("檢查本機聽寫服務…",20);body.addView(status);setContentView(scroll);
        result.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int count,int after){}
            public void onTextChanged(CharSequence s,int st,int before,int count){controls();}
            public void afterTextChanged(Editable e){}
        });
        start.setOnClickListener(v->begin());
        stop.setOnClickListener(v->stopListening());
        use.setOnClickListener(v->{
            if(!resumed||phase!=IDLE)return;
            String text=result.getText().toString();
            if(text.length()>CreativeTextDraft.LIMIT||text.trim().isEmpty())return;
            setResult(RESULT_OK,new Intent().putExtra(BASE_TEXT,baseline).putExtra(RESULT_TEXT,text));finish();
        });
        available=checkAvailability();
        status.setText(available?"可檢查台灣中文離線模型；按開始後才聽寫":"手機未提供可驗證的本機聽寫服務（需 Android 13 以上）；原音錄音與文字輸入仍可用");
        controls();
    }
    private boolean checkAvailability(){
        if(Build.VERSION.SDK_INT<33)return false;
        try{return SpeechRecognizer.isOnDeviceRecognitionAvailable(this);}catch(RuntimeException e){return false;}
    }
    private TextView label(String text,int size){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(TEXT);v.setPadding(0,12,0,12);return v;}
    private Button button(String text){Button b=new Button(this);b.setText(text);b.setTextSize(24);b.setTextColor(TEXT);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff513044));b.setMinHeight((int)(64*getResources().getDisplayMetrics().density));return b;}
    private void controls(){
        if(start==null||status==null)return;
        start.setEnabled(resumed&&phase==IDLE&&available);stop.setEnabled(resumed&&phase==LISTENING);
        use.setEnabled(resumed&&phase==IDLE&&result.getText().toString().trim().length()>0);
        result.setEnabled(phase==IDLE);
    }
    private boolean active(int token){return !closed&&resumed&&recognizer!=null&&epoch==token&&phase!=IDLE;}
    private Intent request(){
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE,CreativeDictationPolicy.LANGUAGE)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
    }
    private void begin(){
        if(!resumed||phase!=IDLE||!available||Build.VERSION.SDK_INT<33)return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC);return;
        }
        checkModelAndListen();
    }
    @android.annotation.TargetApi(33)
    private void checkModelAndListen(){
        final int token=++epoch;
        phase=CHECKING;status.setText("檢查已安裝的台灣中文離線模型（尚未開啟麥克風）");controls();
        try{
            // No createSpeechRecognizer fallback, no external recognition Intent, no model download.
            recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle params){if(active(token)&&phase==LISTENING)status.setText("正在本機聽寫，請說話");}
                public void onBeginningOfSpeech(){}
                public void onRmsChanged(float rmsdB){}
                public void onBufferReceived(byte[] buffer){}
                public void onEndOfSpeech(){if(active(token)&&phase==LISTENING)finishing(token);}
                public void onError(int error){if(active(token))fail("本機聽寫未完成；原文字保留（錯誤 "+error+"）");}
                public void onResults(Bundle data){
                    if(!active(token)||(phase!=LISTENING&&phase!=FINISHING))return;
                    try{
                        List<String> candidates=data==null?null:data.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        String merged=CreativeDictationPolicy.appendPrimary(result.getText().toString(),candidates);
                        release(false);result.setText(merged);status.setText("本機聽寫已完成；請核對並確認加入");controls();
                    }catch(IllegalArgumentException e){fail("沒有有效結果或超過文字上限；原文字保留");}
                }
                public void onPartialResults(Bundle data){}
                public void onEvent(int eventType,Bundle params){}
            });
            recognizer.checkRecognitionSupport(request(),getMainExecutor(),new RecognitionSupportCallback(){
                public void onSupportResult(RecognitionSupport support){
                    if(!active(token)||phase!=CHECKING)return;
                    if(support==null||!CreativeDictationPolicy.installedTaiwanModel(support.getInstalledOnDeviceLanguages(),support.getOnlineLanguages())){
                        fail("未確認台灣中文離線模型已安裝；不啟動錄音、不下載、不改用雲端");return;
                    }
                    if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
                        fail("麥克風權限已變更；原文字保留");return;
                    }
                    try{
                        phase=LISTENING;status.setText("已確認本機模型，準備聽寫");controls();
                        timeout(token,45000,"聽寫逾時；原文字保留");
                        recognizer.startListening(request());
                    }catch(RuntimeException e){fail("無法啟動本機聽寫；原文字保留");}
                }
                public void onError(int error){if(active(token)&&phase==CHECKING)fail("無法確認本機語言模型；不開啟麥克風");}
            });
            timeout(token,10000,"無法確認本機模型；不開啟麥克風");
        }catch(RuntimeException e){fail("本機聽寫服務不可用；原文字保留");}
    }
    private void timeout(int token,long millis,String message){
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(()->{if(active(token))fail(message);},millis);
    }
    private void finishing(int token){
        phase=FINISHING;status.setText("等待本機最終辨識結果…");controls();
        timeout(token,8000,"本機未回傳最後結果；原文字保留");
    }
    private void stopListening(){
        if(!resumed||phase!=LISTENING||recognizer==null)return;
        int token=epoch;finishing(token);
        try{recognizer.stopListening();}catch(RuntimeException e){fail("本機聽寫已停止；原文字保留");}
    }
    private void release(boolean cancel){
        ++epoch;handler.removeCallbacksAndMessages(null);phase=IDLE;
        SpeechRecognizer prev=recognizer;recognizer=null;
        if(prev!=null){
            if(cancel)try{prev.cancel();}catch(RuntimeException ignored){}
            try{prev.destroy();}catch(RuntimeException ignored){}
        }
    }
    private void fail(String message){release(true);status.setText(message);controls();}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==MIC&&!closed){status.setText(results.length==1&&results[0]==PackageManager.PERMISSION_GRANTED?
            "已授權麥克風；請按開始本機聽寫":"未授權；不開啟麥克風，既有文字及原音保留");controls();}
    }
    @Override protected void onResume(){super.onResume();resumed=true;controls();}
    @Override protected void onPause(){
        resumed=false;
        if(phase!=IDLE){release(true);status.setText("離開畫面已停止聽寫；原文字保留");}
        controls();super.onPause();
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putString("edited",result.getText().toString());}
    @Override public void onBackPressed(){
        if(phase!=IDLE){fail("已停止本機聽寫");return;}
        if(!result.getText().toString().equals(baseline)){
            new AlertDialog.Builder(this).setMessage("未確認的聽寫文字尚未加入創作案件。繼續編輯或放棄？")
                .setNegativeButton("繼續編輯",null).setPositiveButton("放棄",(d,w)->finish()).show();
        }else finish();
    }
    @Override protected void onDestroy(){closed=true;release(true);super.onDestroy();}
}
