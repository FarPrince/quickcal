package dev.quickcal

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import kotlin.coroutines.resume

/** Google's cookie for "Reject all" on its consent page, so the page asked for is the page served. */
private const val REJECTED = "SOCS=CAESNQgEEitib3FfaWRlbnRpdHlmcm9udGVuZHVpc2VydmVyXzIwMjYxMjA5LjA5X3AwGgJlbiACGgYIgMD32AY"

/** The longest guarded string among the data the page was built from, which is its directions. */
internal const val FIND_DATA = """(function(){
  var best = "";
  function scan(x, depth) {
    if (depth > 6 || x == null) return;
    if (typeof x === "string") { if (x.indexOf(")]}'") === 0 && x.length > best.length) best = x; return; }
    if (typeof x === "object") for (var k in x) scan(x[k], depth + 1);
  }
  scan(window.APP_INITIALIZATION_STATE, 0);
  return best;
})()"""

/** If the consent page came up anyway, say no to it. */
private const val REJECT = """(function(){
  var b = document.querySelector('[aria-label="Reject all"]');
  if (b) b.click();
})()"""

private suspend fun WebView.run(script: String): String = suspendCancellableCoroutine { done ->
    evaluateJavascript(script) { json -> done.resume(runCatching { JSONTokener(json).nextValue() as? String }.getOrNull().orEmpty()) }
}

/** Ask for the computer's version of the page: the phone's one hands over to the Maps app and carries no data. */
private fun WebView.asDesktop() {
    val chrome = Regex("Chrome/(\\d+)").find(settings.userAgentString)?.groupValues?.get(1) ?: "140"
    settings.userAgentString =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chrome.0.0.0 Safari/537.36"
    if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
        WebSettingsCompat.setUserAgentMetadata(
            settings,
            UserAgentMetadata.Builder().setPlatform("Linux").setMobile(false).build(),
        )
    }
}

/**
 * Loads a Google Maps page in a browser view nobody sees and hands back the data behind it. Google answers a plain
 * HTTP client with driving directions only; a real browser gets public transport, with no account and no key.
 */
@SuppressLint("SetJavaScriptEnabled")
suspend fun readMapsPage(context: Context, url: String): String = withContext(Dispatchers.Main) {
    CookieManager.getInstance().setCookie("https://www.google.com", "$REJECTED; Domain=.google.com; Path=/; Secure")
    val view = WebView(context)
    try {
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.blockNetworkImage = true
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.settings.setGeolocationEnabled(false)
        view.asDesktop()
        var failed = false
        view.webViewClient = object : WebViewClient() {
            // Web pages only: no hand-over to another app.
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest) = request.url.scheme != "https"

            // Offline and the like: say so at once rather than waiting out the time limit.
            override fun onReceivedError(v: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) failed = true
            }
        }
        // It is never shown, but the page lays itself out as for a screen of this size.
        view.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, 1280, 900)
        view.loadUrl(url)
        var data = ""
        withTimeoutOrNull(25_000) {
            // The real data is far longer than the placeholder that can stand there first.
            while (!failed && data.length < 5_000) {
                delay(500)
                if (view.url?.startsWith("https://consent.google.") == true) view.run(REJECT) else data = view.run(FIND_DATA)
            }
        }
        if (data.length < 5_000) error("Google Maps didn't answer. Check the connection and try again.")
        data
    } finally {
        view.destroy()
    }
}
