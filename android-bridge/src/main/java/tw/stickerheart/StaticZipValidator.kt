package tw.stickerheart

import android.graphics.BitmapFactory
import java.io.File
import java.util.zip.ZipFile
import java.util.zip.CRC32
import java.io.ByteArrayOutputStream

object StaticZipValidator {
    fun validate(file: File, count: Int): Boolean = runCatching {
        require(count in setOf(8,16,24,32,40))
        require(file.length() in 1L until 60000000L)
        val expected = (1..count).map { "%02d.png".format(java.util.Locale.ROOT,it) }.toSet() + setOf("main.png","tab.png")
        val seen = mutableSetOf<String>()
        ZipFile(file).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                require(!entry.isDirectory && entry.name in expected && seen.add(entry.name))
                require(entry.size in 1L..1000000L)
                val out = ByteArrayOutputStream()
                zip.getInputStream(entry).use { input ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        require(out.size() + n <= 1000000)
                        out.write(buf,0,n)
                    }
                }
                val bytes = out.toByteArray()
                require(bytes.size.toLong() == entry.size)
                require(CRC32().apply { update(bytes) }.value == entry.crc)
                require(bytes.size >= 8 && bytes.copyOfRange(0,8).contentEquals(byteArrayOf(137.toByte(),80,78,71,13,10,26,10)))
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
                val w = opts.outWidth
                val h = opts.outHeight
                require(when(entry.name) {
                    "main.png" -> w == 240 && h == 240
                    "tab.png" -> w == 96 && h == 74
                    else -> w in 2..370 && h in 2..320 && w % 2 == 0 && h % 2 == 0
                })
                val bitmap = BitmapFactory.decodeByteArray(bytes,0,bytes.size) ?: error("PNG decode failed")
                bitmap.recycle()
            }
        }
        require(seen == expected)
        true
    }.getOrDefault(false)
}
