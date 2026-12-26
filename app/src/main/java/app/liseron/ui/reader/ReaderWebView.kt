package app.liseron.ui.reader

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream

/**
 * WebView that suppresses the system text-selection toolbar: the reader shows its own
 * selection actions (highlight, note, copy, replace...).
 */
@SuppressLint("ViewConstructor")
private class ReaderWebViewImpl(context: Context) : WebView(context) {
    override fun startActionMode(callback: ActionMode.Callback?, type: Int): ActionMode? =
        super.startActionMode(EmptyMenuCallback(callback), type)

    override fun startActionMode(callback: ActionMode.Callback?): ActionMode? =
        super.startActionMode(EmptyMenuCallback(callback))

    private class EmptyMenuCallback(private val inner: ActionMode.Callback?) : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            inner?.onCreateActionMode(mode, menu); menu.clear(); return true
        }
        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
            inner?.onPrepareActionMode(mode, menu); menu.clear(); return true
        }
        override fun onActionItemClicked(mode: ActionMode, item: MenuItem) = false
        override fun onDestroyActionMode(mode: ActionMode) { inner?.onDestroyActionMode(mode) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ReaderWebView(vm: ReaderViewModel, background: Int, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val webView = remember {
        ReaderWebViewImpl(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            settings.displayZoomControls = false
            settings.textZoom = 100
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isHapticFeedbackEnabled = true
            val main = Handler(Looper.getMainLooper())
            addJavascriptInterface(object {
                @JavascriptInterface
                fun post(type: String, data: String) {
                    main.post { vm.onMessage(type, data) }
                }
            }, "LPBridge")
            val assets = context.assets
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val url = request.url
                    if (url.host != BOOK_HOST) {
                        // Books never reach the network.
                        return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                    }
                    val path = (url.path ?: "").trimStart('/')
                    return runCatching {
                        vm.serve(path, url.getQueryParameter("lp")?.toIntOrNull()) { name ->
                            runCatching { assets.open("reader/$name").use { it.readBytes() } }.getOrNull()
                        }
                    }.getOrNull()
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    vm.onMessage("link", "{\"href\":${kotlinx.serialization.json.JsonPrimitive(request.url.toString())}}")
                    return true
                }
            }
        }
    }

    LaunchedEffect(webView) {
        vm.load.collect { req -> if (req != null) webView.loadUrl(vm.urlFor(req)) }
    }
    LaunchedEffect(webView) {
        vm.js.collect { script -> webView.evaluateJavascript("if(window.LP){$script}", null) }
    }

    AndroidView(
        factory = { webView },
        modifier = modifier,
        update = { it.setBackgroundColor(background) },
        onRelease = { it.destroy() },
    )
}
