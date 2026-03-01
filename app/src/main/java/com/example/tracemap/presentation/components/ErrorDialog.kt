package com.example.tracemap.presentation.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.tracemap.util.ErrorLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 错误对话框状态管理
 */
class ErrorDialogState {
    var errorMessage by mutableStateOf<String?>(null)
        private set

    var errorTitle by mutableStateOf("发生错误")
        private set

    var errorDetails by mutableStateOf<String?>(null)
        private set

    var onDismiss by mutableStateOf<(() -> Unit)?>(null)
        private set

    /**
     * 显示错误对话框
     */
    fun showError(
        message: String,
        title: String = "发生错误",
        details: String? = null,
        onDismiss: (() -> Unit)? = null
    ) {
        this.errorTitle = title
        this.errorMessage = message
        this.errorDetails = details
        this.onDismiss = onDismiss
    }

    /**
     * 清除错误
     */
    fun clearError() {
        this.errorMessage = null
        this.errorDetails = null
        this.onDismiss = null
    }

    /**
     * 是否有错误
     */
    val hasError: Boolean
        get() = errorMessage != null
}

/**
 * 错误对话框组件
 */
@Composable
fun ErrorDialog(
    state: ErrorDialogState,
    coroutineScope: CoroutineScope? = null
) {
    if (state.hasError) {
        AlertDialog(
            onDismissRequest = {
                state.onDismiss?.invoke()
                state.clearError()
            },
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            ),
            icon = {
                Icon(
                    imageVector = Icons.Default.Error,
                    contentDescription = "错误",
                    tint = androidx.compose.ui.graphics.Color.Red,
                    modifier = Modifier.size(48.dp)
                )
            },
            title = {
                Text(
                    text = state.errorTitle,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = state.errorMessage ?: "未知错误",
                        fontSize = 16.sp,
                        textAlign = TextAlign.Start
                    )

                    if (state.errorDetails != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "详细信息:",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = state.errorDetails ?: "",
                            fontSize = 12.sp,
                            color = androidx.compose.ui.graphics.Color.Gray
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        state.onDismiss?.invoke()
                        state.clearError()
                    }
                ) {
                    Text("确定", fontSize = 18.sp)
                }
            }
        )
    }
}

/**
 * 简单的提示对话框
 */
@Composable
fun InfoDialog(
    title: String = "提示",
    message: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = message,
                fontSize = 16.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("确定", fontSize = 18.sp)
            }
        }
    )
}

/**
 * 确认对话框
 */
@Composable
fun ConfirmDialog(
    title: String = "确认",
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = message,
                fontSize = 16.sp
            )
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text("确定", fontSize = 18.sp)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", fontSize = 18.sp)
            }
        }
    )
}
