package com.example.tracemap.presentation.edit

import android.app.DatePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import java.text.SimpleDateFormat
import java.util.*

/**
 * 添加足迹对话框
 */
@Composable
fun AddFootprintDialog(
    adminCode: String,
    adminName: String,
    level: AdminLevel,
    onDismiss: () -> Unit,
    onSave: (Footprint) -> Unit,
    viewModel: EditViewModel = hiltViewModel()
) {
    var note by remember { mutableStateOf("") }
    var visitDate by remember { mutableStateOf(System.currentTimeMillis()) }
    val context = LocalContext.current

    // 格式化日期显示
    val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    // 日期选择器
    val calendar = Calendar.getInstance()
    val datePickerDialog = DatePickerDialog(
        context,
        { _, year, month, dayOfMonth ->
            calendar.set(year, month, dayOfMonth)
            visitDate = calendar.timeInMillis
        },
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH),
        calendar.get(Calendar.DAY_OF_MONTH)
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                // 标题
                Text(
                    text = "添加足迹",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                // 地点名称
                Text(
                    text = adminName,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                // 级别标签
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.padding(bottom = 16.dp)
                ) {
                    Text(
                        text = level.displayName,
                        fontSize = 16.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 日期选择
                Text(
                    text = "访问日期",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium
                )

                OutlinedTextField(
                    value = dateFormat.format(Date(visitDate)),
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Default.DateRange,
                            contentDescription = "选择日期",
                            modifier = Modifier.clickable { datePickerDialog.show() }
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .clickable { datePickerDialog.show() }
                )

                Spacer(modifier = Modifier.height(16.dp))

                // 备注输入
                Text(
                    text = "备注（可选）",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    placeholder = { Text("输入备注...") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                )

                Spacer(modifier = Modifier.height(24.dp))

                // 按钮
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text("取消", fontSize = 18.sp)
                    }

                    Button(
                        onClick = {
                            val footprint = Footprint(
                                adminCode = adminCode,
                                adminName = adminName,
                                level = level,
                                visitDate = visitDate,
                                note = note.ifBlank { null }
                            )
                            onSave(footprint)
                        },
                        modifier = Modifier.size(64.dp, 48.dp)
                    ) {
                        Text("保存", fontSize = 18.sp)
                    }
                }
            }
        }
    }
}

/**
 * 编辑足迹对话框
 */
@Composable
fun EditFootprintDialog(
    footprint: Footprint,
    onDismiss: () -> Unit,
    onSave: (Footprint) -> Unit
) {
    var note by remember { mutableStateOf(footprint.note ?: "") }
    var visitDate by remember { mutableStateOf(footprint.visitDate) }
    val context = LocalContext.current

    val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    val calendar = Calendar.getInstance()
    calendar.timeInMillis = visitDate

    val datePickerDialog = DatePickerDialog(
        context,
        { _, year, month, dayOfMonth ->
            calendar.set(year, month, dayOfMonth)
            visitDate = calendar.timeInMillis
        },
        calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH),
        calendar.get(Calendar.DAY_OF_MONTH)
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
            ) {
                Text(
                    text = "编辑足迹",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                Text(
                    text = footprint.adminName,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "访问日期",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium
                )

                OutlinedTextField(
                    value = dateFormat.format(Date(visitDate)),
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Default.DateRange,
                            contentDescription = "选择日期",
                            modifier = Modifier.clickable { datePickerDialog.show() }
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .clickable { datePickerDialog.show() }
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "备注（可选）",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    placeholder = { Text("输入备注...") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                )

                Spacer(modifier = Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("删除", fontSize = 18.sp)
                    }

                    Row {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Text("取消", fontSize = 18.sp)
                        }

                        Button(
                            onClick = {
                                val updated = footprint.copy(
                                    visitDate = visitDate,
                                    note = note.ifBlank { null }
                                )
                                onSave(updated)
                            },
                            modifier = Modifier.size(64.dp, 48.dp)
                        ) {
                            Text("保存", fontSize = 18.sp)
                        }
                    }
                }
            }
        }
    }
}
