package tw.stickerheart.verification;
import android.os.Bundle;
import android.widget.*;
import androidx.fragment.app.FragmentActivity;
import androidx.biometric.BiometricPrompt;
import androidx.biometric.BiometricManager;
import androidx.core.content.ContextCompat;
public class MainActivity extends FragmentActivity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32,64,32,32);
        TextView status = new TextView(this);
        status.setTextSize(28);
        status.setText("StickerBridge 安全驗證測試版");
        layout.addView(status);
        Button button = new Button(this);
        button.setTextSize(28);
        button.setText("本機生物辨識");
        layout.addView(button);
        setContentView(layout);
        button.setOnClickListener(v -> {
            int mode = BiometricManager.Authenticators.BIOMETRIC_STRONG;
            if (BiometricManager.from(this).canAuthenticate(mode) != BiometricManager.BIOMETRIC_SUCCESS) {
                status.setText("裝置未提供可用的強生物辨識"); return;
            }
            BiometricPrompt prompt = new BiometricPrompt(this, ContextCompat.getMainExecutor(this), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) { status.setText("本機授權成功，尚未登入 LINE"); }
                @Override public void onAuthenticationError(int code, CharSequence message) { status.setText("授權未完成：" + message); }
                @Override public void onAuthenticationFailed() { status.setText("辨識未成功"); }
            });
            prompt.authenticate(new BiometricPrompt.PromptInfo.Builder().setTitle("本機安全驗證").setAllowedAuthenticators(mode).setNegativeButtonText("取消").build());
        });
    }
}
