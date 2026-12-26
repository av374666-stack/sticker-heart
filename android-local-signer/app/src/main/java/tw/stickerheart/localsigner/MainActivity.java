package tw.stickerheart.localsigner;

import android.app.*;import android.content.*;import android.net.Uri;import android.os.*;import android.provider.Settings;import android.text.InputType;import android.view.*;import android.widget.*;import java.io.*;import java.util.Arrays;

/** Signing is only locally initiated after device credential confirmation. No exported signing IPC. */
public final class MainActivity extends Activity {
    private static final int AUTH=31, EXPORT=32, RESTORE=33, INSTALL=34;
    private final java.util.concurrent.ExecutorService worker=java.util.concurrent.Executors.newSingleThreadExecutor();
    private KeyVault vault;private TextView status;private Button main,restore;private boolean busy;private Uri restoreUri;private int action;
    @Override public void onCreate(Bundle b){super.onCreate(b);vault=new KeyVault(this);if(b!=null){action=b.getInt("action");restoreUri=b.getParcelable("restoreUri");}LinearLayout column=new LinearLayout(this);column.setOrientation(LinearLayout.VERTICAL);column.setPadding(24,32,24,24);ScrollView scroll=new ScrollView(this);scroll.addView(column);setContentView(scroll);TextView title=new TextView(this);title.setText("StickerBridge 安全更新");title.setTextSize(30);column.addView(title);status=new TextView(this);status.setTextSize(21);column.addView(status);main=new Button(this);main.setTextSize(23);main.setMinHeight(100);column.addView(main);restore=new Button(this);restore.setTextSize(20);restore.setMinHeight(84);restore.setText("恢復既有加密簽章");column.addView(restore);main.setOnClickListener(v->authenticate(vault.exists()?2:vault.hasDraft()?4:1));restore.setOnClickListener(v->authenticate(3));refresh("永久簽章只存在您的手機。舊版與原始貼圖不會刪除。");}
    private void refresh(String msg){status.setText(msg);boolean exists=vault.exists();main.setText(exists?"檢查並安全更新":vault.hasDraft()?"繼續儲存加密備份":"建立固定簽章");main.setEnabled(!busy);restore.setVisibility(exists||vault.hasDraft()?View.GONE:View.VISIBLE);restore.setEnabled(!busy);}
    private void authenticate(int a){if(busy)return;KeyguardManager km=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);if(!km.isDeviceSecure()){refresh("請先使用手機原有的螢幕鎖定安全設定。未建立或簽署任何檔案。");return;}Intent i=km.createConfirmDeviceCredentialIntent("StickerBridge 本機安全授權","僅用於手機上的固定簽章或更新，不會登入 GitHub 或 LINE。");if(i==null){refresh("無法啟動本機安全確認");return;}action=a;startActivityForResult(i,AUTH);}
    private void password(boolean recovering){LinearLayout fields=new LinearLayout(this);fields.setOrientation(LinearLayout.VERTICAL);EditText pass=new EditText(this);pass.setHint("至少 16 字元的復原密語");pass.setSingleLine(true);pass.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);fields.addView(pass);EditText again=new EditText(this);again.setHint("再確認一次");again.setSingleLine(true);again.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);if(!recovering)fields.addView(again);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);AlertDialog passwordDialog=new AlertDialog.Builder(this).setTitle(recovering?"恢復簽章":"一次設定加密備份").setMessage("密語只在手機使用，請另外安全保存；遺失密語及手機將無法延續同簽章。不要傳到聊天。" ).setView(fields).setNegativeButton("取消",(d,w)->{pass.setText("");again.setText("");}).setPositiveButton("確認",(d,w)->{char[] a=chars(pass),b=chars(again);pass.setText("");again.setText("");if(a.length<16||a.length>256||(!recovering&&!Arrays.equals(a,b))){Arrays.fill(a,'\0');Arrays.fill(b,'\0');refresh("復原密語過短或兩次不同，沒有建立簽章。");return;}Arrays.fill(b,'\0');if(recovering)recover(a);else prepare(a);}).create();passwordDialog.setOnDismissListener(dialog->getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE));passwordDialog.show();if(passwordDialog.getWindow()!=null)passwordDialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);}
    private static char[] chars(EditText e){char[] c=new char[e.length()];e.getText().getChars(0,c.length,c,0);return c;}
    private void run(String msg,Work w){busy=true;refresh(msg);worker.execute(()->{try{w.run();}catch(Exception e){runOnUiThread(()->{busy=false;refresh("安全拒絕或暫時失敗。既有資料不變。\n"+safeMessage(e));});}});}
    private static String safeMessage(Exception e){if(e instanceof SecurityException)return "來源、版本或簽章未通過安全檢查。";return "請確認網路、加密備份及手機儲存空間。";}
    private interface Work{void run()throws Exception;}
    private void prepare(char[] pass){
        run("正在建立永久簽章與加密備份…",()->{
            try{
                if(vault.exists()||vault.hasDraft())throw new SecurityException();
                try{getPackageManager().getPackageInfo(ReleaseSigner.PACKAGE,0);throw new SecurityException("Restore required");}
                catch(android.content.pm.PackageManager.NameNotFoundException allowed){}
                KeyVault.Identity k=KeyVault.generate();byte[] backup=KeyVault.backup(k,pass);
                if(!k.pin().equals(KeyVault.recover(backup,pass).pin()))throw new SecurityException("Backup recovery verification failed");
                vault.stage(k,backup);
                KeyVault.Draft read=vault.readDraft();
                if(!k.pin().equals(read.identity.pin())||!java.security.MessageDigest.isEqual(backup,read.backup))throw new SecurityException("Pending vault verification failed");
                runOnUiThread(()->{busy=false;chooseBackup();});
            }finally{Arrays.fill(pass,'\0');}
        });
    }
    private void chooseBackup(){
        if(!vault.hasDraft()||vault.exists()){refresh("沒有待儲存的簽章備份。");return;}
        refresh("已準備加密備份，請儲存至您自己的安全位置。完成後才會啟用簽章。");
        Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("application/octet-stream");i.putExtra(Intent.EXTRA_TITLE,"StickerBridge-private-recovery.sbr");startActivityForResult(i,EXPORT);
    }
    private void save(Uri uri){
        run("核對加密備份…",()->{
            if(!"content".equals(uri.getScheme()))throw new SecurityException("Unexpected backup destination");
            if(!vault.hasDraft()||vault.exists())throw new IOException("Pending backup not available; do not create a replacement");
            KeyVault.Draft p=vault.readDraft();
            try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new IOException("Backup output unavailable");out.write(p.backup);out.flush();}
            byte[] read;try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException("Backup readback unavailable");read=KeyVault.readLimited(in,KeyVault.LIMIT);}
            if(!java.security.MessageDigest.isEqual(p.backup,read))throw new IOException("Backup readback mismatch; retry saving same identity");
            vault.activateDraft(read);
            runOnUiThread(()->{busy=false;refresh("固定簽章已建立，加密備份已驗證。正在取得正式安裝來源…");update();});
        });
    }
    private void recover(char[] pass){Uri uri=restoreUri;restoreUri=null;run("正在恢復既有簽章…",()->{try{if(vault.exists()||vault.hasDraft()||uri==null||!"content".equals(uri.getScheme()))throw new SecurityException();byte[] b;try(InputStream in=getContentResolver().openInputStream(uri)){if(in==null)throw new IOException();b=KeyVault.readLimited(in,KeyVault.LIMIT);}KeyVault.Identity id=KeyVault.recover(b,pass);ReleaseSigner.installedVersion(this,id);vault.saveNew(id);runOnUiThread(()->{busy=false;refresh("已恢復原固定簽章。" );});}finally{Arrays.fill(pass,'\0');}});}
    private void update(){run("正在向官方 GitHub 專案取得已測試版本…",()->{if(!vault.exists())throw new SecurityException();KeyVault.Identity k=vault.load();GithubRelease r=GithubRelease.latest();long previous=ReleaseSigner.installedVersion(this,k);if(r.version<=previous){runOnUiThread(()->{busy=false;refresh("已是最新可驗證版本。" );});return;}File in=new File(getCacheDir(),"unsigned.apk"),out=new File(getCacheDir(),"signed.apk");try{r.download(in);ReleaseSigner.sign(this,in,out,r.sha,r.version,k);
        if(!getSharedPreferences("local-install-proof",MODE_PRIVATE).edit().putLong("target",r.version).putLong("previous",previous).putString("certificate",k.pin()).putString("apk_sha256",ReleaseSigner.sha(out)).putString("source_sha256",r.sha).commit()){out.delete();throw new IOException("Cannot record verified install intent");}}finally{in.delete();}runOnUiThread(()->{busy=false;refresh("正式 APK 已在手機簽章並驗證。版本 "+r.version+"。請確認 Android 系統安裝。" );install();});});}
    private void install(){File f=new File(getCacheDir(),"signed.apk");if(!f.isFile()){refresh("沒有可安裝的已驗證 APK");return;}if(!getPackageManager().canRequestPackageInstalls()){Intent i=new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName()));new AlertDialog.Builder(this).setTitle("Android 一次安裝許可").setMessage("僅由您核准此安全更新工具安裝。這不是 GitHub 或 LINE 授權。可隨時關閉。" ).setNegativeButton("取消",null).setPositiveButton("開啟設定",(d,w)->startActivityForResult(i,INSTALL)).show();return;}Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(Uri.parse("content://"+getPackageName()+".apk/signed.apk"),"application/vnd.android.package-archive");i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(i);}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req==INSTALL){if(getPackageManager().canRequestPackageInstalls())install();else refresh("未核准安裝，檔案未安裝。");return;}if(result!=RESULT_OK){refresh(req==EXPORT?"已取消；已準備的同一簽章仍安全保留，可繼續儲存加密備份。":"已取消，未刪除既有資料。");return;}if(req==AUTH){int a=action;action=0;if(a==1)password(false);else if(a==2)update();else if(a==4)chooseBackup();else if(a==3){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");startActivityForResult(i,RESTORE);}}else if(req==EXPORT&&data!=null&&data.getData()!=null)save(data.getData());else if(req==RESTORE&&data!=null&&data.getData()!=null){restoreUri=data.getData();password(true);}}
    /** Android PackageManager is the authority; signing or starting an installer is not an installed receipt. */
    @Override protected void onResume(){super.onResume();if(status==null||busy)return;android.content.SharedPreferences p=getSharedPreferences("local-install-proof",MODE_PRIVATE);long target=p.getLong("target",0),previous=p.getLong("previous",0);String pin=p.getString("certificate",null);if(target<=0||pin==null)return;try{long actual=ReleaseSigner.installedVersion(this,pin);if(actual==target){refresh((previous>0&&actual>previous?"Android 已核對同一簽章更新":"Android 已核對正式安裝")+"\n版本："+actual+"\n憑證 SHA-256："+pin+"\n原始資料保留及 LINE 官方送審須另行驗收。");}else if(actual<target){refresh("APK 已完成簽章；Android 尚未確認安裝新版。\n已安裝版本："+actual+"；待安裝版本："+target);}else{refresh("偵測到更新的安裝版本；不可冒稱本次安裝回執。" );}}catch(Exception e){refresh("Android 安裝簽章不一致或無法核對；不宣稱安裝完成。" );}}
    @Override protected void onSaveInstanceState(Bundle b){b.putInt("action",action);b.putParcelable("restoreUri",restoreUri);super.onSaveInstanceState(b);}
    @Override protected void onDestroy(){worker.shutdown();super.onDestroy();}
}
