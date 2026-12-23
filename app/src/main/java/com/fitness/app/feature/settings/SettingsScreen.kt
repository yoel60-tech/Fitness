package com.fitness.app.feature.settings

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.health.connect.client.PermissionController
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import com.fitness.app.ui.components.NumberArrows
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.fitness.app.feature.auth.googleWebClientId
import com.fitness.app.feature.auth.pickGoogleAccount
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.fitness.app.health.HEALTH_PERMISSIONS
import com.fitness.app.health.HealthAvailability
import com.fitness.app.health.HealthDataSource
import com.fitness.app.reminder.MeasurementReminder
import com.fitness.app.reminder.MeasurementReminderStore
import com.fitness.app.ui.components.FitnessCard
import com.fitness.app.ui.theme.FitnessShape
import com.fitness.app.ui.theme.HomeMetric
import com.fitness.app.ui.theme.LocalHomeMetrics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import com.fitness.app.ui.theme.LocalDarkTheme
import com.fitness.app.ui.theme.LocalPalette
import com.fitness.app.ui.theme.LocalThemeMode
import com.fitness.app.ui.theme.Palettes
import com.fitness.app.ui.theme.ThemeMode
import com.fitness.app.ui.components.AuroraBackground
import com.fitness.app.ui.theme.Space
import com.fitness.app.ui.theme.Tier
import com.fitness.core.AppContainer
import com.fitness.core.model.Profile
import com.fitness.core.model.DailySummary
import com.fitness.core.sync.WearSync
import com.fitness.core.util.DateTimes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZoneId

