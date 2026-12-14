package com.sonicstarsolutions.agentic.inbox.ui.thread

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitView
import com.sonicstarsolutions.agentic.inbox.util.ExternalLinkPolicy
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import platform.Foundation.NSNumber
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIApplication
import platform.UIKit.UIColor
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationTypeLinkActivated
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun HtmlBody(html: String, backgroundColor: Color, modifier: Modifier) {
    val uiColor = UIColor(
        red = backgroundColor.red.toDouble(),
        green = backgroundColor.green.toDouble(),
        blue = backgroundColor.blue.toDouble(),
        alpha = backgroundColor.alpha.toDouble(),
    )
    val linkDelegate = remember { ExternalLinkNavigationDelegate() }
    var webView by remember { mutableStateOf<WKWebView?>(null) }
    var contentHeight by remember(html) { mutableStateOf<Dp?>(null) }
    // Measuring the height feeds a state change back into this composable, so `update` must not
    // reload unconditionally — that would restart the load on every measurement, which changes
    // the height again, and so on.
    val loadedHtml = remember { mutableStateOf<String?>(null) }

    // The page's own JavaScript is off (these are untrusted email bodies), but script the app
    // evaluates still runs. Ask for the root element's height: the scroll view's contentSize is
    // never smaller than the view itself, so it latches a placeholder or an early, narrow layout.
    // Nothing is read until the load finishes; polling goes on because images settle later.
    LaunchedEffect(webView, html) {
        val view = webView ?: return@LaunchedEffect
        var stableFor = 0
        var lastHeight = 0.0
        repeat(MAX_MEASURE_ATTEMPTS) {
            delay(MEASURE_INTERVAL_MILLIS)
            if (view.loading || view.bounds.useContents { size.width } <= 0.0) return@repeat
            val measured = view.documentHeight() ?: return@repeat
            if (measured <= 0.0) return@repeat
            contentHeight = measured.dp
            stableFor = if (measured == lastHeight) stableFor + 1 else 0
            lastHeight = measured
            if (stableFor >= STABLE_MEASUREMENTS_REQUIRED) return@LaunchedEffect
        }
    }

    UIKitView(
        factory = {
            val configuration = WKWebViewConfiguration().apply {
                defaultWebpagePreferences.allowsContentJavaScript = false
            }
            WKWebView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0), configuration = configuration).apply {
                opaque = false
                // Explicit `this.` — a bare `backgroundColor =` here resolves to the outer
                // HtmlBody(backgroundColor: Color) parameter instead of WKWebView's own property.
                this.backgroundColor = uiColor
                this.scrollView.backgroundColor = uiColor
                // The view ends up exactly as tall as its content and scrolls with the thread's
                // LazyColumn; leaving its own scrolling on would swallow those drags.
                this.scrollView.scrollEnabled = false
                this.scrollView.bounces = false
                // WKWebView holds its navigation delegate weakly — the remembered reference keeps it alive.
                navigationDelegate = linkDelegate
                webView = this
            }
        },
        // Until the first measurement lands, hold a placeholder height — a zero-height web view
        // never lays out, so it would never report a content size and would stay at zero.
        modifier = modifier.then(
            contentHeight?.let { Modifier.height(it) } ?: Modifier.heightIn(min = PLACEHOLDER_HEIGHT),
        ),
        update = { view ->
            view.backgroundColor = uiColor
            view.scrollView.backgroundColor = uiColor
            if (loadedHtml.value != html) {
                loadedHtml.value = html
                view.loadHTMLString(html, baseURL = null)
            }
        },
    )
}

private suspend fun WKWebView.documentHeight(): Double? = suspendCancellableCoroutine { continuation ->
    evaluateJavaScript("document.documentElement.getBoundingClientRect().height") { result, _ ->
        continuation.resume((result as? NSNumber)?.doubleValue)
    }
}

/**
 * Sends tapped links to the system (Safari, Mail, Phone) instead of navigating the email body view
 * away from the message. Anything outside [ExternalLinkPolicy] is cancelled rather than followed.
 * The initial HTML load is not a link activation, so it is allowed through.
 */
@OptIn(ExperimentalForeignApi::class)
private class ExternalLinkNavigationDelegate : NSObject(), WKNavigationDelegateProtocol {
    override fun webView(
        webView: WKWebView,
        decidePolicyForNavigationAction: WKNavigationAction,
        decisionHandler: (WKNavigationActionPolicy) -> Unit,
    ) {
        if (decidePolicyForNavigationAction.navigationType != WKNavigationTypeLinkActivated) {
            decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
            return
        }
        val url = decidePolicyForNavigationAction.request.URL
        if (url != null && ExternalLinkPolicy.opensExternally(url.absoluteString.orEmpty())) {
            UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
        }
        decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
    }
}

private val PLACEHOLDER_HEIGHT = 120.dp
private const val MEASURE_INTERVAL_MILLIS = 50L
private const val MAX_MEASURE_ATTEMPTS = 200
private const val STABLE_MEASUREMENTS_REQUIRED = 3
