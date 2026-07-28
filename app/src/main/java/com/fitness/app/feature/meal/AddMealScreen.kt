package com.fitness.app.feature.meal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fitness.app.feature.today.formatGrams
import com.fitness.core.model.ParsedItem
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddMealScreen(
    viewModel: AddMealViewModel,
    entryId: String? = null,
    savedMealId: String? = null,
    onClose: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(entryId, savedMealId) {
        entryId?.let { viewModel.loadForEdit(it) }
        savedMealId?.let { viewModel.loadFromSavedMeal(it) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.isEditing) "עריכת ארוחה" else "הוספת ארוחה") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "סגור")
                    }
                },
                actions = {
                    if (state.isEditing) {
                        IconButton(onClick = { viewModel.delete(onClose) }) {
                            Icon(Icons.Default.Delete, contentDescription = "מחק")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            when (state.stage) {
                Stage.INPUT -> InputStage(state, viewModel)
                Stage.LOADING -> LoadingStage()
                Stage.CLARIFY -> ClarifyStage(state, viewModel)
                Stage.PREVIEW -> PreviewStage(state, viewModel, onClose)
            }

            state.error?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun InputStage(state: AddMealState, viewModel: AddMealViewModel) {
    Text(
        text = "מה אכלת?",
        style = MaterialTheme.typography.titleMedium,
    )
    OutlinedTextField(
        value = state.text,
        onValueChange = viewModel::onTextChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        placeholder = { Text("לדוגמה: 2 ביצים, פרוסת לחם וכוס קפה עם חלב") },
        minLines = 3,
    )
    Button(
        onClick = viewModel::parse,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        enabled = state.text.isNotBlank(),
    ) {
        Text("חשב ערכים")
    }
}

@Composable
private fun LoadingStage() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Text(
            text = "מחשב…",
            modifier = Modifier.padding(top = 16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ClarifyStage(state: AddMealState, viewModel: AddMealViewModel) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = state.question,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(16.dp),
        )
    }
    OutlinedTextField(
        value = state.answer,
        onValueChange = viewModel::onAnswerChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        placeholder = { Text("התשובה שלך") },
    )
    Button(
        onClick = viewModel::submitAnswer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        enabled = state.answer.isNotBlank(),
    ) {
        Text("המשך")
    }
}

@Composable
private fun PreviewStage(
    state: AddMealState,
    viewModel: AddMealViewModel,
    onClose: () -> Unit,
) {
    var showSaveMealDialog by remember { mutableStateOf(false) }

    EatenAtPicker(state.eatenAt, viewModel::setEatenAt)

    if (state.notes.isNotBlank()) {
        Text(
            text = state.notes,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    if (state.lowConfidence) {
        Text(
            text = "חלק מהערכים הם הערכה גסה — כדאי לעבור עליהם",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.padding(top = 4.dp),
        )
    }

    state.items.forEachIndexed { index, item ->
        EditableItemRow(
            item = item,
            onChange = { viewModel.updateItem(index, it) },
            onRemove = { viewModel.removeItem(index) },
        )
    }

    TextButton(
        onClick = viewModel::addBlankItem,
        modifier = Modifier.padding(top = 4.dp),
    ) {
        Text("+ הוסף פריט")
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("סה\"כ", fontWeight = FontWeight.Bold)
            Text(
                text = "${state.totalCalories} קק\"ל · ${formatGrams(state.totalProtein)} ג' חלבון",
                fontWeight = FontWeight.Bold,
            )
        }
    }

    Button(
        onClick = { viewModel.save(onClose) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        enabled = state.items.any { it.name.isNotBlank() },
    ) {
        Text(if (state.isEditing) "שמור שינויים" else "שמור ליומן")
    }

    OutlinedButton(
        onClick = { showSaveMealDialog = true },
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        Text("שמור גם כמנה קבועה")
    }

    if (showSaveMealDialog) {
        SaveAsMealDialog(
            defaultName = state.text.take(40),
            onDismiss = { showSaveMealDialog = false },
            onConfirm = { name, share ->
                viewModel.saveAsSavedMeal(name, share)
                showSaveMealDialog = false
            },
        )
    }
}

@Composable
private fun EditableItemRow(
    item: ParsedItem,
    onChange: (ParsedItem) -> Unit,
    onRemove: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = item.name,
                    onValueChange = { onChange(item.copy(name = it)) },
                    modifier = Modifier.weight(1f),
                    label = { Text("מזון") },
                    singleLine = true,
                )
                IconButton(onClick = onRemove) {
                    Icon(Icons.Default.Delete, contentDescription = "הסר פריט")
                }
            }
            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NumberField(
                    value = item.quantity,
                    label = "כמות",
                    modifier = Modifier.weight(1f),
                    onValueChange = { onChange(item.copy(quantity = it)) },
                )
                OutlinedTextField(
                    value = item.unit,
                    onValueChange = { onChange(item.copy(unit = it)) },
                    modifier = Modifier.weight(1f),
                    label = { Text("יחידה") },
                    singleLine = true,
                )
            }
            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NumberField(
                    value = item.calories.toDouble(),
                    label = "קלוריות",
                    modifier = Modifier.weight(1f),
                    onValueChange = { onChange(item.copy(calories = it.toInt())) },
                )
                NumberField(
                    value = item.proteinG,
                    label = "חלבון (ג')",
                    modifier = Modifier.weight(1f),
                    onValueChange = { onChange(item.copy(proteinG = it)) },
                )
            }
        }
    }
}

