package app.vsfera

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.widget.*

class MainActivity : Activity() {
    private class Palette(val name: String, val bg: Int, val card: Int, val text: Int, val accent: Int)

    private val themes by lazy {
        fun p(n: String, b: String, c: String, t: String, a: String) = Palette(n,
            Color.parseColor(b), Color.parseColor(c), Color.parseColor(t), Color.parseColor(a))
        listOf(
            p("Светлая", "#EDEEF3", "#FFFFFF", "#14142B", "#5B4BD6"),
            p("Тёмная", "#121218", "#1E1E28", "#ECECF4", "#9B8CFF"),
            p("AMOLED", "#000000", "#0E0E12", "#E0E0E0", "#35D0C0")
        )
    }
    private var web: VkWeb? = null
    private val prefs by lazy { getSharedPreferences("app", MODE_PRIVATE) }
    private val store by lazy { Store(this) }
    private var tab = 0
    private lateinit var look: Palette

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = savedInstanceState?.getInt("tab") ?: 0
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    override fun onPause() {
        super.onPause()
        web?.view?.onPause()
        CookieManager.getInstance().flush()
    }

    override fun onResume() {
        super.onResume()
        web?.view?.onResume()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val view = web?.view
        if (tab == 0 && view != null && view.canGoBack()) view.goBack()
        else super.onBackPressed()
    }

    override fun onDestroy() {
        PlayerService.listener = null
        Downloads.listener = null
        web?.view?.let { (it.parent as? ViewGroup)?.removeView(it); it.destroy() }
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun label(s: String, size: Float, color: Int = look.text) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
    }

