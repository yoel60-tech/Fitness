package com.fitness.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fitness.app.ui.theme.FitnessShape
import com.fitness.core.repository.FoodUnits

/**
 * The unit of a portion: a short list to pick from, and a way past it.
 *
 * A picker rather than a free text box because the unit is the one field where
 * spelling matters to something other than the reader — the matcher steps over
 * a saved entry's own unit to find the food behind it, and it does that by
 * exact comparison, so "כפות" typed against a saved "כף" silently stops
 * matching. Offering the canonical spellings makes that agreement the default
 * instead of a coincidence.
 *
 * But the list is never a wall. Existing entries hold units that predate it,
 * the AI answers with whatever an Israeli kitchen actually says, and a closed
 * list would mean the app refusing a portion the user really ate. So a value
 * from outside the list is shown as selected like any other, and "אחר…" hands
 * the field back as plain text.
 *
 * Deliberately not `ExposedDropdownMenuBox`: it anchors its indicator to the
 * logical end, which under the app's pinned RTL layout puts the arrow on the
 * side the eye reads last, and it behaves inconsistently when the same field is
 * sometimes typeable and sometimes not.
 */
@Composable
fun UnitField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "יחידה",
) {
    var expanded by remember { mutableStateOf(false) }
    // Sticky rather than derived from the value: someone who chose "אחר…" and
    // has not typed anything yet must not be thrown back to the list.
    var freeText by remember(value) { mutableStateOf(false) }

    if (freeText) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            label = { Text(label) },
            shape = FitnessShape.field,
            singleLine = true,
            trailingIcon = {
                Icon(
                    Icons.Default.ArrowDropDown,
                    contentDescription = "בחר מהרשימה",
                    modifier = Modifier.clickable { freeText = false },
                )
            },
        )
        return
    }

    Box(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            shape = FitnessShape.field,
            singleLine = true,
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
        )

        // A read-only field does not take clicks reliably, so the tap target is
        // an overlay over the whole thing rather than the field itself.
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable { expanded = true },
        )

        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            val options = if (value.isBlank() || FoodUnits.COMMON.any { FoodUnits.sameUnit(it, value) }) {
                FoodUnits.COMMON
            } else {
                // Whatever is already stored belongs at the top of its own
                // list, or picking the field would look like losing the value.
                listOf(value) + FoodUnits.COMMON
            }

            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    trailingIcon = {
                        if (FoodUnits.sameUnit(option, value)) {
                            Icon(Icons.Outlined.Check, contentDescription = null)
                        }
                    },
                    onClick = {
                        onValueChange(FoodUnits.canonical(option))
                        expanded = false
                    },
                )
            }

            HorizontalDivider()
            DropdownMenuItem(
                text = {
                    Text("אחר…", color = MaterialTheme.colorScheme.primary)
                },
                onClick = {
                    expanded = false
                    freeText = true
                },
            )
        }
    }
}
