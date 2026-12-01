package app.vsfera

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import kotlin.concurrent.thread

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
    private val auth by lazy { VkAuth(this) }
    private val prefs by lazy { getSharedPreferences("app", MODE_PRIVATE) }
    private var tab = 0
    private lateinit var look: Palette

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tab = savedInstanceState?.getInt("tab") ?: 0
        render()
        handle(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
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
        val titles = listOf("Главная", "Музыка", "Профиль")
        val root = column().apply {
            setBackgroundColor(look.bg)
            fitsSystemWindows = true
        }
        root.addView(label(titles[tab], 22f).apply {
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setBackgroundColor(look.card)
        }, LinearLayout.LayoutParams(-1, -2))

        val content = column().apply { setPadding(0, dp(8), 0, dp(8)) }
        when (tab) {
            0 -> home(content)
            1 -> music(content)
            else -> profile(content)
        }
        root.addView(ScrollView(this).apply { addView(content) },
            LinearLayout.LayoutParams(-1, 0, 1f))

        val bar = LinearLayout(this).apply { setBackgroundColor(look.card) }
        listOf("⌂", "♫", "☺").forEachIndexed { i, icon ->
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

    private fun home(box: LinearLayout) {
        val draft = EditText(this).apply {
            hint = "Что у вас нового?"
            minLines = 4
            gravity = Gravity.TOP
            setTextColor(look.text)
            setHintTextColor(Color.GRAY)
            setText(prefs.getString("draft", ""))
            addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(s: android.text.Editable?) {
                    prefs.edit().putString("draft", s.toString()).apply()
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        box.addView(card("Черновик", draft, button("Поделиться") {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, draft.text.toString())
            startActivity(Intent.createChooser(send, "Поделиться"))
        }))

        val link = EditText(this).apply {
            hint = "Прямая ссылка на фото, видео или MP3"
            setSingleLine()
            setTextColor(look.text)
            setHintTextColor(Color.GRAY)
        }
        box.addView(card("Скачать файл", link, button("Скачать") {
            val address = link.text.toString()
            val app = applicationContext
            toast("Скачивание началось, не закрывайте приложение")
            thread {
                val result = runCatching { Saver.save(app, address) }
                runOnUiThread {
                    result.onSuccess { toast("Сохранено: $it") }
                        .onFailure { toast("Ошибка: ${it.message}") }
                }
            }
        }))
    }

    private fun music(box: LinearLayout) {
        box.addView(card("Музыка с телефона",
            label("Играет и при выключенном экране. Управление — в уведомлении.", 14f, Color.GRAY),
            button("Выбрать треки") {
                if (Build.VERSION.SDK_INT >= 33)
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
                val pick = Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                startActivityForResult(pick, 1)
            }))
    }

    private fun profile(box: LinearLayout) {
        box.addView(card(prefs.getString("name", null) ?: "Гость", button("Войти через VK ID") {
            if (BuildConfig.VK_APP_ID == "0") toast("Укажите VK_APP_ID в gradle.properties")
            else startActivity(Intent(Intent.ACTION_VIEW, auth.loginUri()))
        }))
        box.addView(card("Оформление", button("Тема: ${look.name}") {
            prefs.edit().putInt("look", (themes.indexOf(look) + 1) % themes.size).apply()
            render()
        }))
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 1 || resultCode != RESULT_OK || data == null) return
        val clip = data.clipData ?: data.data?.let { ClipData.newRawUri("audio", it) } ?: return
        val play = Intent(this, PlayerService::class.java).setAction(PlayerService.PLAY)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        play.clipData = clip
        startForegroundService(play)
    }

    private fun handle(i: Intent) {
        val uri = i.data ?: return
        i.data = null
        thread {
            val result = runCatching { auth.finish(uri) }
            runOnUiThread {
                result.onSuccess {
                    prefs.edit().putString("name", it).apply()
                    tab = 2
                    render()
                }.onFailure { toast("Ошибка входа: ${it.message}") }
            }
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