    private fun button(s: String, action: () -> Unit) = Button(this).apply {
        text = s
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply { setColor(look.accent); cornerRadius = dp(10).toFloat() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        setOnClickListener { action() }
    }

    private fun card(title: String, vararg views: View) = column().apply {
        setPadding(dp(16), dp(14), dp(16), dp(16))
        background = GradientDrawable().apply { setColor(look.card); cornerRadius = dp(14).toFloat() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        addView(label(title, 17f))
        views.forEach { addView(it) }
    }

    private fun render() {
        look = themes[prefs.getInt("look", 0)]
        val titles = listOf("VK", "Черновики", "Музыка", "Файлы", "Профиль")
        val root = column().apply {
            setBackgroundColor(look.bg)
            fitsSystemWindows = true
        }
        // На вкладке VK заголовок скрыт, чтобы сайту было больше места
        if (tab != 0) root.addView(label(titles[tab], 22f).apply {
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(look.card)
        }, LinearLayout.LayoutParams(-1, -2))

        val content = column().apply { setPadding(0, dp(8), 0, dp(8)) }
        PlayerService.listener = null
        Downloads.listener = null
        if (tab == 0) {
            // Один экземпляр на всё приложение: страница не перезагружается
            val page = web ?: VkWeb(this).also { web = it }
            (page.view.parent as? ViewGroup)?.removeView(page.view)
            root.addView(page.view, LinearLayout.LayoutParams(-1, 0, 1f))
        } else {
            when (tab) {
                1 -> home(content)
                2 -> music(content)
                3 -> files(content)
                else -> profile(content)
            }
            root.addView(ScrollView(this).apply { addView(content) },
                LinearLayout.LayoutParams(-1, 0, 1f))
        }

        val bar = LinearLayout(this).apply { setBackgroundColor(look.card) }
        listOf("⌂", "✎", "♫", "⇩", "☺").forEachIndexed { i, icon ->
            val item = label("$icon\n${titles[i]}", 13f, if (i == tab) look.accent else Color.GRAY).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(10))
                setOnClickListener { tab = i; render() }
            }
            bar.addView(item, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

    private fun hint(s: String) = label(s, 14f, Color.GRAY)

    private fun row(vararg buttons: Button) = LinearLayout(this).apply {
        buttons.forEach {
            addView(it, LinearLayout.LayoutParams(0, -2, 1f).apply {
                topMargin = dp(10); marginEnd = dp(4)
            })
        }
    }

    private fun input(placeholder: String) = EditText(this).apply {
        hint = placeholder
        setTextColor(look.text)
        setHintTextColor(Color.GRAY)
    }

    private fun confirm(question: String, action: () -> Unit) {
        AlertDialog.Builder(this).setMessage(question)
            .setPositiveButton("Да") { _, _ -> action() }
            .setNegativeButton("Нет", null).show()
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            toast("Нет подходящего приложения")
        }
    }

    private fun share(text: String) {
        if (text.isBlank()) { toast("Черновик пуст"); return }
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        open(Intent.createChooser(send, "Поделиться"))
    }

    private fun home(box: LinearLayout) {
        val draft = input("Что у вас нового?").apply {
            minLines = 4
            gravity = Gravity.TOP
            setText(prefs.getString("draft", ""))
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    prefs.edit().putString("draft", s.toString()).apply()
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        box.addView(card("Новый черновик", draft, row(
            button("Сохранить") {
                val text = draft.text.toString()
                if (text.isNotBlank()) {
                    store.setDrafts(listOf(text) + store.drafts())
                    prefs.edit().remove("draft").apply()
                    render()
                }
            },
            button("Поделиться") { share(draft.text.toString()) })))

        store.drafts().forEachIndexed { i, text ->
            fun without() = store.drafts().filterIndexed { n, _ -> n != i }
            box.addView(card("Черновик ${i + 1}", label(text, 15f), row(
                button("Изменить") {
                    // Несохранённый текст из редактора не теряется
                    val unsaved = draft.text.toString()
                    store.setDrafts((if (unsaved.isNotBlank()) listOf(unsaved) else emptyList()) + without())
                    prefs.edit().putString("draft", text).apply()
                    render()
                },
                button("Отправить") { share(text) },
                button("Удалить") {
                    confirm("Удалить черновик?") { store.setDrafts(without()); render() }
                })))
        }
    }

    private fun music(box: LinearLayout) {
        val now = label("", 15f)
        val toggle = button("") { control(PlayerService.TOGGLE) }
        PlayerService.listener = {
            now.text = PlayerService.current ?: "Ничего не играет"
            toggle.text = if (PlayerService.playing) "Пауза" else "Играть"
        }
        PlayerService.listener?.invoke()
        box.addView(card("Сейчас играет", now, row(
            button("Назад") { control(PlayerService.PREV) },
            toggle,
            button("Дальше") { control(PlayerService.NEXT) }),
            button("Стоп") { control(PlayerService.STOP) }))

        val tracks = store.items("tracks")
        box.addView(card("Моя музыка (${tracks.size})",
            hint("Нажмите на трек, чтобы включить. Удержание убирает его из списка."),
            button("Добавить треки") {
                val pick = Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                startActivityForResult(pick, 1)
            }))
        tracks.forEachIndexed { i, track ->
            box.addView(card(track.title).apply {
                setOnClickListener { play(i) }
                setOnLongClickListener {
                    confirm("Убрать из списка? Файл останется на телефоне.") {
                        store.setItems("tracks", store.items("tracks").filter { it.uri != track.uri })
                        runCatching {
                            contentResolver.releasePersistableUriPermission(
                                Uri.parse(track.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        render()
                    }
                    true
                }
            })
        }
    }

    private fun control(command: String) {
        if (PlayerService.current == null) {
            if (command != PlayerService.STOP) play(0)
        } else startService(Intent(this, PlayerService::class.java).setAction(command))
    }

    private fun play(start: Int) {
        val tracks = store.items("tracks")
        if (tracks.isEmpty()) { toast("Сначала добавьте треки"); return }
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        val clip = ClipData.newRawUri("audio", Uri.parse(tracks[0].uri))
        tracks.drop(1).forEach { clip.addItem(ClipData.Item(Uri.parse(it.uri))) }
        val intent = Intent(this, PlayerService::class.java).setAction(PlayerService.PLAY)
            .putStringArrayListExtra(PlayerService.TITLES, ArrayList(tracks.map { it.title }))
            .putExtra(PlayerService.START, start)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = clip
        startForegroundService(intent)
    }

    private fun files(box: LinearLayout) {
        val link = input("Прямая ссылка на фото, видео или MP3").apply { setSingleLine() }
        val status = hint("")
        box.addView(card("Скачать файл", link, button("Скачать") {
            Downloads.start(this, link.text.toString())
        }, status))
        var last = store.items("history").size to store.items("history").firstOrNull()
        Downloads.listener = {
            status.text = Downloads.status
            val now = store.items("history").size to store.items("history").firstOrNull()
            if (now != last) { last = now; render() }
        }
        status.text = Downloads.status

        val history = store.items("history")
        if (history.isEmpty()) box.addView(card("История пуста"))
        history.forEach { file ->
            box.addView(card(file.title.substringAfterLast('/'), hint(file.title)).apply {
                setOnClickListener {
                    open(Intent(Intent.ACTION_VIEW)
                        .setDataAndType(Uri.parse(file.uri), file.type)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }
            })
        }
        if (history.isNotEmpty()) box.addView(card("История", button("Очистить") {
            confirm("Очистить историю? Файлы останутся на телефоне.") {
                store.setItems("history", emptyList()); render()
            }
        }))
    }

    private fun profile(box: LinearLayout) {
        box.addView(card("Аккаунт VK", hint("Вход выполняется на вкладке VK."),
            button("Выйти из VK") {
                confirm("Выйти из аккаунта VK?") {
                    CookieManager.getInstance().removeAllCookies {
                        CookieManager.getInstance().flush()
                        WebStorage.getInstance().deleteAllData()
                        web?.let { it.view.clearHistory(); it.home() }
                        toast("Вы вышли из VK")
                    }
                }
            }))
        box.addView(card("Оформление", button("Тема: ${look.name}") {
            prefs.edit().putInt("look", (themes.indexOf(look) + 1) % themes.size).apply()
            render()
        }))
        box.addView(card("О приложении", hint("V Sfera 0.3. Неофициальное приложение. Своей рекламы нет; на сайте VK она остаётся.")))
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == VkWeb.FILES) { web?.onFiles(resultCode, data); return }
        if (requestCode != 1 || resultCode != RESULT_OK || data == null) return
        val clip = data.clipData
        val picked = if (clip != null) (0 until clip.itemCount).map { clip.getItemAt(it).uri }
            else listOfNotNull(data.data)
        val list = store.items("tracks").toMutableList()
        for (uri in picked) {
            if (list.size >= 500) { toast("В списке не больше 500 треков"); break }
            if (list.any { it.uri == uri.toString() }) continue
            // Сохраняем доступ к файлу после перезапуска приложения
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                list.add(Item(fileName(uri), uri.toString()))
            }.onFailure { toast("Не удалось добавить файл") }
        }
        store.setItems("tracks", list)
        render()
    }

    private fun fileName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) return it.getString(0) ?: "Трек"
        }
        return "Трек"
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
