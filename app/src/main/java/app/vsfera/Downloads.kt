package app.vsfera

import android.content.Context
import android.os.Handler
import android.os.Looper
import kotlin.concurrent.thread

/** Одна загрузка за раз; состояние переживает пересоздание экрана. */
object Downloads {
    var status = ""
        private set
    var listener: (() -> Unit)? = null
    private var busy = false
    private val main = Handler(Looper.getMainLooper())

    /** Вызывать из UI-потока. */
    fun start(context: Context, link: String) {
        if (busy) return
        busy = true
        update("Подключение…")
        val app = context.applicationContext
        thread {
            val result = runCatching {
                Saver.save(app, link) { text -> main.post { if (busy) update(text) } }
            }
            main.post {
                busy = false
                result.onSuccess {
                    val store = Store(app)
                    store.setItems("history", (listOf(it) + store.items("history")).take(50))
                    update("Сохранено: ${it.title}")
                }.onFailure { update("Ошибка: ${it.message}") }
            }
        }
    }

    private fun update(text: String) {
        status = text
        listener?.invoke()
    }
}
