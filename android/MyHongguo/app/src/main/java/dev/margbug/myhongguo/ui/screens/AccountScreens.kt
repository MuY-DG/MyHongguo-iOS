package dev.margbug.myhongguo.ui.screens

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.HongguoAccount
import dev.margbug.myhongguo.model.QRCodeDTO
import dev.margbug.myhongguo.model.QRPollDTO
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.MessageDigest

private const val WEB_LOGIN_URL = "https://hongguoduanju.com/"
private const val WEB_LOGIN_DOMAIN = "hongguoduanju.com"
private const val DESKTOP_UA =
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36"

private val SESSION_COOKIE_NAMES = setOf(
    "sessionid", "sessionid_ss", "sid_tt", "sid_guard",
    "sid_ucp_v1", "ssid_ucp_v1", "tt_sessionid"
)

private val ALLOWED_LOGIN_HOST_SUFFIXES = listOf(
    "hongguoduanju.com", "snssdk.com", "bytedance.com",
    "bytegoofy.com", "bytetos.com", "douyin.com", "fqnovel.com", "zjcdn.com"
)

private const val OPEN_LOGIN_MODAL_JS = """
(function() {
  var dlg = document.querySelector('[role="dialog"]');
  if (dlg) { dlg.scrollIntoView({ block: 'center', inline: 'center' }); return; }
  var btns = Array.from(document.querySelectorAll('button, a, div[role="button"]'));
  var btn = btns.find(function(b){ return (b.textContent || '').trim() === '登录'; });
  if (btn) btn.click();
})();
"""

@Composable
fun LoginScreen(
    onSuccess: (HongguoAccount) -> Unit,
    onClose: () -> Unit,
) {
    var showingWebLogin by remember { mutableStateOf(false) }

    if (showingWebLogin) {
        WebLoginScreen(
            onSuccess = onSuccess,
            onBack = { showingWebLogin = false },
        )
        return
    }

    val scope = rememberCoroutineScope()
    var reloadToken by remember { mutableIntStateOf(0) }
    var attemptId by remember { mutableStateOf<String?>(null) }
    var qrBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var status by remember { mutableStateOf("正在生成登录二维码…") }
    var expired by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            attemptId?.let { id ->
                scope.launch {
                    runCatching { HongguoApi.call<Boolean>(BridgeRequest(action = "qr_cancel", attemptID = id)) }
                }
            }
        }
    }

    LaunchedEffect(reloadToken) {
        attemptId?.let { prev ->
            attemptId = null
            runCatching { HongguoApi.call<Boolean>(BridgeRequest(action = "qr_cancel", attemptID = prev)) }
        }
        loading = true
        expired = false
        errorMsg = null
        qrBitmap = null
        status = "正在生成登录二维码…"

        val code = try {
            HongguoApi.call<QRCodeDTO>(BridgeRequest(action = "qr_generate"))
        } catch (e: Throwable) {
            loading = false
            errorMsg = e.message ?: "生成二维码失败"
            status = "生成二维码失败"
            return@LaunchedEffect
        }
        loading = false
        attemptId = code.attemptID
        val bytes = runCatching { Base64.decode(code.imageBase64, Base64.DEFAULT) }.getOrNull()
        qrBitmap = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        status = "请使用手机端扫码登录"

        while (true) {
            delay(2000)
            val id = attemptId ?: return@LaunchedEffect
            val poll = try {
                HongguoApi.call<QRPollDTO>(BridgeRequest(action = "qr_poll", attemptID = id))
            } catch (e: Throwable) {
                expired = true
                errorMsg = e.message ?: "二维码状态检查失败"
                status = "二维码状态检查失败"
                return@LaunchedEffect
            }
            when (poll.status) {
                "waiting" -> status = "请使用手机端扫码登录"
                "scanned" -> status = "已扫码，请在手机端确认登录"
                "refreshed" -> {
                    poll.imageBase64?.let { raw ->
                        runCatching { Base64.decode(raw, Base64.DEFAULT) }.getOrNull()?.let { b ->
                            qrBitmap = BitmapFactory.decodeByteArray(b, 0, b.size)
                        }
                    }
                    status = "二维码已刷新，请扫码登录"
                }
                "expired" -> {
                    expired = true
                    errorMsg = "二维码已过期"
                    status = "请刷新二维码重试"
                    return@LaunchedEffect
                }
                "cancelled" -> {
                    expired = true
                    errorMsg = "已取消扫码登录"
                    status = "请刷新二维码重试"
                    return@LaunchedEffect
                }
                "confirmed" -> {
                    status = "正在校验账号数据…"
                    try {
                        val account = HongguoApi.call<HongguoAccount>(
                            BridgeRequest(action = "qr_complete", attemptID = id)
                        )
                        attemptId = null
                        onSuccess(account)
                        return@LaunchedEffect
                    } catch (e: Throwable) {
                        expired = true
                        errorMsg = e.message ?: "账号校验失败"
                        status = "账号校验失败"
                        return@LaunchedEffect
                    }
                }
            }
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = statusTop + 8.dp, start = 24.dp, end = 24.dp, bottom = 24.dp),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "返回",
            modifier = Modifier
                .size(40.dp)
                .clickable(onClick = onClose)
                .padding(8.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text("登录 MuYbaby", fontSize = 28.sp, fontWeight = FontWeight.Black)
        Text("发现更多精彩短剧", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(26.dp))

        // QR Code Card
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(220.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = qrBitmap
                when {
                    loading && bmp == null -> CircularProgressIndicator(color = MuYbabyColors.AccentOrange)
                    bmp != null -> {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "登录二维码",
                            modifier = Modifier.size(190.dp),
                        )
                        if (expired) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.76f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(14.dp),
                                ) {
                                    Text(
                                        text = errorMsg ?: "二维码已过期",
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center,
                                    )
                                    Button(
                                        onClick = { reloadToken += 1 },
                                        colors = ButtonDefaults.buttonColors(containerColor = MuYbabyColors.AccentOrange),
                                    ) {
                                        Text("刷新二维码")
                                    }
                                }
                            }
                        }
                    }
                    errorMsg != null -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(16.dp),
                        ) {
                            Text(errorMsg ?: "", color = Color.Red, fontSize = 12.sp, textAlign = TextAlign.Center)
                            OutlinedButton(onClick = { reloadToken += 1 }) { Text("重新获取") }
                        }
                    }
                }
            }

            Text(
                text = status,
                color = if (expired) MuYbabyColors.AccentOrange else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )

            OutlinedButton(
                onClick = { reloadToken += 1 },
                enabled = !loading,
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("刷新二维码")
            }
        }

        Spacer(Modifier.weight(1f))

        // Alternative Web / Phone Login
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showingWebLogin = true }
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, modifier = Modifier.size(24.dp))
            }
            Text("手机号 / 网页登录", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(10.dp))
        Text("登录后将自动开启以下同步", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        SyncBullet("同步云端观看历史与收藏追剧")
        Spacer(Modifier.height(4.dp))
        SyncBullet("多端断点续播与待上线剧集预约")
    }
}

