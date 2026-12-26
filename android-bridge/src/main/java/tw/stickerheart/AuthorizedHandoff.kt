package tw.stickerheart

import androidx.fragment.app.FragmentActivity
import java.security.MessageDigest
import java.util.concurrent.Executors

/** Native integration foundation. Validation must inspect ZIP entries, not just its hash.
 * Local biometric approval is not a LINE login or submission receipt.
 */
class AuthorizedHandoff(private val activity: FragmentActivity) {
    private val bridge = PrivateZipBridge(activity)
    private val worker = Executors.newSingleThreadExecutor()
    private var busy = false

    fun startStatic(imported: PrivateZipBridge.Imported, count: Int, status: (String) -> Unit) {
        start(imported, { file -> StaticZipValidator.validate(file, count) }, status)
    }

    // Invoke on the main thread; validate is supplied by the native ZIP validator.
    fun start(imported: PrivateZipBridge.Imported, validate: (java.io.File) -> Boolean,
              status: (String) -> Unit) {
        if (busy) return
        busy = true
        worker.execute {
            val valid = runCatching { validate(imported.file) && matches(imported) }.getOrDefault(false)
            activity.runOnUiThread {
                if (!valid || activity.isFinishing || activity.isDestroyed) {
                    busy = false
                    status("素材驗證失敗或畫面已關閉")
                } else SaleAuthorization(activity).request({
                    worker.execute {
                        val unchanged = runCatching { matches(imported) }.getOrDefault(false)
                        activity.runOnUiThread {
                            busy = false
                            if (!unchanged || activity.isFinishing || activity.isDestroyed) {
                                status("素材已變更或畫面已關閉")
                            } else runCatching { activity.startActivity(bridge.shareIntent(imported)) }
                                .onSuccess { status("已開啟安全交接；尚未確認 LINE 收件") }
                                .onFailure { status("無法開啟素材交接") }
                        }
                    }
                }, { busy = false; status(it) })
            }
        }
    }

    private fun matches(imported: PrivateZipBridge.Imported): Boolean {
        val md = MessageDigest.getInstance("SHA-256")
        imported.file.inputStream().use { input ->
            val buf = ByteArray(65536)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total >= 60000000L) return false
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == imported.sha256
    }
}
