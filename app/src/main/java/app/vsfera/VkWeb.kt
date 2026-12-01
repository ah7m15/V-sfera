package app.vsfera

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.webkit.*
import android.widget.Toast

/**
 * Официальный сайт VK внутри приложения. Страницы не изменяются,
 * User-Agent стандартный, код приложения не читает пароли и cookies.
 */
@SuppressLint("SetJavaScriptEnabled")
class VkWeb(private val activity: Activity) {
    private var files: ValueCallback<Array<Uri>>? = null

    val view = WebView(activity).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                if (!r.isForMainFrame || allowed(r.url)) return false
                toast("Внешние ссылки в приложении не открываются")
                return true
            }

            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                if (r.isForMainFrame) toast("Не удалось загрузить страницу. Проверьте интернет")
            }
        }
        // Выбор файлов для загрузки на сайт
        webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, callback: ValueCallback<Array<Uri>>,
                                           params: FileChooserParams): Boolean {
                files?.onReceiveValue(null)
                files = callback
                val intent = params.createIntent().putExtra(Intent.EXTRA_ALLOW_MULTIPLE,
                    params.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                return try {
                    activity.startActivityForResult(intent, FILES)
                    true
                } catch (e: ActivityNotFoundException) {
                    files = null
                    false
                }
            }
        }
        loadUrl(HOME)
    }

    fun onFiles(resultCode: Int, data: Intent?) {
        val clip = data?.clipData
        val uris = when {
            resultCode != Activity.RESULT_OK -> null
            clip != null -> Array(clip.itemCount) { clip.getItemAt(it).uri }
            else -> data?.data?.let { arrayOf(it) }
        }
        files?.onReceiveValue(uris)
        files = null
    }

    fun home() = view.loadUrl(HOME)

    private fun allowed(uri: Uri): Boolean {
        val host = uri.host ?: return false
        return uri.scheme == "https" &&
            listOf("vk.com", "vk.ru", "vkvideo.ru").any { host == it || host.endsWith(".$it") }
    }

    private fun toast(s: String) = Toast.makeText(activity, s, Toast.LENGTH_SHORT).show()

    companion object {
        const val FILES = 3
        private const val HOME = "https://m.vk.com/"
    }
}
