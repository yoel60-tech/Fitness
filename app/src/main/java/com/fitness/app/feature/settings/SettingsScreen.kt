package com.fitness.app.feature.settings

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.core.AppContainer
import com.fitness.core.util.DateTimes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    private val userId = container.currentUserId.orEmpty()

    private val _state = MutableStateFlow(SettingsState())
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            val profile = container.profiles.get(userId)
            _state.update {
                it.copy(
                    calorieGoal = profile?.dailyCalorieGoal?.toString() ?: "",
                    proteinGoal = profile?.dailyProteinGoal?.toString() ?: "",
                    hasFamily = profile?.familyId != null,
                )
            }
        }
    }

    fun onCalorieGoalChange(value: String) =
        _state.update { it.copy(calorieGoal = value.filter(Char::isDigit)) }

    fun onProteinGoalChange(value: String) =
        _state.update { it.copy(proteinGoal = value.filter(Char::isDigit)) }

    fun saveGoals() {
        viewModelScope.launch {
            container.profiles.setGoals(
                userId,
                _state.value.calorieGoal.toIntOrNull(),
                _state.value.proteinGoal.toIntOrNull(),
            )
            _state.update { it.copy(message = "היעדים נשמרו") }
        }
    }

    fun createInvite() {
        viewModelScope.launch {
            runCatching { container.profiles.createInvite() }
                .onSuccess { code -> _state.update { it.copy(inviteCode = code) } }
                .onFailure { e ->
                    _state.update { it.copy(message = e.message ?: "יצירת הקוד נכשלה") }
                }
        }
    }

    /** Downloads the workbook and hands it to another app to open or share. */
    fun exportRange(context: Context, days: Long) {
        viewModelScope.launch {
            _state.update { it.copy(exporting = true, message = null) }
            runCatching {
                val today = LocalDate.now()
                val bytes = container.remote.exportXlsx(
                    fromMillis = DateTimes.toEpochMillis(
                        DateTimes.startOfDayIso(today.minusDays(days))
                    ),
                    toMillis = DateTimes.toEpochMillis(DateTimes.endOfDayIso(today)),
                    timeZone = ZoneId.systemDefault().id,
                )
                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                val file = File(dir, "fitness-$today.xlsx")
                file.writeBytes(bytes)
                shareFile(context, file)
            }
                .onSuccess { _state.update { it.copy(exporting = false) } }
                .onFailure { e ->
                    _state.update { it.copy(exporting = false, message = e.message ?: "הייצוא נכשל") }
                }
        }
    }

    private fun shareFile(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "שיתוף הקובץ").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    fun signOut(onDone: () -> Unit) {
        container.remote.signOut()
        onDone()
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SettingsViewModel(container) }
        }
    }
}

data class SettingsState(
    val calorieGoal: String = "",
    val proteinGoal: String = "",
    val hasFamily: Boolean = false,
    val inviteCode: String? = null,
    val exporting: Boolean = false,
    val message: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenTerms: () -> Unit,
    onSignedOut: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) { viewModel.load() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("הגדרות") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowForward, contentDescription = "חזור")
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
            SectionCard("יעדים יומיים") {
                Row {
                    OutlinedTextField(
                        value = state.calorieGoal,
                        onValueChange = viewModel::onCalorieGoalChange,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        label = { Text("קלוריות") },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                        ),
                    )
                    OutlinedTextField(
                        value = state.proteinGoal,
                        onValueChange = viewModel::onProteinGoalChange,
                        modifier = Modifier.weight(1f),
                        label = { Text("חלבון (ג')") },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                        ),
                    )
                }
                Button(
                    onClick = viewModel::saveGoals,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                ) { Text("שמור יעדים") }
            }

            SectionCard("משפחה") {
                Text(
                    text = "הפק קוד הזמנה ושלח לבן משפחה כדי שיצטרף. הקוד תקף ל-7 ימים.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = viewModel::createInvite,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) { Text("הפק קוד הזמנה") }

                state.inviteCode?.let { code ->
                    Text(
                        text = code,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }

            SectionCard("ייצוא לאקסל") {
                Row {
                    OutlinedButton(
                        onClick = { viewModel.exportRange(context, 6) },
                        enabled = !state.exporting,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                    ) { Text("שבוע") }
                    OutlinedButton(
                        onClick = { viewModel.exportRange(context, 29) },
                        enabled = !state.exporting,
                        modifier = Modifier.weight(1f),
                    ) { Text("חודש") }
                }
                if (state.exporting) {
                    Text(
                        text = "מייצא…",
                        modifier = Modifier.padding(top = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            OutlinedButton(
                onClick = onOpenTerms,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) { Text("תנאי שימוש ומדיניות פרטיות") }

            OutlinedButton(
                onClick = { viewModel.signOut(onSignedOut) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp),
            ) { Text("התנתקות") }

            state.message?.let {
                Text(
                    text = it,
                    modifier = Modifier.padding(top = 16.dp),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
            content()
        }
    }
}
