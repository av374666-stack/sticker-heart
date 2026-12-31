package tw.stickerheart.verification;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.widget.*;
import java.util.function.BooleanSupplier;

/** Exact previously reviewed local product; no automatic official writes or new approval. */
final class CreativeProductQuickResume {
    private CreativeProductQuickResume(){}
    static boolean matches(CreativeProductDetails details,String draft,String pack,int count,boolean knownAi){
        return details!=null&&details.matches(draft,pack,count)&&(!knownAi||details.ai==CreativeProductDetails.AI_USED);
    }
    static final String CONSENT="我已核對目前作品及使用權，並確認 Chrome 是本商品的正確 LINE 草稿頁；只交接同一 ZIP 15分鐘，不自動上傳、送審或販售。";
    static AlertDialog create(Activity activity,CreativeProductDetails details,String kind,
        BooleanSupplier current,Runnable resume,Runnable edit){
        ScrollView scroll=new ScrollView(activity);LinearLayout panel=new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);int pad=(int)(16*activity.getResources().getDisplayMetrics().density);
        panel.setPadding(pad,pad,pad,pad);scroll.addView(panel);
        TextView notice=new TextView(activity);notice.setTextSize(20);
        notice.setText("已核對相同作品："+kind+" "+details.count+"張\nAI申報："+(details.ai==CreativeProductDetails.AI_USED?"有使用 AI":"未使用 AI")+"\n不重新填寫資料或建立新商品。");panel.addView(notice);
        TextView warning=new TextView(activity);warning.setTextSize(18);
        field(activity,panel,"商品標題",details.title,warning,current);
        field(activity,panel,"商品說明",details.description,warning,current);
        field(activity,panel,"版權聲明",details.copyright,warning,current);
        CheckBox consent=new CheckBox(activity);consent.setText(CONSENT);consent.setTextSize(20);panel.addView(consent);panel.addView(warning);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("續接已存"+kind+"販售").setView(scroll)
            .setNegativeButton("取消",null).setNeutralButton("編輯資料／首次販售",null)
            .setPositiveButton("確認續接 Chrome",null).create();
        dialog.setOnShowListener(d->{
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{dialog.dismiss();new android.os.Handler(android.os.Looper.getMainLooper()).post(edit);});
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!current.getAsBoolean()){warning.setText("作品、資料或既有販售狀態已改變；未交接，請重新核對。");return;}
            if(!consent.isChecked()){warning.setText("請本人先核對使用權及正確 LINE 草稿。");return;}
            dialog.dismiss();resume.run();
            });
        });return dialog;
    }
    private static void field(Activity a,LinearLayout panel,String name,String value,TextView warning,BooleanSupplier current){
        TextView label=new TextView(a);label.setTextSize(20);label.setText(name+"：\n"+value);panel.addView(label);
        Button copy=new Button(a);copy.setText("複製"+name);copy.setTextSize(20);panel.addView(copy);
        copy.setOnClickListener(v->{
            if(!current.getAsBoolean()){warning.setText("作品或資料已改變，未複製。");return;}
            try{android.content.ClipboardManager clipboard=(android.content.ClipboardManager)a.getSystemService(Context.CLIPBOARD_SERVICE);
                if(clipboard==null)throw new IllegalStateException("clipboard");
                clipboard.setPrimaryClip(ClipData.newPlainText(name,value));warning.setText("已複製"+name+"，請貼至正確官方欄位。");
            }catch(RuntimeException e){warning.setText("複製未完成；原資料保留。");}
        });
    }
}
