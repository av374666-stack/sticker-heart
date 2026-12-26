package tw.stickerheart

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import androidx.core.content.ContextCompat

/** Local approval only; never represents LINE authentication. */
class SaleAuthorization(private val activity: FragmentActivity) {
    fun request(onApproved: () -> Unit, onFailure: (String) -> Unit) {
        val methods = BiometricManager.Authenticators.BIOMETRIC_STRONG
        if (BiometricManager.from(activity).canAuthenticate(methods) != BiometricManager.BIOMETRIC_SUCCESS) {
            onFailure("手機尚未提供可用的強式生物辨識")
            return
        }
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onApproved()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onFailure(errString.toString())
                }
            })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
            .setTitle("私密貼圖販售授權")
            .setSubtitle("僅授權本機素材交接，不代表 LINE 登入")
            .setAllowedAuthenticators(methods)
            .setNegativeButtonText("取消")
            .build())
    }
}
