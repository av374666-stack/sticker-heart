package tw.stickerheart

import android.content.Context
import android.content.Intent
import android.content.ClipData
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** Call off the UI thread after user selects a document using ACTION_OPEN_DOCUMENT.
 * ZIP content validation and user authorization are separate mandatory gates.
 */
class PrivateZipBridge(private val context: Context) {
    data class Imported(val file: File, val sha256: String)
    fun importZip(uri: Uri): Imported {
        require(uri.scheme == "content")
        val dir = File(context.cacheDir, "private-zips").apply { mkdirs() }
        val target = File(dir, UUID.randomUUID().toString() + ".zip")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open document")
            input.use { source ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        val n = source.read(buffer)
                        if (n < 0) break
                        total += n
                        require(total < 60000000L) { "ZIP too large" }
                        digest.update(buffer, 0, n)
                        output.write(buffer, 0, n)
                    }
                    require(total > 0)
                }
            }
            return Imported(target, digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) })
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }
    // Only invoke after independent ZIP validation and explicit user approval.
    fun shareIntent(imported: Imported): Intent {
        val root = File(context.cacheDir, "private-zips").canonicalFile
        require(imported.file.canonicalFile.parentFile == root && imported.file.isFile)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".privatezip", imported.file)
        return Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("Private ZIP", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, "選擇可信任的接收端")
    }
    fun discard(imported: Imported) {
        require(imported.file.canonicalFile.parentFile == File(context.cacheDir, "private-zips").canonicalFile)
        imported.file.delete()
    }
}
