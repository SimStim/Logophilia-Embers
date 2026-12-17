package eu.logophilia.embers.ui.login

import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import eu.logophilia.embers.R
import eu.logophilia.embers.data.auth.CookieStore
import eu.logophilia.embers.data.auth.SessionTrace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The outcome of checking a freshly captured session with Amazon. */
enum class LoginCheck {
    /** Amazon served the reports page. */
    Valid,

    /** Amazon showed its sign-in/challenge page or refused the session. */
    Expired,

    /** Amazon is signed in, but KDP Reports refused this account. */
    Refused,

    /** The check could not run (for example, the link is metered). */
    Unavailable,
}

/**
 * The only place the Amazon password is ever entered: Amazon's own page inside
 * a WebView. The app cannot read it; when the reports page loads with a session
 * cookie we copy that cookie, check it with one authenticated request, and only
 * then leave.
 *
 * In [hidden] mode (automatic claim refresh during a manual sync) only the
 * 1 dp invisible WebView is composed. If the page needs user input or the
 * capture fails, [onNeedsUserInput] asks the app to show the normal login UI
 * instead of flashing a screen during a successful refresh.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    onValidate: suspend (Map<String, String>) -> LoginCheck,
    onCaptured: () -> Unit,
    onClose: () -> Unit,
    hidden: Boolean = false,
    onNeedsUserInput: () -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val validateCallback = rememberUpdatedState(onValidate)
    val capturedCallback = rememberUpdatedState(onCaptured)
    val needsUserInputCallback = rememberUpdatedState(onNeedsUserInput)
    var loading by remember { mutableStateOf(true) }
    var captured by rememberSaveable { mutableStateOf(false) }
    var validating by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    val loginWaiting = stringResource(R.string.login_waiting)
    val loginChecking = stringResource(R.string.login_checking)
    val loginExpired = stringResource(R.string.login_check_expired)
    val loginRefused = stringResource(R.string.login_check_refused)
    val loginUnavailable = stringResource(R.string.login_check_unavailable)

    fun attemptCapture(headers: Map<String, String>) {
        if (captured || validating) return
        validating = true
        hint = null
        scope.launch {
            val result = try {
                validateCallback.value(headers)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                LoginCheck.Unavailable
            }
            validating = false
            when (result) {
                LoginCheck.Valid -> {
                    captured = true
                    capturedCallback.value()
                }
                LoginCheck.Expired -> if (hidden) {
                    needsUserInputCallback.value()
                } else {
                    hint = loginExpired
                }
                LoginCheck.Refused -> if (hidden) {
                    needsUserInputCallback.value()
                } else {
                    hint = loginRefused
                }
                LoginCheck.Unavailable -> if (hidden) {
                    needsUserInputCallback.value()
                } else {
                    hint = loginUnavailable
                }
            }
        }
    }

    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.setSupportMultipleWindows(false)
            CookieManager.getInstance().setAcceptCookie(true)
            // Amazon's sign-in hop goes through several of its own hosts; all
            // cookies here still belong to Amazon, and blocking the third-party
            // case can stall the SSO redirect chain.
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    SessionTrace.log("webview start host=${hostOf(url)} path=${pathOf(url)}")
                }

                override fun onPageFinished(view: WebView, url: String) {
                    loading = false
                    SessionTrace.log("webview done host=${hostOf(url)} path=${pathOf(url)}")
                    if (!captured && !validating && isReportsPage(url)) {
                        cookieHeaders()?.let { headers ->
                            CookieManager.getInstance().flush()
                            SessionTrace.log(
                                "capture hosts=${headers.keys.sorted()} " +
                                    "kdp=${SessionTrace.names(headers[CookieStore.KDP_HOST])}",
                            )
                            attemptCapture(headers)
                        }
                    } else if (hidden && !captured && !validating) {
                        // Let a JavaScript claim page redirect by itself before
                        // deciding that the user has to see the sign-in page.
                        scope.launch {
                            delay(HIDDEN_REVEAL_MS)
                            if (!captured && !validating && view.url == url) {
                                needsUserInputCallback.value()
                            }
                        }
                    }
                }
            }
            loadUrl(REPORTS_URL)
        }
    }

    LaunchedEffect(hidden) {
        if (hidden) {
            delay(HIDDEN_TIMEOUT_MS)
            if (!captured && !validating) needsUserInputCallback.value()
        }
    }

    BackHandler {
        if (hidden) {
            onClose()
        } else if (webView.canGoBack()) {
            webView.goBack()
        } else {
            onClose()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Destroy the view, but deliberately keep the process-wide cookie
            // jar: it holds Amazon's device-trust cookies, so a later reconnect
            // can be password-only. Only an explicit Disconnect clears it.
            webView.destroy()
        }
    }

    if (hidden) {
        AndroidView(
            factory = { webView },
            modifier = Modifier
                .size(1.dp)
                .alpha(0f),
        )
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.login_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.action_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val headers = cookieHeaders()
                            if (headers == null) {
                                hint = loginWaiting
                            } else {
                                CookieManager.getInstance().flush()
                                SessionTrace.log(
                                    "capture manual hosts=${headers.keys.sorted()} " +
                                        "kdp=${SessionTrace.names(headers[CookieStore.KDP_HOST])}",
                                )
                                attemptCapture(headers)
                            }
                        },
                        enabled = !captured && !validating,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = stringResource(R.string.login_confirm),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Text(
                text = stringResource(R.string.login_privacy),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            )
            if (validating) {
                Text(
                    text = loginChecking,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
            hint?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
            if (loading || validating) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private const val HOST = "https://kdpreports.amazon.com"
private const val REPORTS_URL = "$HOST/reports/orders"
private const val HIDDEN_REVEAL_MS = 600L
private const val HIDDEN_TIMEOUT_MS = 8_000L

private fun isReportsPage(url: String?): Boolean =
    url != null && url.startsWith("$HOST/reports")

private fun hostOf(url: String): String =
    runCatching { java.net.URI(url).host }.getOrNull().orEmpty()

private fun pathOf(url: String): String =
    runCatching { java.net.URI(url).path }.getOrNull().orEmpty()

/**
 * Captures every Amazon host in the sign-in chain. The KDP host is the one
 * that must carry the auth token; the others are kept because Amazon rotates
 * `.amazon.com` cookies during the redirects.
 */
private fun cookieHeaders(): Map<String, String>? {
    val manager = CookieManager.getInstance()
    val headers = CookieStore.LOGIN_HOSTS.mapNotNull { host ->
        val cookie = manager.getCookie("https://$host/").orEmpty()
        if (cookie.isBlank()) null else host to cookie
    }.toMap()

    val kdp = headers[CookieStore.KDP_HOST] ?: return null
    val authenticated = kdp.contains("at-main=") || kdp.contains("sess-at-main=")
    return if (authenticated && kdp.contains("session-id=")) headers else null
}