class SettingsViewModel(
    private val container: AppContainer,
    private val appContext: Context,
) : ViewModel() {

    private val userId = container.currentUserId.orEmpty()
    private val health = HealthDataSource(appContext)

    private val _state = MutableStateFlow(SettingsState())
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            val profile = container.profiles.get(userId)
            _state.update {
                it.copy(
                    calorieGoal = profile?.dailyCalorieGoal?.toString() ?: "",
                    proteinGoal = profile?.dailyProteinGoal?.toString() ?: "",
                    carbGoal = profile?.dailyCarbGoal?.toString() ?: "",
                    fatGoal = profile?.dailyFatGoal?.toString() ?: "",
                    hasFamily = profile?.familyId != null,
                    anonymous = container.remote.isAnonymous,
                    weight = profile?.weightKg?.let(::formatWeight) ?: "",
                    height = profile?.heightCm?.toString() ?: "",
                    birthYear = profile?.birthYear?.toString() ?: "",
                    sex = profile?.sex,
                )
            }
        }
        refreshHealthStatus()
    }

    fun refreshHealthStatus() {
        _state.update { it.copy(healthAvailability = health.availability()) }
        viewModelScope.launch {
            _state.update { it.copy(healthPermissionGranted = health.hasPermission()) }
        }
    }

    val healthPermissions: Set<String> get() = HEALTH_PERMISSIONS

    fun onCalorieGoalChange(value: String) =
        _state.update { it.copy(calorieGoal = value.filter(Char::isDigit)) }

    fun onProteinGoalChange(value: String) =
        _state.update { it.copy(proteinGoal = value.filter(Char::isDigit)) }

    fun onCarbGoalChange(value: String) =
        _state.update { it.copy(carbGoal = value.filter(Char::isDigit)) }

    fun onFatGoalChange(value: String) =
        _state.update { it.copy(fatGoal = value.filter(Char::isDigit)) }

    fun saveGoals() {
        viewModelScope.launch {
            // Recorded against today, so days already logged keep being
            // measured against the goal they were lived under.
            container.profiles.setGoals(
                userId,
                _state.value.calorieGoal.toIntOrNull(),
                _state.value.proteinGoal.toIntOrNull(),
                today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Jerusalem")).toString(),
                carbGoal = _state.value.carbGoal.toIntOrNull(),
                fatGoal = _state.value.fatGoal.toIntOrNull(),
            )
            _state.update { it.copy(message = "היעדים נשמרו") }
        }
    }

    fun onWeightChange(value: String) =
        _state.update { it.copy(weight = value.filter { c -> c.isDigit() || c == '.' }) }

    fun onHeightChange(value: String) =
        _state.update { it.copy(height = value.filter(Char::isDigit)) }

    fun onBirthYearChange(value: String) =
        _state.update { it.copy(birthYear = value.filter(Char::isDigit)) }

    fun onSexChange(value: String?) = _state.update { it.copy(sex = value) }

    /**
     * Entirely optional, and only ever used to estimate resting calories when
     * Health Connect has no BMR reading of its own — saving blank clears it.
     */
    fun saveBody() {
        viewModelScope.launch {
            val current = _state.value
            container.profiles.setBody(
                uid = userId,
                weightKg = current.weight.toDoubleOrNull(),
                heightCm = current.height.toIntOrNull(),
                birthYear = current.birthYear.toIntOrNull(),
                sex = current.sex,
            )
            _state.update { it.copy(message = "נתוני הגוף נשמרו") }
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
        val today = LocalDate.now()
        exportBetween(context, today.minusDays(days), today)
    }

    fun exportBetween(context: Context, from: LocalDate, to: LocalDate) {
        viewModelScope.launch {
            _state.update { it.copy(exporting = true, message = null) }
            runCatching {
                val bytes = container.remote.exportXlsx(
                    fromMillis = DateTimes.toEpochMillis(DateTimes.startOfDayIso(from)),
                    toMillis = DateTimes.toEpochMillis(DateTimes.endOfDayIso(to)),
                    timeZone = ZoneId.systemDefault().id,
                )
                val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                val file = File(dir, "fitness-$from--$to.xlsx")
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

    fun linkGoogle(activity: Context) {
        val webClientId = googleWebClientId(activity) ?: run {
            _state.update { it.copy(message = "החיבור לגוגל לא הוגדר בגרסה הזאת") }
            return
        }
        viewModelScope.launch {
            runCatching { container.remote.linkGoogle(pickGoogleAccount(activity, webClientId).idToken) }
                .onSuccess { _state.update { it.copy(anonymous = false, message = "חשבון Google חובר") } }
                .onFailure { e ->
                    if (e is GetCredentialCancellationException) return@onFailure
                    val text = if (e is FirebaseAuthUserCollisionException) {
                        "לחשבון Google הזה כבר יש נתונים משלו. בחר חשבון אחר."
                    } else {
                        "החיבור נכשל. נסה שוב."
                    }
                    _state.update { it.copy(message = text) }
                }
        }
    }

    /**
     * Deletes the account on the server, blanks the watch, then wipes this app's
     * storage — which also closes the app.
     */
    fun deleteAccount() {
        _state.update { it.copy(deleting = true) }
        viewModelScope.launch {
            runCatching { container.remote.deleteAccount() }
                .onSuccess {
                    runCatching { WearSync.push(appContext, DailySummary.empty("")) }
                    runCatching { WearSync.pushSavedEntries(appContext, emptyList()) }
                    runCatching { container.remote.signOut() }
                    appContext.getSystemService(ActivityManager::class.java).clearApplicationUserData()
                }
                .onFailure {
                    _state.update {
                        it.copy(deleting = false, message = "המחיקה לא הושלמה. בדוק חיבור ונסה שוב.")
                    }
                }
        }
    }

    fun signOut(onDone: () -> Unit) {
        container.remote.signOut()
        onDone()
    }

    companion object {
        fun factory(container: AppContainer, context: Context): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { SettingsViewModel(container, context.applicationContext) }
            }
    }
}

private fun formatWeight(kg: Double): String =
    if (kg % 1.0 == 0.0) kg.toInt().toString() else kg.toString()

data class SettingsState(
    val calorieGoal: String = "",
    val proteinGoal: String = "",
    val carbGoal: String = "",
    val fatGoal: String = "",
    val hasFamily: Boolean = false,
    val anonymous: Boolean = false,
    val deleting: Boolean = false,
    val inviteCode: String? = null,
    val exporting: Boolean = false,
    val message: String? = null,
    val weight: String = "",
    val height: String = "",
    val birthYear: String = "",
    val sex: String? = null,
    val healthAvailability: HealthAvailability = HealthAvailability.Unsupported,
    val healthPermissionGranted: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenMeasurements: () -> Unit,
    onOpenTerms: () -> Unit,
    onOpenFamily: () -> Unit,
    onSignedOut: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    var confirmSignOut by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showExportRange by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.load() }

    // Feedback belongs in a snackbar; the old trailing Text was invisible when
    // scrolled away and never cleared.
    LaunchedEffect(state.message) {
        state.message?.let { snackbarHostState.showSnackbar(it) }
    }

    val version = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "—"
    }

    AuroraBackground {

    Scaffold(

        containerColor = Color.Transparent,
        // Transparent has no contentColorFor, so it has to be named.
        contentColor = MaterialTheme.colorScheme.onSurface,
        topBar = {
            TopAppBar(
                title = { Text("הגדרות") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowForward, contentDescription = "חזור")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Space.gutter, vertical = Space.x4),
        ) {
            // Goals are the only thing on this screen that changes the rest of
            // the app, so they get the one raised card.
            SectionCard("יעדים יומיים", container = Tier.hero) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                    OutlinedTextField(
                        trailingIcon = { NumberArrows(state.calorieGoal,50.0, onChange = viewModel::onCalorieGoalChange) },
                        value = state.calorieGoal,
                        onValueChange = viewModel::onCalorieGoalChange,
                        modifier = Modifier.weight(1f),
                        label = { Text("קלוריות") },
                        placeholder = { Text("לא הוגדר") },
                        shape = FitnessShape.field,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Next) },
                        ),
                    )
                    OutlinedTextField(
                        trailingIcon = { NumberArrows(state.proteinGoal,5.0, onChange = viewModel::onProteinGoalChange) },
                        value = state.proteinGoal,
                        onValueChange = viewModel::onProteinGoalChange,
                        modifier = Modifier.weight(1f),
                        label = { Text("חלבון (ג')") },
                        placeholder = { Text("לא הוגדר") },
                        shape = FitnessShape.field,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                viewModel.saveGoals()
                            },
                        ),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                    OutlinedTextField(
                        value = state.carbGoal,
                        onValueChange = viewModel::onCarbGoalChange,
                        modifier = Modifier.weight(1f),
                        label = { Text("פחמימות (ג׳)") },
                        placeholder = { Text("לא הוגדר") },
                        shape = FitnessShape.field,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    OutlinedTextField(
                        value = state.fatGoal,
                        onValueChange = viewModel::onFatGoalChange,
                        modifier = Modifier.weight(1f),
                        label = { Text("שומן (ג׳)") },
                        placeholder = { Text("לא הוגדר") },
                        shape = FitnessShape.field,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                Button(
                    onClick = viewModel::saveGoals,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Space.x3)
                        .height(52.dp),
                    shape = FitnessShape.button,
                ) { Text("שמור יעדים", style = MaterialTheme.typography.labelLarge) }
            }

            SectionCard("מראה") {
                ThemeModePicker()
                PalettePicker()
            }

            SectionCard("מה מוצג במסך הבית") {
                HomeMetricsPicker()
            }

            SectionCard("חיבור ל-Health Connect") {
                HealthConnectSection(state = state, viewModel = viewModel)
            }

            SectionCard("נתוני גוף") {
                Text(
                    text = "אופציונלי — משמש רק להערכת קלוריות שנשרפות במנוחה, " +
                        "כשל-Health Connect אין מדידה משלו.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = Space.x3),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                    OutlinedTextField(
                        trailingIcon = { NumberArrows(state.weight,0.5, onChange = viewModel::onWeightChange) },
                        value = state.weight,
                        onValueChange = viewModel::onWeightChange,
                        modifier = Modifier.weight(1f),
                        label = { Text("משקל (ק\"ג)") },
                        supportingText = {
                            Text("מתעדכן מהמדידה השבועית האחרונה")
                        },
                        shape = FitnessShape.field,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Next,
                        ),
                    )
                    OutlinedTextField(
                        trailingIcon = { NumberArrows(state.height,1.0, onChange = viewModel::onHeightChange) },
                        value = state.height,
                        onValueChange = viewModel::onHeightChange,
                        modifier = Modifier.weight(1f),
                        label = { Text("גובה (ס\"מ)") },
                        shape = FitnessShape.field,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                        ),
                    )
                }
                Row(
                    modifier = Modifier.padding(top = Space.x2),
                    horizontalArrangement = Arrangement.spacedBy(Space.x2),
                ) {
                    OutlinedTextField(
                        trailingIcon = { NumberArrows(state.birthYear,1.0, onChange = viewModel::onBirthYearChange) },
                        value = state.birthYear,
                        onValueChange = viewModel::onBirthYearChange,
                        modifier = Modifier.weight(1f),
                        label = { Text("שנת לידה") },
                        shape = FitnessShape.field,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    )
                    SexToggle(
                        value = state.sex,
                        onChange = viewModel::onSexChange,
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedButton(
                    onClick = viewModel::saveBody,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Space.x3)
                        .height(52.dp),
                    shape = FitnessShape.button,
                ) { Text("שמור נתוני גוף") }
            }

            SectionCard("מדידות שבועיות") {
                MeasurementReminderSection()
                OutlinedButton(
                    onClick = onOpenMeasurements,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Space.x3)
                        .height(52.dp),
                    shape = FitnessShape.button,
                ) { Text("פתח מדידות") }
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
                        .padding(top = Space.x2)
                        .height(52.dp),
                    shape = FitnessShape.button,
                ) { Text("הפק קוד הזמנה") }

                state.inviteCode?.let { code ->
                    InviteCodeCard(
                        code = code,
                        onCopy = {
                            clipboard.setText(AnnotatedString(code))
                        },
                        onShare = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "קוד ההזמנה שלי למעקב תזונה: $code")
                            }
                            context.startActivity(Intent.createChooser(intent, "שיתוף הקוד"))
                        },
                    )
                }
            }

            SectionCard("ייצוא לאקסל") {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                    ExportButton(
                        label = "שבוע",
                        exporting = state.exporting,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.exportRange(context, 6) },
                    )
                    ExportButton(
                        label = "חודש",
                        exporting = state.exporting,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.exportRange(context, 29) },
                    )
                }
                OutlinedButton(
                    onClick = { showExportRange = true },
                    enabled = !state.exporting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Space.x2)
                        .height(52.dp),
                    shape = FitnessShape.button,
                ) { Text("טווח תאריכים…") }
            }

            if (state.anonymous) {
                SectionCard("שמירת הנתונים") {
                    Text(
                        "החשבון הזה קיים רק במכשיר הזה. חבר חשבון Google כדי שלא יאבד.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Button(
                        onClick = { viewModel.linkGoogle(context) },
                        modifier = Modifier.fillMaxWidth().padding(top = Space.x2),
                        shape = FitnessShape.button,
                    ) { Text("חיבור חשבון Google") }
                }
            }

            if (!state.hasFamily) {
                OutlinedButton(
                    onClick = onOpenFamily,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Space.x6)
                        .height(52.dp),
                    shape = FitnessShape.button,
                ) { Text("יצירת משפחה או הצטרפות עם קוד") }
            }

            OutlinedButton(
                onClick = onOpenTerms,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Space.x6)
                    .height(52.dp),
                shape = FitnessShape.button,
            ) { Text("תנאי שימוש ומדיניות פרטיות") }

            OutlinedButton(
                onClick = { confirmSignOut = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Space.x6)
                    .height(52.dp),
                shape = FitnessShape.button,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.error,
                ),
                colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) { Text("התנתקות") }

            TextButton(
                onClick = { confirmDelete = true },
                enabled = !state.deleting,
                modifier = Modifier.fillMaxWidth().padding(top = Space.x2),
            ) {
                Text(
                    if (state.deleting) "מוחק…" else "מחיקת חשבון וכל הנתונים",
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Text(
                text = "גרסה $version",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Space.x6, bottom = Space.x4),
            )
        }
    }

    if (showExportRange) {
        ExportRangeDialog(
            onDismiss = { showExportRange = false },
            onConfirm = { from, to -> viewModel.exportBetween(context, from, to) },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            shape = FitnessShape.hero,
            title = { Text("למחוק את החשבון?") },
            text = {
                Text(
                    "היומן, המדידות, האימונים והפרופיל יימחקו לצמיתות, בלי אפשרות שחזור. " +
                        "אם יש בני משפחה נוספים, המנות המשותפות יישארו להם. " +
                        "בסיום האפליקציה תיסגר.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.deleteAccount()
                }) {
                    Text("מחק לצמיתות", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("ביטול") }
            },
        )
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            shape = FitnessShape.hero,
            title = { Text("להתנתק?") },
            text = {
                Text(
                    if (state.anonymous) {
                        "החשבון לא מחובר ל-Google: אחרי התנתקות לא תהיה דרך לחזור לנתונים."
                    } else {
                        "תצטרך להתחבר שוב בפעם הבאה."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    viewModel.signOut(onSignedOut)
                }) {
                    Text("התנתק", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) { Text("ביטול") }
            },
        )
    }
}
    }

