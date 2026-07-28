package com.fitness.app.feature.family

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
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

@Composable
fun FamilyScreen(viewModel: FamilyViewModel, onDone: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "הצטרפות למשפחה",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )

        if (state.loading) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { CircularProgressIndicator() }
            return@Column
        }

        Card(modifier = Modifier.padding(top = 24.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("יש לי קוד הזמנה", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = state.code,
                    onValueChange = viewModel::onCodeChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    label = { Text("קוד") },
                    singleLine = true,
                )
                Button(
                    onClick = { viewModel.joinFamily(onDone) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    enabled = state.code.isNotBlank(),
                ) { Text("הצטרף") }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 24.dp))

        Card {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("אני פותח משפחה חדשה", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = state.familyName,
                    onValueChange = viewModel::onFamilyNameChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    label = { Text("שם המשפחה") },
                    singleLine = true,
                )
                Button(
                    onClick = { viewModel.createFamily(onDone) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    enabled = state.familyName.isNotBlank(),
                ) { Text("צור משפחה") }
            }
        }

        state.error?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                textAlign = TextAlign.Center,
            )
        }

        TextButton(
            onClick = onDone,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) { Text("דלג לעכשיו") }
    }
}