@Composable
private fun SyncBullet(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = MuYbabyColors.AccentOrange,
            modifier = Modifier.size(16.dp),
        )
        Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebLoginScreen(
    onSuccess: (HongguoAccount) -> Unit,
    onBack: () -> Unit,
) {
    var status by remember { mutableStateOf("正在加载 MuYbaby 登录页…") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var verifying by remember { mutableStateOf(false) }
    var failedFingerprint by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(Unit) {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        while (true) {
            delay(800)
            if (verifying) continue
            val rawCookie = CookieManager.getInstance().getCookie("https://$WEB_LOGIN_DOMAIN") ?: continue
            val cookies = parseCookies(rawCookie)
            val sessionPairs = cookies.keys.sorted()
                .filter { it in SESSION_COOKIE_NAMES }
                .map { "$it=${cookies[it].orEmpty()}" }
            if (sessionPairs.isEmpty()) continue
            val fp = sha256Hex(sessionPairs.joinToString(";"))
            if (fp == failedFingerprint) continue

            verifying = true
            errorMsg = null
            status = "检测到登录态，正在校验账号数据…"
            try {
                val account = HongguoApi.call<HongguoAccount>(
                    BridgeRequest(action = "web_login_complete", cookies = cookies)
                )
                verifying = false
                onSuccess(account)
                return@LaunchedEffect
            } catch (e: Throwable) {
                verifying = false
                failedFingerprint = fp
                errorMsg = "账号校验失败：${e.message ?: "未知错误"}"
                status = "请刷新后重新登录"
            }
        }
    }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = statusTop),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                modifier = Modifier.size(40.dp).clickable(onClick = onBack).padding(8.dp),
            )
            Text("手机号 / 网页登录", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = { webViewRef?.evaluateJavascript(OPEN_LOGIN_MODAL_JS, null) }, enabled = !verifying) {
                Text("打开登录框")
            }
            TextButton(onClick = {
                errorMsg = null
                failedFingerprint = null
                webViewRef?.loadUrl(WEB_LOGIN_URL)
            }, enabled = !verifying) {
                Text("刷新")
            }
        }
        Text(
            text = errorMsg ?: status,
            color = if (errorMsg != null) Color.Red else MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.userAgentString = DESKTOP_UA
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val uri = request?.url ?: return true
                            val scheme = uri.scheme?.lowercase()
                            if (scheme == "about" || scheme == "blob" || scheme == "data") return false
                            val host = uri.host?.lowercase().orEmpty()
                            val allowed = scheme == "https" && ALLOWED_LOGIN_HOST_SUFFIXES.any {
                                host == it || host.endsWith(".$it")
                            }
                            if (!allowed) {
                                errorMsg = "请使用页面提供的手机号或验证码方式登录"
                                return true
                            }
                            return false
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            status = "请在页面完成手机号或验证码登录"
                            view?.evaluateJavascript(OPEN_LOGIN_MODAL_JS, null)
                        }
                    }
                    loadUrl(WEB_LOGIN_URL)
                    webViewRef = this
                }
            },
            modifier = Modifier.fillMaxWidth().weight(1f),
        )
    }
}

private fun parseCookies(raw: String): Map<String, String> {
    val out = linkedMapOf<String, String>()
    raw.split(";").forEach { part ->
        val idx = part.indexOf('=')
        if (idx > 0) {
            val k = part.substring(0, idx).trim()
            val v = part.substring(idx + 1).trim()
            if (k.isNotEmpty() && v.isNotEmpty() && !out.containsKey(k)) {
                out[k] = v
            }
        }
    }
    return out
}

private fun sha256Hex(text: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
}
