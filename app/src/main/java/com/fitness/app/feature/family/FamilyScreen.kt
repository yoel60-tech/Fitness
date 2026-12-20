package com.fitness.app.feature.family

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.app.ui.components.FitnessCard
import com.fitness.app.ui.theme.FitnessShape
import com.fitness.app.ui.theme.Space
import com.fitness.core.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Shown once, right after sign-in, until the user belongs to a family: either
 * start one or join an existing one with a code.
 */
class FamilyViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(FamilyState())
    val state: StateFlow<FamilyState> = _state.asStateFlow()

    fun onFamilyNameChange(value: String) = _state.update { it.copy(familyName = value) }
    fun onCodeChange(value: String) = _state.update { it.copy(code = value) }

    fun createFamily(onDone: () -> Unit) {
        val name = _state.value.familyName.trim()
        if (name.isEmpty()) return
        run(onDone) { container.profiles.createFamily(name) }
    }

    fun joinFamily(onDone: () -> Unit) {
        val code = _state.value.code.trim()
        if (code.isEmpty()) return
        run(onDone) { container.profiles.redeemInvite(code) }
    }

    private fun run(onDone: () -> Unit, block: suspend () -> Unit) {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            runCatching { block() }
                .onSuccess {
                    // The Cloud Function wrote familyId; the profile listener
                    // picks it up on its own.
                    _state.update { it.copy(loading = false) }
                    onDone()
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            loading = false,
                            // The server's message says which of expired/used/invalid it was.
                            error = error.message ?: "הפעולה נכשלה",
                        )
                    }
                }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { FamilyViewModel(container) }
        }
    }
}

data class FamilyState(
    val familyName: String = "",
    val code: String = "",
    val loading: Boolean = false,
    val error: String? = null,
)

private const val ACTION_CREATE = "create"
private const val ACTION_JOIN = "join"

@Composable
fun FamilyScreen(viewModel: FamilyViewModel, onDone: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Which button was pressed, so the indicator can sit inside it instead of
    // wiping the screen.
    var pending by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.loading) {
        if (!state.loading) pending = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(Space.x6),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "הצטרפות למשפחה",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )

        // The first person to open the app cannot have a code, so opening a
        // family comes first.
        FitnessCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Space.x6),
        ) {
            Column(modifier = Modifier.padding(Space.x4)) {
                Text("אני פותח משפחה חדשה", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = state.familyName,
                    onValueChange = viewModel::onFamilyNameChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Space.x2),
                    label = { Text("שם המשפחה") },
                    shape = FitnessShape.field,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
                ActionButton(
                    label = "צור משפחה",
                    loading = pending == ACTION_CREATE,
                    enabled = state.familyName.isNotBlank() && !state.loading,
                    onClick = {
                        pending = ACTION_CREATE
                        viewModel.createFamily(onDone)
                    },
                )
            }
        }

        FitnessCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Space.x3),
        ) {
            Column(modifier = Modifier.padding(Space.x4)) {
                Text("יש לי קוד הזמנה", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = state.code,
                    onValueChange = viewModel::onCodeChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Space.x2),
                    label = { Text("קוד") },
                    shape = FitnessShape.field,
                    singleLine = true,
                    // redeemInvite uppercases the code, so the field matches it.
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Done,
                    ),
                )
                ActionButton(
                    label = "הצטרף",
                    loading = pending == ACTION_JOIN,
                    enabled = state.code.isNotBlank() && !state.loading,
                    onClick = {
                        pending = ACTION_JOIN
                        viewModel.joinFamily(onDone)
                    },
                )
            }
        }

        state.error?.let { message ->
            FitnessCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = Space.x4),
                container = MaterialTheme.colorScheme.errorContainer,
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(Space.x4),
                    textAlign = TextAlign.Center,
                )
            }
        }

        TextButton(
            onClick = onDone,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Space.x3),
        ) { Text("דלג לעכשיו") }
    }
}

@Composable
private fun ActionButton(
    label: String,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Space.x3)
            .height(52.dp),
        shape = FitnessShape.button,
        enabled = enabled,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        } else {
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}