@Composable
private fun InviteCodeCard(code: String, onCopy: () -> Unit, onShare: () -> Unit) {
    FitnessCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Space.x3),
        container = MaterialTheme.colorScheme.tertiaryContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Space.x4),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = code,
                style = MaterialTheme.typography.headlineMedium,
                letterSpacing = 4.sp,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Text(
                text = "הקוד תקף ל-7 ימים",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(top = Space.x1),
            )
            Row(
                modifier = Modifier.padding(top = Space.x2),
                horizontalArrangement = Arrangement.spacedBy(Space.x2),
            ) {
                TextButton(onClick = onShare) {
                    Icon(
                        Icons.Outlined.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text("שתף", modifier = Modifier.padding(start = Space.x1))
                }
                TextButton(onClick = onCopy) {
                    Icon(
                        Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text("העתק", modifier = Modifier.padding(start = Space.x1))
                }
            }
        }
    }
}

@Composable
private fun ExportButton(
    label: String,
    exporting: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = !exporting,
        modifier = modifier.height(52.dp),
        shape = FitnessShape.button,
    ) {
        if (exporting) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
            )
            Spacer(Modifier.size(Space.x2))
        }
        Text(label)
    }
}

@Composable
private fun HealthConnectSection(state: SettingsState, viewModel: SettingsViewModel) {
    val requestPermissions = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract(),
    ) { viewModel.refreshHealthStatus() }

    when (state.healthAvailability) {
        HealthAvailability.Available -> {
            if (state.healthPermissionGranted) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "מחובר — קלוריות שנשרפו וצעדים מוצגים במסך היום",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = Space.x2),
                    )
                }
            } else {
                Text(
                    text = "מציג כמה קלוריות נשרפו וכמה צעדים נעשו היום, לצפייה בלבד — " +
                        "זה לעולם לא משנה את היעד.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { requestPermissions.launch(viewModel.healthPermissions) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Space.x2)
                        .height(52.dp),
                    shape = FitnessShape.button,
                ) { Text("חבר את Health Connect") }
            }
        }

        HealthAvailability.NotInstalled -> Text(
            text = "צריך לעדכן את אפליקציית Health Connect כדי להציג קלוריות שנשרפו וצעדים.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        HealthAvailability.Unsupported -> Text(
            text = "Health Connect לא זמין במכשיר הזה.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SexToggle(value: String?, onChange: (String?) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = "מין",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.padding(top = Space.x1),
            horizontalArrangement = Arrangement.spacedBy(Space.x1),
        ) {
            SexOption(
                label = "זכר",
                selected = value == Profile.SEX_MALE,
                onClick = { onChange(if (value == Profile.SEX_MALE) null else Profile.SEX_MALE) },
                modifier = Modifier.weight(1f),
            )
            SexOption(
                label = "נקבה",
                selected = value == Profile.SEX_FEMALE,
                onClick = { onChange(if (value == Profile.SEX_FEMALE) null else Profile.SEX_FEMALE) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SexOption(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else Tier.content
    val content = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    FitnessCard(
        modifier = modifier.height(48.dp),
        container = container,
        shape = FitnessShape.field,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onClick),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = label, color = content, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * The palette picker.
 *
 * Every swatch is drawn from the palette's own seeds in the mode the phone is
 * currently in, so what the row shows is what tapping it produces — a picker
 * that previews a light palette while the phone is dark would be lying.
 */
@Composable
private fun PalettePicker() {
    val palette = LocalPalette.current
    val dark = LocalDarkTheme.current

    Column(verticalArrangement = Arrangement.spacedBy(Space.x2)) {
        Palettes.all.forEach { option ->
            val selected = option.id == palette.current.id
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(FitnessShape.item)
                    .selectable(
                        selected = selected,
                        role = Role.RadioButton,
                        onClick = { palette.select(option) },
                    )
                    .background(
                        if (selected) MaterialTheme.colorScheme.primaryContainer
                        else androidx.compose.ui.graphics.Color.Transparent,
                    )
                    .heightIn(min = 56.dp)
                    .padding(horizontal = Space.x3, vertical = Space.x2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.x3),
            ) {
                // Page, calories, protein — the three colours that decide
                // whether a palette works, in the order the eye meets them.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(-6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    option.swatches(dark).forEach { swatch ->
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                        )
                    }
                }

                Text(
                    text = option.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )

                if (selected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "נבחר",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }

        Text(
            text = "הבחירה נשמרת על המכשיר הזה בלבד — לכל אחד המראה שלו.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Space.x1, start = Space.x3),
        )
    }
}

/**
 * The Friday-morning reminder toggle.
 *
 * The switch reflects whether a notification would actually be seen, not just
 * whether the setting is stored: on API 33+ the permission can be refused, or
 * revoked later from system settings, and a switch reading "on" while nothing
 * ever fires is worse than no switch at all.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MeasurementReminderSection() {
    val context = LocalContext.current

    var enabled by remember {
        mutableStateOf(
            MeasurementReminderStore.isEnabled(context) && MeasurementReminder.canNotify(context),
        )
    }
    var time by remember { mutableStateOf(MeasurementReminderStore.time(context)) }
    var showTimePicker by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf(false) }

    fun turnOn() {
        MeasurementReminderStore.setEnabled(context, true)
        MeasurementReminder.sync(context)
        enabled = true
        blocked = false
    }

    fun turnOff() {
        MeasurementReminderStore.setEnabled(context, false)
        MeasurementReminder.sync(context)
        enabled = false
        blocked = false
    }

    val requestPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        // On refusal the switch has to snap back — leaving it on would promise
        // a notification the system will never deliver.
        if (granted) turnOn() else { turnOff(); blocked = true }
    }

    Text(
        text = "תזכורת בבוקר יום שישי לשקול ולמדוד. אם כבר נרשמה מדידה השבוע, " +
            "ההתראה מדלגת על אותו שבוע.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = Space.x3),
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("תזכורת שבועית", modifier = Modifier.weight(1f))
        Switch(
            checked = enabled,
            onCheckedChange = { wanted ->
                when {
                    !wanted -> turnOff()
                    MeasurementReminder.canNotify(context) -> turnOn()
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                        requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    // Below 33 there is no runtime permission to ask for, so a
                    // refusal here means notifications are off for the whole app.
                    else -> blocked = true
                }
            },
        )
    }

    if (blocked) {
        Text(
            text = "אין הרשאה להתראות — התזכורת לא תופיע.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = Space.x2),
        )
        TextButton(
            onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            },
        ) { Text("פתח הגדרות התראות") }
    }

    if (enabled) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Space.x2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("שעה", modifier = Modifier.weight(1f))
            TextButton(onClick = { showTimePicker = true }) {
                Text(String.format(java.util.Locale.US, "%02d:%02d", time.hour, time.minute))
            }
        }
    }

    if (showTimePicker) {
        val pickerState = rememberTimePickerState(
            initialHour = time.hour,
            initialMinute = time.minute,
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("שעת התזכורת") },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        time = java.time.LocalTime.of(pickerState.hour, pickerState.minute)
                        MeasurementReminderStore.setTime(context, time)
                        MeasurementReminder.sync(context)
                        showTimePicker = false
                    },
                ) { Text("שמור") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("ביטול") }
            },
        )
    }
}

/**
 * Which secondary figures the home screen shows under the hero.
 *
 * Capped at three: past that the row stops being something taken in at a
 * glance, which is the only reason it exists rather than a chart.
 */
/**
 * Any span of days, not just the two presets.
 *
 * The picker reports UTC midnight, never local midnight, so the millis are read
 * back at [ZoneOffset.UTC]. Converting them through the device zone — which is
 * what the eaten-at chip in the meal screen does — shifts every chosen date by
 * a day for anyone west of Greenwich and silently exports the wrong week.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportRangeDialog(
    onDismiss: () -> Unit,
    onConfirm: (LocalDate, LocalDate) -> Unit,
) {
    val pickerState = rememberDateRangePickerState()

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = pickerState.selectedStartDateMillis != null &&
                    pickerState.selectedEndDateMillis != null,
                onClick = {
                    val from = pickerState.selectedStartDateMillis?.let(::utcDate)
                    val to = pickerState.selectedEndDateMillis?.let(::utcDate)
                    if (from != null && to != null) onConfirm(from, to)
                    onDismiss()
                },
            ) { Text("ייצא") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ביטול") } },
    ) {
        DateRangePicker(state = pickerState, showModeToggle = false)
    }
}

private fun utcDate(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

/**
 * Light, dark, or whatever the phone says.
 *
 * Three options rather than a switch: "follow the phone" is a real answer and
 * the one most people want, and a two-state toggle cannot express it — it would
 * force everyone to re-decide manually every time the phone changes itself.
 */
@Composable
private fun ThemeModePicker() {
    val theme = LocalThemeMode.current

    Text(
        text = "נשמר על המכשיר הזה בלבד.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = Space.x3),
    )

    Row(modifier = Modifier.fillMaxWidth()) {
        ThemeMode.entries.forEach { mode ->
            val selected = mode == theme.current
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = Space.x1)
                    .clip(FitnessShape.field)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primaryContainer
                        else Color.Transparent,
                    )
                    .selectable(
                        selected = selected,
                        role = Role.RadioButton,
                        onClick = { theme.set(mode) },
                    )
                    .padding(vertical = Space.x3),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    Spacer(Modifier.height(Space.x4))
}

@Composable
private fun HomeMetricsPicker() {
    val metrics = LocalHomeMetrics.current
    val chosen = metrics.current

    Text(
        text = "עד שלושה ערכים, מתחת לכרטיס הראשי. הבחירה נשמרת על המכשיר הזה בלבד.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = Space.x3),
    )

    HomeMetric.entries.forEach { metric ->
        val selected = metric in chosen
        val enabled = metrics.canAdd(metric)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = Space.x1)
                .clip(FitnessShape.field)
                .background(
                    if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                )
                .selectable(
                    selected = selected,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onClick = { metrics.toggle(metric) },
                )
                .padding(horizontal = Space.x3, vertical = Space.x3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = metric.label,
                modifier = Modifier.weight(1f),
                color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (selected) {
                Icon(Icons.Default.Check, contentDescription = null)
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    container: androidx.compose.ui.graphics.Color = Tier.content,
    content: @Composable () -> Unit,
) {
    FitnessCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = Space.between),
        container = container,
    ) {
        Column(modifier = Modifier.padding(Space.x4)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = Space.x3),
            )
            content()
        }
    }
}
