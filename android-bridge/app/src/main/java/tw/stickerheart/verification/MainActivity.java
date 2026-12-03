package tw.stickerheart.verification;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import java.io.*;
import androidx.core.content.FileProvider;
import android.widget.*;
import androidx.fragment.app.FragmentActivity;
import androidx.biometric.BiometricPrompt;
import androidx.biometric.BiometricManager;
import androidx.core.content.ContextCompat;
public class MainActivity extends FragmentActivity {
    private TextView status;
    private long authorizedUntil;
    private static final long AUTH_WINDOW_MS=60000L;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        purgeExpiredZips();
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32,64,32,32);
        status = new TextView(this);
        status.setTextSize(28);
        status.setText("StickerBridge 安全驗證測試版");
        layout.addView(status);
        Button button = new Button(this);
        button.setTextSize(28);
        button.setText("本機生物辨識");
        layout.addView(button);
        Button pick = new Button(this);
        pick.setTextSize(28);
        pick.setText("授權後選擇私密 ZIP");
        layout.addView(pick);
        pick.setOnClickListener(v -> {
            if (authorizedUntil==0 || android.os.SystemClock.elapsedRealtime()>=authorizedUntil) { status.setText("請先完成本機授權"); return; }
            authorizedUntil=0;
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            startActivityForResult(i,42);
        });
        Button line=new Button(this);
        line.setTextSize(28);
        line.setText("LINE 官方管理頁");
        layout.addView(line);
        line.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://creator.line.me/"))));
        setContentView(layout);
        button.setOnClickListener(v -> {
            authorizedUntil=0;
            int mode = BiometricManager.Authenticators.BIOMETRIC_STRONG;
            if (BiometricManager.from(this).canAuthenticate(mode) != BiometricManager.BIOMETRIC_SUCCESS) {
                status.setText("裝置未提供可用的強生物辨識"); return;
            }
            BiometricPrompt prompt = new BiometricPrompt(this, ContextCompat.getMainExecutor(this), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) { authorizedUntil=android.os.SystemClock.elapsedRealtime()+AUTH_WINDOW_MS; status.setText("本機授權成功，尚未登入 LINE"); }
                @Override public void onAuthenticationError(int code, CharSequence message) { authorizedUntil=0; status.setText("授權未完成：" + message); }
                @Override public void onAuthenticationFailed() { authorizedUntil=0; status.setText("辨識未成功"); }
            });
            prompt.authenticate(new BiometricPrompt.PromptInfo.Builder().setTitle("本機安全驗證").setAllowedAuthenticators(mode).setNegativeButtonText("取消").build());
        });
    }
    private void purgeExpiredZips() {
        File dir=new File(getCacheDir(),"private-zips");
        File[] files=dir.listFiles();
        if(files==null)return;
        long cutoff=System.currentTimeMillis()-24L*60*60*1000;
        for(File f:files) {
            if(f.isFile() && f.getName().startsWith("sticker-") && f.getName().endsWith(".zip") && f.lastModified()<cutoff) {
                try { revokeUriPermission(FileProvider.getUriForFile(this,getPackageName()+".privatezip",f),Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch(Exception ignored) {}
                f.delete();
            }
        }
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request!=42 || result!=RESULT_OK || data==null || data.getData()==null) return;
        purgeExpiredZips();
        Uri input=data.getData();
        new Thread(() -> {
            File file=null;
            try {
                File dir=new File(getCacheDir(),"private-zips");
                if(!dir.exists() && !dir.mkdirs()) throw new IOException("Cache unavailable");
                file=File.createTempFile("sticker-", ".zip",dir);
                try(InputStream in=getContentResolver().openInputStream(input); OutputStream out=new FileOutputStream(file)){
                    if(in==null) throw new IOException("Missing input");
                    byte[] b=new byte[8192]; long total=0; int n;
                    while((n=in.read(b))!=-1){total+=n;if(total>100L*1024*1024)throw new IOException("ZIP too large");out.write(b,0,n);}
                }
                try (InputStream check=new FileInputStream(file)) { ZipPolicy.validate(check); }
                Uri uri=FileProvider.getUriForFile(this,getPackageName()+".privatezip",file);
                runOnUiThread(() -> {
                    Intent share=new Intent(Intent.ACTION_SEND);
                    share.setType("application/zip");
                    share.putExtra(Intent.EXTRA_STREAM,uri);
                    share.setClipData(android.content.ClipData.newRawUri("private ZIP",uri));
                    share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    status.setText("本機預檢完成；請僅選擇可信任的接收端，尚未送審");
                    startActivity(Intent.createChooser(share,"選擇可信任的私密接收端"));
                });
            } catch(Exception e) {
                if(file!=null)file.delete();
                runOnUiThread(() -> status.setText("ZIP 未通過安全檢查"));
            }
        }).start();
    }
}
