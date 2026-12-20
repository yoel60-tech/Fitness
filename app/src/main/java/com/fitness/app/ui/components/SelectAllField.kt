package com.fitness.app.ui.components

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.unit.dp
import com.fitness.core.util.steppedNumber
import com.fitness.app.ui.theme.FitnessShape

/**
 * A text field whose contents are selected the moment it is tapped.
 *
 * Every pre-filled field in the app used to require deleting the old value by
 * hand before typing a new one — tapping into "100" and typing 5 gave "1005" or
 * "5100" depending on where the caret landed. Selecting on focus makes the
 * first keystroke replace what is there, which is what every other app does.
 *
 * Selection happens on FOCUS, never on value change. That distinction is the
 * whole difficulty: several of these fields are rewritten by their own parent
 * mid-typing — editing a quantity rescales the calories beside it — and
 * re-selecting on every external write would swallow the next keystroke.
 */
@Composable
fun SelectAllTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String? = null,
    supportingText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    step: Double? = if (keyboardOptions.keyboardType == KeyboardType.Number || keyboardOptions.keyboardType == KeyboardType.Decimal) 1.0 else null,
    minimum: Double = 0.0,
    maximum: Double = 1000000.0,
) {
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }

    // Adopt an external change without moving the caret unless the text really
    // differs — the parent re-emits the same string on almost every keystroke.
    LaunchedEffect(value) {
        if (field.text != value) field = field.copy(text = value, selection = TextRange(value.length))
    }

    OutlinedTextField(
        value = field,
        onValueChange = {
            field = it
            onValueChange(it.text)
        },
        modifier = modifier.onFocusChanged { state ->
            if (state.isFocused && field.text.isNotEmpty()) {
                field = field.copy(selection = TextRange(0, field.text.length))
            }
        },
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = supportingText?.let { { Text(it) } },
        shape = FitnessShape.field,
        singleLine = true,
        enabled = enabled,
        keyboardOptions = keyboardOptions,
        trailingIcon = step?.let { amount -> { NumberArrows(value, amount, enabled, minimum, maximum) { new ->
            field = TextFieldValue(new, TextRange(new.length)); onValueChange(new)
        } } },
    )
}

@Composable
fun NumberArrows(value: String, step: Double, enabled: Boolean = true, minimum: Double = 0.0,
    maximum: Double = 1000000.0, onChange: (String) -> Unit) {
    Column {
        IconButton(onClick = { steppedNumber(value, step, 1, minimum, maximum)?.let(onChange) },
            enabled = enabled && steppedNumber(value, step, 1, minimum, maximum)?.let { it != value } == true,
            modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "הגדל ב־$step")
        }
        IconButton(onClick = { steppedNumber(value, step, -1, minimum, maximum)?.let(onChange) },
            enabled = enabled && value.replace(',', '.').toDoubleOrNull()?.let { it > minimum } == true,
            modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "הקטן ב־$step")
        }
    }
}