@Composable
private fun NumberField(
    value: Double,
    label: String,
    modifier: Modifier = Modifier,
    onValueChange: (Double) -> Unit,
) {
    // Keeps its own text so a half-typed value like "1." isn't wiped out.
    var text by remember(value) { mutableStateOf(formatGrams(value)) }
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            text = input
            input.replace(',', '.').toDoubleOrNull()?.let(onValueChange)
        },
        modifier = modifier,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
        ),
    )
}

/** Date + time of the meal — this is what makes late entry land on the right day. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EatenAtPicker(value: LocalDateTime, onChange: (LocalDateTime) -> Unit) {
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(onClick = { showDate = true }, modifier = Modifier.weight(1f)) {
            Text(value.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
        }
        OutlinedButton(onClick = { showTime = true }, modifier = Modifier.weight(1f)) {
            Text(value.format(DateTimeFormatter.ofPattern("HH:mm")))
        }
    }

    if (showDate) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = value.atZone(ZoneId.systemDefault())
                .toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val picked = Instant.ofEpochMilli(millis)
                            .atZone(ZoneId.systemDefault()).toLocalDate()
                        onChange(LocalDateTime.of(picked, value.toLocalTime()))
                    }
                    showDate = false
                }) { Text("אישור") }
            },
            dismissButton = {
                TextButton(onClick = { showDate = false }) { Text("ביטול") }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showTime) {
        val timeState = rememberTimePickerState(
            initialHour = value.hour,
            initialMinute = value.minute,
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { showTime = false },
            confirmButton = {
                TextButton(onClick = {
                    onChange(
                        value.withHour(timeState.hour).withMinute(timeState.minute)
                    )
                    showTime = false
                }) { Text("אישור") }
            },
            dismissButton = {
                TextButton(onClick = { showTime = false }) { Text("ביטול") }
            },
            text = { TimePicker(state = timeState) },
        )
    }
}

@Composable
private fun SaveAsMealDialog(
    defaultName: String,
    onDismiss: () -> Unit,
    onConfirm: (String, Boolean) -> Unit,
) {
    var name by remember { mutableStateOf(defaultName) }
    var share by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("שמירה כמנה קבועה") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("שם המנה") },
                    singleLine = true,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("שתף עם המשפחה")
                    Switch(checked = share, onCheckedChange = { share = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name, share) },
                enabled = name.isNotBlank(),
            ) { Text("שמור") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("ביטול") }
        },
    )
}
