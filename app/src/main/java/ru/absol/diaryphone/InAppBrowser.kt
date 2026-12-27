package ru.absol.diaryphone

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Встроенный браузер для входа через Госуслуги и добавления аккаунта.
 * Как только WebView переходит на ссылку возврата ElJur с токеном,
 * вызывается [onRedirect] — приложение само разбирает ссылку и добавляет аккаунт.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppBrowser(
    url: String,
    onRedirect: (Uri) -> Unit,
    onClose: () -> Unit
) {
    val colors = DiaryColors.current
    val currentOnRedirect by rememberUpdatedState(onRedirect)
    val currentOnClose by rememberUpdatedState(onClose)

    var progress by remember { mutableIntStateOf(0) }
    var title by remember { mutableStateOf("Вход через Госуслуги") }
    var canGoBack by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    BackHandler {
        val view = webView
        if (view != null && view.canGoBack()) view.goBack() else currentOnClose()
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.let { view ->
                try {
                    view.stopLoading()
                    view.loadUrl("about:blank")
                    (view.parent as? ViewGroup)?.removeView(view)
                    view.destroy()
                } catch (_: Exception) {
                }
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .navigationBarsPadding()
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .background(colors.surface)
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { currentOnClose() }) {
                    Text("Закрыть", color = colors.accentLight, fontSize = 13.sp)
                }
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        title,
                        color = colors.text,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Вход через Госуслуги",
                        color = colors.textMuted,
                        fontSize = 9.sp,
                        maxLines = 1
                    )
                }
                if (canGoBack) {
                    TextButton(onClick = { webView?.goBack() }) {
                        Text("Назад", color = colors.accentLight, fontSize = 13.sp)
                    }
                } else {
                    Spacer(Modifier.width(64.dp))
                }
            }
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = colors.accent,
                    trackColor = colors.accent.copy(alpha = 0.12f)
                )
            } else {
                Spacer(Modifier.height(2.dp))
            }
        }

        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.White),
            factory = { context ->
                var handled = false

                fun checkRedirect(uri: Uri?): Boolean {
                    if (uri == null || handled) return false
                    if (AuthBus.isRedirect(uri)) {
                        handled = true
                        currentOnRedirect(uri)
                        return true
                    }
                    return false
                }

                val view = WebView(context)
                CookieManager.getInstance().apply {
                    setAcceptCookie(true)
                    setAcceptThirdPartyCookies(view, true)
                }
                view.apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    // Некоторые страницы Госуслуг не любят пометку WebView в User-Agent.
                    settings.userAgentString = settings.userAgentString.replace("; wv", "")
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            return checkRedirect(request?.url)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                            return checkRedirect(url?.let { Uri.parse(it) })
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            super.onPageStarted(view, url, favicon)
                            progress = 5
                            canGoBack = view?.canGoBack() == true
                            if (checkRedirect(url?.let { Uri.parse(it) })) {
                                view?.stopLoading()
                            }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            progress = 100
                            canGoBack = view?.canGoBack() == true
                            val pageTitle = view?.title?.trim().orEmpty()
                            if (pageTitle.isNotEmpty()) title = pageTitle
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                        }

                        override fun onReceivedTitle(view: WebView?, t: String?) {
                            val pageTitle = t?.trim().orEmpty()
                            if (pageTitle.isNotEmpty()) title = pageTitle
                        }
                    }
                    loadUrl(url)
                    webView = this
                }
                view
            }
        )
    }
}
