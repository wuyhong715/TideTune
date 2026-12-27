package io.github.wuyhong715.tidetune.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import io.github.wuyhong715.tidetune.R
import io.github.wuyhong715.tidetune.engine.MusicPlatform
import io.github.wuyhong715.tidetune.engine.PlatformCookie
import kotlinx.coroutines.launch

internal typealias CookieChange = suspend (MusicPlatform, PlatformCookie?) -> Boolean

@Composable
internal fun CookieButton(
    platform: MusicPlatform,
    configured: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = if (configured) "已设置" else "Cookie"
    val status = if (configured) "修改" else "设置"
    TextButton(
        onClick,
        modifier.semantics { contentDescription = "$status${platform.label} Cookie" },
        contentPadding = PaddingValues(horizontal = 10.dp),
    ) {
        Glyph(if (configured) R.drawable.ic_shield_check else R.drawable.ic_key_round, size = 16.dp)
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun CookieSettings(
    platform: MusicPlatform,
    configured: Boolean,
    change: CookieChange,
    dismiss: () -> Unit,
) {
    // Deliberately avoid rememberSaveable and never read back an existing secret for display.
    val field = remember(platform) { TextFieldState() }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var focused by remember { mutableStateOf(false) }
    val close = { field.clearText(); dismiss() }
    val save = {
        val value = if (clearing) null else PlatformCookie.parse(field.text.toString())
        if (!clearing && value == null) {
            error = if (field.text.length > PlatformCookie.MAX_LENGTH) "Cookie 最长为 8192 个字符"
                else "请输入单行的 名称=值，多个字段用分号分隔"
        } else if (!busy) {
            busy = true
            scope.launch {
                if (change(platform, value)) close()
                else {
                    busy = false
                    error = "操作失败，请检查设备存储和系统密钥后重试"
                }
            }
        }
    }
    AlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = { if (!busy) close() },
        containerColor = colors.surface,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (clearing) "清除 Cookie？" else "${platform.label} Cookie",
                    fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(platform.host, fontSize = 13.sp, color = colors.primary)
            }
        },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (clearing) {
                    Text("清除后，${platform.label}将使用匿名搜索。其他平台的设置不会改变。")
                } else {
                    Text(
                        "仅填写本人账号的 Cookie。它会在本机加密保存，只在搜索时发给上面的域名。",
                        lineHeight = 21.sp, color = colors.onSurfaceVariant,
                    )
                    val shape = RoundedCornerShape(14.dp)
                    Box(
                        Modifier.fillMaxWidth().background(colors.surfaceVariant, shape)
                            .border(1.dp, if (focused) colors.primary else colors.outlineVariant, shape),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (field.text.isEmpty()) Text(
                            if (configured) "输入新的 Cookie 以替换" else "输入或粘贴 Cookie",
                            Modifier.padding(horizontal = 14.dp), color = colors.onSurfaceVariant, fontSize = 14.sp,
                        )
                        BasicSecureTextField(
                            state = field,
                            enabled = !busy,
                            textObfuscationMode = TextObfuscationMode.Hidden,
                            cursorBrush = SolidColor(colors.primary),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
                                .semantics { contentDescription = "Cookie 输入框" }
                                .padding(horizontal = 14.dp, vertical = 16.dp),
                        )
                    }
                    Text("例如 name=value; lang=zh", fontSize = 13.sp, color = colors.onSurfaceVariant)
                    if (configured) {
                        TextButton(
                            onClick = { field.clearText(); error = null; clearing = true },
                            enabled = !busy, contentPadding = PaddingValues(horizontal = 2.dp),
                        ) {
                            Glyph(R.drawable.ic_trash_2, size = 16.dp, tint = colors.error)
                            Spacer(Modifier.width(6.dp))
                            Text("清除 Cookie", color = colors.error)
                        }
                    }
                }
                if (error != null) Text(error.orEmpty(), color = colors.error, fontSize = 13.sp)
            }
        },
        confirmButton = {
            Button(
                onClick = save,
                enabled = !busy && (clearing || field.text.isNotBlank()),
                colors = ButtonDefaults.buttonColors(containerColor = if (clearing) colors.error else colors.primary),
            ) {
                Text(when {
                    busy -> "处理中…"
                    clearing -> "确认清除"
                    configured -> "替换"
                    else -> "保存"
                })
            }
        },
        dismissButton = {
            TextButton(
                onClick = { if (clearing) { clearing = false; error = null } else close() },
                enabled = !busy,
            ) { Text("取消") }
        },
    )
}
