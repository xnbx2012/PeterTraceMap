package com.example.tracemap.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/**
 * 每一次申请系统权限前，用简短口语化的中文告诉用户这个权限用来干嘛。
 */
enum class PermissionPromptKind(
    val icon: ImageVector,
    val title: String,
    val explanation: String,
    val privacyTip: String,
    val confirmText: String = "去允许"
) {
    ALBUM_MEDIA(
        icon = Icons.Rounded.PhotoLibrary,
        title = "想读一下相册里的位置",
        explanation = "用它看看照片和视频是在哪个城市拍的，好自动帮您把去过的地方画到地图上。",
        privacyTip = "放心，照片和视频只在本机看一眼位置，不会上传到任何地方。"
    ),
    SMS(
        icon = Icons.Rounded.Sms,
        title = "想看一眼出行短信",
        explanation = "只挑出运营商欢迎短信、12306 火车票、机票和酒店短信，帮您补回没拍照却去过的城市。",
        privacyTip = "放心，验证码、银行等其他短信都会跳过，所有识别都在手机里完成。"
    ),
    CALENDAR(
        icon = Icons.Rounded.CalendarMonth,
        title = "想看一眼日历行程",
        explanation = "手机常会把车票、航班和酒店自动记在日历里，读取它能帮您快速找回以前的行程。",
        privacyTip = "放心，只在本地识别地名和日期，不会修改或上传您的日程。"
    ),
    LOCATION_COARSE(
        icon = Icons.Rounded.LocationOn,
        title = "需要知道您大概在哪个城市",
        explanation = "用它判断您是不是到了一个新的区县，到了就自动帮您记一笔足迹。",
        privacyTip = "只用基站/Wi-Fi 的粗略位置，不开启 GPS，非常省电。"
    ),
    LOCATION_BACKGROUND(
        icon = Icons.Rounded.MyLocation,
        title = "允许在后台偶尔看看位置",
        explanation = "这样就算您不打开这个 App，出门旅游到了新地方，它也能悄悄帮您点亮地图。",
        privacyTip = "请在下一步弹框里选“始终允许”；如果不选，就只在您打开 App 时打卡。",
        confirmText = "继续设置"
    ),
    NOTIFICATIONS(
        icon = Icons.Rounded.NotificationsActive,
        title = "想给您发条到站提醒",
        explanation = "每当您到了新地方、地图自动帮您记好足迹时，发一条小提醒告诉您。",
        privacyTip = "不打扰、无广告，不想收随时可以在系统设置里关掉。"
    )
}

@Composable
fun PermissionRationaleDialog(
    kind: PermissionPromptKind,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = kind.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = kind.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = kind.explanation,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = kind.privacyTip,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("暂不", fontSize = 16.sp)
                    }
                    Button(
                        onClick = onConfirm,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(kind.confirmText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
