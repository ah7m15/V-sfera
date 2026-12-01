package app.vsfera

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.net.HttpURLConnection
import java.net.URL

/** Скачивает фото, видео или MP3 по прямой HTTPS-ссылке в память телефона (Android 10+). */
object Saver {
    /** Вызывать не из UI-потока. Возвращает сохранённый файл. */
    fun save(context: Context, link: String, progress: (String) -> Unit): Item {
        val url = URL(link.trim())
        require(url.protocol == "https") { "Нужна ссылка https://" }
        val c = url.openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000
            c.readTimeout = 30000
            check(c.responseCode == 200) { "Сервер ответил ${c.responseCode}" }
            val raw = c.contentType?.substringBefore(';')?.trim()?.lowercase() ?: ""
            val type = if (raw == "audio/mp3") "audio/mpeg" else raw
            val audio = type == "audio/mpeg"
            val video = type.startsWith("video/")
            check(audio || video || type.startsWith("image/")) { "По ссылке не фото, видео или MP3" }

            val folder = when {
                audio -> Environment.DIRECTORY_MUSIC
                video -> Environment.DIRECTORY_MOVIES
                else -> Environment.DIRECTORY_PICTURES
            } + "/VSfera"
            val ext = if (audio) "mp3" else MimeTypeMap.getSingleton().getExtensionFromMimeType(type)
            val name = "vsfera_${System.currentTimeMillis()}" + (ext?.let { ".$it" } ?: "")
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, type)
                put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = when {
                audio -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                video -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val resolver = context.contentResolver
            val item = resolver.insert(collection, values) ?: error("Не удалось создать файл")
            try {
                val expected = c.contentLengthLong
                var copied = 0L
                c.inputStream.use { input ->
                    resolver.openOutputStream(item)!!.use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var shown = 0L
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            copied += n
                            if (copied - shown >= 512 * 1024) {
                                shown = copied
                                progress(if (expected > 0) "Скачано ${copied * 100 / expected}%"
                                    else "Скачано ${copied / 1024 / 1024} МБ")
                            }
                        }
                    }
                }
                check(expected < 0 || copied == expected) { "Файл скачан не полностью" }
                resolver.update(item, ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }, null, null)
            } catch (e: Exception) {
                resolver.delete(item, null, null)
                throw e
            }
            return Item("$folder/$name", item.toString(), type)
        } finally {
            c.disconnect()
        }
    }
}
