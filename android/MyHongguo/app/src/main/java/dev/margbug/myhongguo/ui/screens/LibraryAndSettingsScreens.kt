package dev.margbug.myhongguo.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.data.AppSettings
import dev.margbug.myhongguo.data.CrashReporter
import dev.margbug.myhongguo.data.WatchLibrary
import dev.margbug.myhongguo.model.BridgeRequest
import dev.margbug.myhongguo.model.Series
import dev.margbug.myhongguo.ui.components.ChoicePillRow
import dev.margbug.myhongguo.ui.components.EmptyBox
import dev.margbug.myhongguo.ui.components.PosterImage
import dev.margbug.myhongguo.ui.components.SeriesRowCard
import dev.margbug.myhongguo.ui.theme.MuYbabyColors
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    library: WatchLibrary,
    settings: AppSettings,
    listState: LazyListState = remember { LazyListState() },
    onPlaySeries: (Series) -> Unit,
    onOpenDetail: (Series) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf("history") }
    var copiedId by remember { mutableStateOf(false) }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = statusTop),
    ) {
        // Top action icons (Search / Appearance toggle / Settings)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.weight(1f))
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "搜索",
                modifier = Modifier.size(40.dp).clickable(onClick = onOpenSearch).padding(8.dp),
            )
            Icon(
                imageVector = if (settings.appearance == "dark") Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                contentDescription = "切换外观",
                modifier = Modifier
                    .size(40.dp)
                    .clickable {
                        settings.updateAppearance(if (settings.appearance == "dark") "light" else "dark")
                    }
                    .padding(8.dp),
            )
            Icon(
                imageVector = Icons.Rounded.Menu,
                contentDescription = "设置",
                modifier = Modifier.size(40.dp).clickable(onClick = onOpenSettings).padding(8.dp),
            )
        }

        // Profile Hero
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (library.signedIn) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val avatar = library.account?.avatarURL.orEmpty()
                    if (avatar.isNotBlank()) {
                        PosterImage(url = avatar, ratio = 1f, cornerRadius = 30.dp, modifier = Modifier.size(60.dp))
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = MuYbabyColors.Coral,
                            modifier = Modifier.size(60.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                        Text(
                            text = library.account?.displayName ?: "MuYbaby 账号",
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        val num = library.account?.accountNumber
                        if (num != null) {
                            Text(
                                text = if (copiedId) "MuYbaby 号：$num · 已复制" else "MuYbaby 号：$num",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.clickable {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("MuYbaby ID", num))
                                    copiedId = true
                                },
                            )
                        } else {
                            Text(
                                text = "已开启云端追剧与进度同步",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                        StatCounter(library.recent.size, "历史") { activeTab = "history" }
                        StatCounter(library.favorites.size, "收藏") { activeTab = "favorites" }
                        StatCounter(library.reservations.size, "预约") { activeTab = "reservations" }
                    }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(
                        onClick = { scope.launch { library.refreshCloud() } },
                        enabled = !library.cloudSyncing,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        if (library.cloudSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (library.cloudSyncing) "同步中…" else "云端同步", fontSize = 13.sp)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("免费短剧 尽在 MuYbaby", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Text("欢迎来到 MuYbaby", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(
                        onClick = onOpenLogin,
                        colors = ButtonDefaults.buttonColors(containerColor = MuYbabyColors.AccentOrange),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("立即登录", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Tabs: 历史 / 收藏 / 预约
        ChoicePillRow(
            items = listOf("history" to "观看历史", "favorites" to "我的收藏", "reservations" to "我的预约"),
            selectedId = activeTab,
            onSelect = { activeTab = it },
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )

        // List content
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (activeTab) {
                "history" -> {
                    if (library.recent.isEmpty()) {
                        item { EmptyBox("暂无观看历史") }
                    } else {
                        items(library.recent, key = { it.series.id }) { entry ->
                            val epHint = if (entry.episodeIndex > 0) "观看到第 ${entry.episodeIndex} 集" else entry.series.status
                            SeriesRowCard(
                                series = entry.series,
                                subtitle = epHint,
                                onPlay = { onPlaySeries(entry.series) },
                                onOpenDetail = { onOpenDetail(entry.series) },
                            )
                        }
                    }
                }
                "favorites" -> {
                    if (library.favorites.isEmpty()) {
                        item { EmptyBox("暂无收藏的剧集") }
                    } else {
                        items(library.favorites, key = { it.series.id }) { entry ->
                            SeriesRowCard(
                                series = entry.series,
                                subtitle = entry.series.status,
                                onPlay = { onPlaySeries(entry.series) },
                                onOpenDetail = { onOpenDetail(entry.series) },
                            )
                        }
                    }
                }
                "reservations" -> {
                    if (library.reservations.isEmpty()) {
                        item { EmptyBox(if (library.signedIn) "暂无预约剧集" else "登录 MuYbaby 账号后可同步预约") }
                    } else {
                        items(library.reservations, key = { it.series.id }) { resv ->
                            SeriesRowCard(
                                series = resv.series,
                                subtitle = resv.releaseSummary,
                                onPlay = { onOpenDetail(resv.series) },
                                onOpenDetail = { onOpenDetail(resv.series) },
                                trailing = {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "取消预约",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clickable { scope.launch { library.deleteReservation(resv) } }
                                            .padding(6.dp),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCounter(count: Int, label: String, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text("$count", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SettingsScreen(
    library: WatchLibrary,
    settings: AppSettings,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var accountMsg by remember { mutableStateOf<String?>(null) }
    var resetMsg by remember { mutableStateOf<String?>(null) }
    var crashLog by remember { mutableStateOf(CrashReporter.readLatestCrash(context)) }
    var crashCopied by remember { mutableStateOf(false) }

    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = statusTop),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                modifier = Modifier.size(40.dp).clickable(onClick = onBack).padding(8.dp),
            )
            Text("设置", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Account Section
            item {
                SettingsCard(title = "MuYbaby 账号", footer = "支持手机号短信网页登录与扫码登录，同步云端追剧、观看进度与预约。") {
                    if (library.signedIn) {
                        Text(library.account?.displayName ?: "MuYbaby 账号", fontWeight = FontWeight.SemiBold)
                        Text(library.cloudSummary, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { scope.launch { library.refreshCloud() } },
                                enabled = !library.cloudSyncing,
                            ) {
                                Text("刷新云端数据")
                            }
                            OutlinedButton(
                                onClick = { confirmLogout = true },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MuYbabyColors.Coral),
                            ) {
                                Text("退出 MuYbaby 账号")
                            }
                        }
                    } else {
                        Button(
                            onClick = onOpenLogin,
                            colors = ButtonDefaults.buttonColors(containerColor = MuYbabyColors.Coral),
                        ) {
                            Text("登录 MuYbaby 账号")
                        }
                    }
                    (accountMsg ?: library.cloudError)?.let {
                        Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // Appearance Section
            item {
                SettingsCard(title = "显示") {
                    Text("外观主题", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    ChoicePillRow(
                        items = listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色"),
                        selectedId = settings.appearance,
                        onSelect = { settings.updateAppearance(it) },
                    )
                }
            }

            // Playback Section
            item {
                SettingsCard(
                    title = "播放",
                    footer = "多季短剧播完本季最后一集时，自动连播下一季第 1 集（刷剧时不切换）。",
                ) {
                    Text("默认画质", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    ChoicePillRow(
                        items = listOf("auto" to "智能", "1080p" to "1080P", "720p" to "720P", "480p" to "480P"),
                        selectedId = settings.quality,
                        onSelect = { settings.updateQuality(it) },
                    )
                    ToggleSettingRow("自动连播", settings.autoplay) { settings.updateAutoplay(it) }
                    ToggleSettingRow("自动连播下一季", settings.autoplayNextSeason, enabled = settings.autoplay) {
                        settings.updateAutoplayNextSeason(it)
                    }
                    ToggleSettingRow("显示弹幕", settings.showDanmaku) { settings.updateShowDanmaku(it) }
                }
            }

            // MuYbaby Section
            item {
                SettingsCard(title = "MuYbaby") {
                    OutlinedButton(
                        onClick = { confirmReset = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MuYbabyColors.Coral),
                    ) {
                        Text("重置匿名设备")
                    }
                    resetMsg?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }

            // Optional crash diagnostics card (only shown if a previous crash log was captured)
            crashLog?.let { logText ->
                item {
                    SettingsCard(
                        title = "诊断日志",
                        footer = "检测到上次异常退出记录，可复制用于定位问题。",
                    ) {
                        Text(
                            text = logText.lines().take(8).joinToString("\n"),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("MuYbaby Crash Log", logText))
                                crashCopied = true
                            }) {
                                Text(if (crashCopied) "已复制" else "复制日志")
                            }
                            OutlinedButton(onClick = {
                                CrashReporter.clear(context)
                                crashLog = null
                            }) {
                                Text("清除")
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("退出 MuYbaby 账号") },
            text = { Text("本地观看记录与追剧会保留，仅断开云端同步。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    scope.launch {
                        val err = library.logout()
                        accountMsg = if (err != null) "退出失败：$err" else "已退出 MuYbaby 账号"
                    }
                }) { Text("退出登录", color = MuYbabyColors.Coral) }
            },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("取消") } },
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("重置匿名设备") },
            text = { Text("确定重新生成匿名设备资料？") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    scope.launch {
                        runCatching { HongguoApi.call<Boolean>(BridgeRequest(action = "reset")) }
                            .onSuccess { resetMsg = "匿名设备已重置" }
                            .onFailure { resetMsg = it.message ?: "重置失败" }
                    }
                }) { Text("重置", color = MuYbabyColors.Coral) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    footer: String? = null,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            content()
        }
        if (footer != null) {
            Text(footer, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}
