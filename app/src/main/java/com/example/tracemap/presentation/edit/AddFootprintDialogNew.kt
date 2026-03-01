package com.example.tracemap.presentation.edit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.tracemap.data.repository.AreaCodeRepository
import com.example.tracemap.domain.model.AdminCode
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.presentation.components.InfoDialog
import com.example.tracemap.util.ErrorLogger
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Hilt EntryPoint for accessing AreaCodeRepository from Composable
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AreaCodeRepositoryEntryPoint {
    fun areaCodeRepository(): AreaCodeRepository
}

/**
 * 添加足迹对话框（带多级下拉选择，使用area_code_2024.json数据）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddFootprintDialogNew(
    onDismiss: () -> Unit,
    editViewModel: EditViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // Get AreaCodeRepository via EntryPoint
    val areaCodeRepository = remember {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            AreaCodeRepositoryEntryPoint::class.java
        ).areaCodeRepository()
    }

    var selectedDate by remember { mutableStateOf(System.currentTimeMillis()) }
    var showDatePicker by remember { mutableStateOf(false) }

    // 省份选择
    var selectedProvince by remember { mutableStateOf<Pair<String, String>?>(null) }

    // 城市选择
    var selectedCity by remember { mutableStateOf<Pair<String, String>?>(null) }

    // 区县选择
    var selectedCounty by remember { mutableStateOf<Pair<String, String>?>(null) }

    // 备注
    var note by remember { mutableStateOf("") }

    // 成功/错误状态
    var showSuccessDialog by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    // 数据加载状态
    var provinces by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var availableCities by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var availableCounties by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var isLoadingProvinces by remember { mutableStateOf(false) }
    var isLoadingCities by remember { mutableStateOf(false) }
    var isLoadingCounties by remember { mutableStateOf(false) }

    // 加载省份数据
    LaunchedEffect(Unit) {
        if (provinces.isEmpty()) {
            isLoadingProvinces = true
            try {
                provinces = areaCodeRepository.getProvinces()
            } catch (e: Exception) {
                ErrorLogger.logError(context, e, "LoadProvinces")
                errorMessage = "加载省份数据失败: ${e.message}"
            } finally {
                isLoadingProvinces = false
            }
        }
    }

    // 加载城市数据
    LaunchedEffect(selectedProvince) {
        selectedCity = null
        selectedCounty = null
        availableCounties = emptyList()
        if (selectedProvince != null) {
            isLoadingCities = true
            try {
                availableCities = areaCodeRepository.getCities(selectedProvince!!.first)
            } catch (e: Exception) {
                ErrorLogger.logError(context, e, "LoadCities")
                errorMessage = "加载城市数据失败: ${e.message}"
                availableCities = emptyList()
            } finally {
                isLoadingCities = false
            }
        } else {
            availableCities = emptyList()
        }
    }

    // 加载区县数据
    LaunchedEffect(selectedCity) {
        selectedCounty = null
        if (selectedProvince != null && selectedCity != null) {
            isLoadingCounties = true
            try {
                availableCounties = areaCodeRepository.getCounties(selectedProvince!!.first, selectedCity!!.first)
            } catch (e: Exception) {
                ErrorLogger.logError(context, e, "LoadCounties")
                errorMessage = "加载区县数据失败: ${e.message}"
                availableCounties = emptyList()
            } finally {
                isLoadingCounties = false
            }
        } else {
            availableCounties = emptyList()
        }
    }

    // 格式化日期
    val dateFormat = SimpleDateFormat("yyyy年MM月dd日", Locale.getDefault())

    // 对话框状态：0=主表单, 1=选择省份, 2=选择城市, 3=选择区县
    var dialogState by remember { mutableStateOf(0) }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !isSaving,
            dismissOnClickOutside = !isSaving,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            when (dialogState) {
                0 -> {
                    // 主表单
                    Column(
                        modifier = Modifier
                            .padding(20.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        // 标题
                        Text(
                            text = "添加足迹",
                            fontSize = 22.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(bottom = 20.dp)
                        )

                        Divider(modifier = Modifier.padding(bottom = 16.dp))

                        // 日期选择
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .clickable { showDatePicker = true },
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DateRange,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = dateFormat.format(Date(selectedDate)),
                                    fontSize = 18.sp
                                )
                            }
                        }

                        // 省份选择行
                        Card(
                            onClick = { dialogState = 1 },
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selectedProvince == null) Color.Gray else MaterialTheme.colorScheme.primary
                            ),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "省份",
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = selectedProvince?.second ?: "请选择省份",
                                        fontSize = 18.sp,
                                        color = if (selectedProvince == null)
                                            Color.Gray.copy(alpha = 0.6f)
                                        else
                                            MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        // 城市选择行
                        Card(
                            onClick = {
                                if (selectedProvince != null) {
                                    dialogState = 2
                                }
                            },
                            enabled = selectedProvince != null,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selectedCity == null) Color.Gray else MaterialTheme.colorScheme.primary
                            ),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "城市",
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = selectedCity?.second ?: "请选择城市",
                                        fontSize = 18.sp,
                                        color = if (selectedCity == null)
                                            Color.Gray.copy(alpha = 0.6f)
                                        else
                                            MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        // 区县选择行
                        Card(
                            onClick = {
                                if (selectedCity != null) {
                                    dialogState = 3
                                }
                            },
                            enabled = selectedCity != null,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selectedCounty == null) Color.Gray else MaterialTheme.colorScheme.primary
                            ),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "区县",
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = selectedCounty?.second ?: "请选择区县（可选）",
                                        fontSize = 18.sp,
                                        color = if (selectedCounty == null)
                                            Color.Gray.copy(alpha = 0.6f)
                                        else
                                            MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        // 备注输入
                        Text(
                            text = "备注（可选）",
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        TextField(
                            value = note,
                            onValueChange = { note = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            placeholder = { Text("添加备注信息...", fontSize = 16.sp) }
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        // 按钮
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                enabled = !isSaving,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                if (isSaving) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Text("取消", fontSize = 18.sp)
                                }
                            }

                            Button(
                                onClick = {
                                    isSaving = true
                                    val adminCode = selectedProvince?.first ?: "00"
                                    val cityCode = selectedCity?.first ?: "00"
                                    val countyCode = selectedCounty?.first ?: "00"
                                    val fullCode = "156$adminCode$cityCode$countyCode"

                                    val locationName = listOfNotNull(
                                        selectedProvince?.second,
                                        selectedCity?.second,
                                        selectedCounty?.second
                                    ).joinToString("")

                                    val footprint = Footprint(
                                        adminCode = fullCode,
                                        adminName = locationName,
                                        level = when {
                                            selectedCounty != null -> AdminLevel.COUNTY
                                            selectedCity != null -> AdminLevel.CITY
                                            else -> AdminLevel.PROVINCE
                                        },
                                        visitDate = selectedDate,
                                        note = note.ifBlank { null }
                                    )

                                    // 添加到数据库
                                    coroutineScope.launch {
                                        try {
                                            editViewModel.addFootprint(footprint)
                                            showSuccessDialog = true
                                            isSaving = false
                                        } catch (e: Exception) {
                                            ErrorLogger.logError(context, e, "AddFootprint")
                                            errorMessage = e.message ?: "添加失败"
                                            isSaving = false
                                        }
                                    }
                                },
                                enabled = selectedProvince != null && !isSaving,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                if (isSaving) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White
                                    )
                                } else {
                                    Text("添加", fontSize = 18.sp)
                                }
                            }
                        }
                    }
                }
                1 -> {
                    // 选择省份
                    SelectLocationView(
                        title = "选择省份",
                        items = provinces,
                        isLoading = isLoadingProvinces,
                        selectedItem = selectedProvince,
                        onItemSelected = { province ->
                            selectedProvince = province
                            dialogState = 0
                        },
                        onBack = { dialogState = 0 }
                    )
                }
                2 -> {
                    // 选择城市
                    SelectLocationView(
                        title = "选择城市",
                        items = availableCities,
                        isLoading = isLoadingCities,
                        selectedItem = selectedCity,
                        onItemSelected = { city ->
                            selectedCity = city
                            dialogState = 0
                        },
                        onBack = { dialogState = 0 }
                    )
                }
                3 -> {
                    // 选择区县
                    SelectLocationView(
                        title = "选择区县",
                        items = availableCounties,
                        isLoading = isLoadingCounties,
                        selectedItem = selectedCounty,
                        onItemSelected = { county ->
                            selectedCounty = county
                            dialogState = 0
                        },
                        onBack = { dialogState = 0 }
                    )
                }
            }
        }
    }

    // 日期选择对话框
    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = selectedDate
        )

        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let {
                            selectedDate = it
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("确定", fontSize = 18.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("取消", fontSize = 18.sp)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    // 成功提示对话框
    if (showSuccessDialog) {
        InfoDialog(
            title = "添加成功",
            message = "足迹已添加到数据库",
            onDismiss = {
                showSuccessDialog = false
                onDismiss()
            }
        )
    }

    // 错误提示对话框
    errorMessage?.let { error ->
        InfoDialog(
            title = "添加失败",
            message = error,
            onDismiss = { errorMessage = null }
        )
    }
}

@Composable
private fun SelectLocationView(
    title: String,
    items: List<Pair<String, String>>,
    isLoading: Boolean,
    selectedItem: Pair<String, String>?,
    onItemSelected: (Pair<String, String>) -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .padding(20.dp)
            .fillMaxWidth()
            .heightIn(max = 500.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            TextButton(onClick = onBack) {
                Text("返回", fontSize = 16.sp)
            }
        }
        Divider(modifier = Modifier.padding(vertical = 8.dp))

        if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(40.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(40.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "暂无数据",
                    fontSize = 16.sp,
                    color = Color.Gray
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items) { (code, name) ->
                    val isSelected = selectedItem?.first == code
                    Card(
                        onClick = { onItemSelected(code to name) },
                        border = if (isSelected)
                            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                        else
                            BorderStroke(1.dp, Color.Gray),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected)
                                MaterialTheme.colorScheme.primaryContainer
                            else
                                MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = name,
                            fontSize = 18.sp,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
        }
    }
}
