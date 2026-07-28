package com.fitness.app.feature.saved

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.fitness.app.feature.today.formatGrams
import com.fitness.core.AppContainer
import com.fitness.core.local.SavedMealEntity
import com.fitness.core.repository.toParsedItem
import com.fitness.core.util.DateTimes
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SavedMealsViewModel(private val container: AppContainer) : ViewModel() {

    val meals: StateFlow<List<SavedMealEntity>> = container.savedMeals.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch { runCatching { container.savedMeals.refresh() } }
    }

    fun delete(id: String) = viewModelScope.launch { container.savedMeals.delete(id) }

    /** Logs a saved meal straight to today, no AI call and no extra screen. */
    fun quickAdd(meal: SavedMealEntity, onDone: () -> Unit) {
        val userId = container.currentUserId ?: return
        viewModelScope.launch {
            container.meals.saveEntry(
                userId = userId,
                eatenAtIso = DateTimes.nowIso(),
                rawText = meal.name,
                items = listOf(meal.toParsedItem()),
                source = "saved",
            )
            onDone()
        }
    }

    fun findByBarcode(value: String, onFound: (SavedMealEntity?) -> Unit) {
        viewModelScope.launch { onFound(container.savedMeals.findByBarcode(value)) }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SavedMealsViewModel(container) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedMealsScreen(
    viewModel: SavedMealsViewModel,
    onBack: () -> Unit,
) {
    val meals by viewModel.meals.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var qrForMeal by remember { mutableStateOf<SavedMealEntity?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("מנות קבועות") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowForward, contentDescription = "חזור")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    scanBarcode(context) { value ->
                        viewModel.findByBarcode(value) { meal ->
                            if (meal == null) {
                                message = "לא נמצאה מנה עם הברקוד הזה"
                            } else {
                                viewModel.quickAdd(meal) { message = "${meal.name} נוספה ליומן" }
                            }
                        }
                    }
                },
                icon = { Icon(Icons.Default.QrCode, contentDescription = null) },
                text = { Text("סרוק ברקוד") },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (meals.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "אין עדיין מנות קבועות.\nאפשר לשמור מנה מתוך מסך הוספת ארוחה.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn {
                    items(meals, key = { it.id }) { meal ->
                        SavedMealRow(
                            meal = meal,
                            onAdd = { viewModel.quickAdd(meal) { message = "${meal.name} נוספה" } },
                            onDelete = { viewModel.delete(meal.id) },
                            onShowQr = { qrForMeal = meal },
                        )
                    }
                }
            }

            message?.let {
                Text(
                    text = it,
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }

    qrForMeal?.let { meal ->
        QrDialog(meal = meal, onDismiss = { qrForMeal = null })
    }
}

@Composable
private fun SavedMealRow(
    meal: SavedMealEntity,
    onAdd: () -> Unit,
    onDelete: () -> Unit,
    onShowQr: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clickable(onClick = onAdd),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(meal.name, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "${meal.calories} קק\"ל · ${formatGrams(meal.proteinG)} ג' חלבון",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (meal.isShared) {
                    Text(
                        text = "משותפת עם המשפחה",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
            IconButton(onClick = onShowQr) {
                Icon(Icons.Default.QrCode, contentDescription = "ברקוד")
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "מחק")
            }
        }
    }
}

@Composable
private fun QrDialog(meal: SavedMealEntity, onDismiss: () -> Unit) {
    // The QR encodes the saved meal's id, so scanning it finds the row locally.
    val bitmap = remember(meal.id) { generateQr(meal.barcode ?: meal.id) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(meal.name) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                bitmap?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = "ברקוד המנה",
                        modifier = Modifier.size(220.dp),
                    )
                }
                Text(
                    text = "הדבק את הברקוד על האריזה וסרוק אותו כדי להוסיף את המנה בלחיצה",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("סגור") } },
    )
}

private fun generateQr(content: String, size: Int = 512): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
    Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
        for (x in 0 until size) {
            for (y in 0 until size) {
                setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            }
        }
    }
}.getOrNull()

/**
 * Play Services' code scanner — a single call, no camera permission and no
 * CameraX wiring on our side.
 */
private fun scanBarcode(context: Context, onResult: (String) -> Unit) {
    val options = GmsBarcodeScannerOptions.Builder()
        .setBarcodeFormats(
            Barcode.FORMAT_QR_CODE,
            Barcode.FORMAT_EAN_13,
        )
        .build()

    GmsBarcodeScanning.getClient(context, options)
        .startScan()
        .addOnSuccessListener { barcode -> barcode.rawValue?.let(onResult) }
}
