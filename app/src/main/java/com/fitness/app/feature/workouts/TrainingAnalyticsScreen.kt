package com.fitness.app.feature.workouts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.fitness.app.ui.components.ChartSeries
import com.fitness.app.ui.components.MultiLineChart
import com.fitness.core.model.*
import com.fitness.core.repository.*
import com.fitness.core.util.ChartAxis
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun fmt(n: Double?): String = n?.let { String.format(Locale.US, "%.2f", it).trimEnd('0').trimEnd('.') } ?: "—"
private fun day(date: LocalDate) = date.format(DateTimeFormatter.ofPattern("d/M/yy"))

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TrainingAnalyticsScreen(state: WorkoutUiState, onBack: () -> Unit, onRange: (Int) -> Unit,
    onRetry: () -> Unit, onOpenWorkout: (StrengthWorkout) -> Unit) {
    BackHandler { onBack() }
    var selected by rememberSaveable { mutableStateOf(state.exercises.take(1).map { it.id }) }
    var fields by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var metricName by rememberSaveable { mutableStateOf(TrainingMetric.LOAD.name) }
    var scale by rememberSaveable { mutableStateOf("normalized") }
    var scaleHelp by rememberSaveable { mutableStateOf(false) }
    var correlation by rememberSaveable { mutableStateOf(false) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var load by rememberSaveable { mutableStateOf("bodyweight") }
    var inspectedWeek by remember { mutableStateOf<LocalDate?>(null) }
    var xId by rememberSaveable { mutableStateOf("") }
    var yId by rememberSaveable { mutableStateOf("") }
    val metric = TrainingMetric.valueOf(metricName)
    val until = LocalDate.now()
    val from = TrainingAnalytics.week(until).minusWeeks(state.analyticsWeeks.toLong() - 1)
    val series = remember(state.analyticsWorkouts, state.bodyMeasurements, state.exercises, selected, fields, metric, load, from, until) {
        state.exercises.filter { it.id in selected }.map {
            TrainingAnalytics.exercise(state.analyticsWorkouts, it.id, it.name, metric, load.toDoubleOrNull(), from, until)
        } + MeasurementField.entries.filter { it.id in fields }.map {
            TrainingAnalytics.body(state.bodyMeasurements, it, from, until)
        }
    }
    val weeks = (0 until state.analyticsWeeks).map { from.plusWeeks(it.toLong()) }
    val colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary, Color(0xFF00897B), Color(0xFFD66D20), Color(0xFFAB47BC))
    val x = series.find { it.id == xId } ?: series.firstOrNull()
    val y = series.find { it.id == yId && it.id != x?.id } ?: series.firstOrNull { it.id != x?.id }
    Scaffold(topBar = { TopAppBar(title = { Text("התקדמות וניתוח") }, navigationIcon = {
        TextButton(onClick = onBack) { Text("חזרה") }
    }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Text("אימונים ומדדי גוף לאורך זמן", style = MaterialTheme.typography.titleLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(12, 26, 52, 104).forEach { weeks -> FilterChip(state.analyticsWeeks == weeks,
                        onClick = { onRange(weeks) }, label = { Text("$weeks שבועות") }) }
                }
                Text("${day(from)} – ${day(until)} · השבוע הנוכחי עשוי להיות חלקי", style = MaterialTheme.typography.bodySmall)
                if (state.analyticsCache) Text("מוצגים נתוני המטמון; ייתכן שההיסטוריה אינה מלאה.", style = MaterialTheme.typography.bodySmall)
                if (state.analyticsTruncated) Text("הטווח כולל יותר מ־2,000 אימונים. צמצם אותו לקבלת ניתוח מלא.", color = MaterialTheme.colorScheme.error)
                if ((!state.analyticsLoaded || !state.measurementsLoaded) && state.analyticsError == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.analyticsError?.let { Text(it, color = MaterialTheme.colorScheme.error); TextButton(onClick = onRetry) { Text("נסה שוב") } }
            }
            item {
                Text("מה משווים? עד 6 סדרות", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.exercises.forEach { exercise -> FilterChip(exercise.id in selected,
                        onClick = { selected = if (exercise.id in selected) selected - exercise.id else selected + exercise.id },
                        enabled = exercise.id in selected || selected.size + fields.size < 6,
                        label = { Text(exercise.name) }) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MeasurementField.entries.forEach { field -> FilterChip(field.id in fields,
                        onClick = { fields = if (field.id in fields) fields - field.id else fields + field.id },
                        enabled = field.id in fields || selected.size + fields.size < 6,
                        label = { Text("גוף · ${field.label}") }) }
                }
            }
            if (selected.isNotEmpty()) item {
                Text("מדד האימון", style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrainingMetric.entries.forEach { item -> FilterChip(metric == item, onClick = { metricName = item.name }, label = { Text(item.label) }) }
                }
                Text(metric.explanation, style = MaterialTheme.typography.bodySmall)
                if (metric == TrainingMetric.REPS) {
                    Text("משקל להשוואת חזרות (משותף לתרגילים שנבחרו)")
                    val loads = state.analyticsWorkouts.flatMap { it.exercises }.filter { it.exerciseId in selected }
                        .flatMap { it.sets }.map { it.weightKg }.distinct().sortedWith(nullsFirst(naturalOrder()))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        loads.forEach { kg -> FilterChip(kg == load.toDoubleOrNull(), onClick = { load = kg?.toString() ?: "bodyweight" },
                            label = { Text(if (kg == null) "ללא משקל" else "${fmt(kg)} ק״ג") }) }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!correlation, onClick = { correlation = false }, label = { Text("מגמות והשוואה") })
                    FilterChip(correlation, onClick = { correlation = true }, label = { Text("קשר בין מדדים") })
                }
                Text("כל נקודה היא ממוצע לשבוע שני–ראשון: באימונים — ממוצע המדד לכל אימון; בגוף — ממוצע המדידות. שבוע חסר נשאר חסר.",
                    style = MaterialTheme.typography.bodySmall)
            }
            if (series.isEmpty()) item { Text("בחר תרגיל או מדד גוף כדי להתחיל.") }
            if (!correlation && series.isNotEmpty()) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(scale == "normalized", onClick = { scale = "normalized" }, label = { Text("שינוי מנורמל · יחד") })
                        FilterChip(scale == "percent", onClick = { scale = "percent" }, label = { Text("שינוי באחוזים · יחד") })
                        FilterChip(scale == "raw", onClick = { scale = "raw" }, label = { Text("ערכים מקוריים · בנפרד") })
                    }
                    when (scale) {
                        "normalized" -> {
                            Text("כל מדד מתחיל ב־0. השינוי נמדד ביחידות של סטיית התקן שלו, כך שגודל הערך ההתחלתי אינו קובע את גובה הקו.",
                                style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { scaleHelp = !scaleHelp }) { Text(if (scaleHelp) "סגור הסבר" else "איך מחושב הסקיילינג?") }
                            if (scaleHelp) Text("החישוב: (הערך השבועי פחות הערך הראשון) ÷ סטיית התקן המדגמית של ממוצעי השבועות בטווח שנבחר. 1 בציר הוא שינוי של סטיית תקן אחת. נדרשים לפחות 3 שבועות עם נתונים לכל מדד. שינוי הטווח משנה את הבסיס ואת הסקאלה. זו השוואת דפוסי שינוי; סטיית התקן כוללת גם מגמה ורעש, ואינה אומדן של טעות המדידה או מבחן מובהקות. עלייה אינה בהכרח שיפור.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        "percent" -> Text("0% הוא הממוצע בשבוע הראשון שבו יש נתון לכל סדרה בטווח שנבחר. מדד עם ערך התחלתי קטן יקבל אחוז גדול יותר לאותו שינוי מספרי. שינוי הטווח משנה את הבסיס. עלייה אינה בהכרח שיפור.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (scale != "raw") item {
                    val normalized = series.map { if (scale == "normalized") TrainingAnalytics.normalizedChange(it) else TrainingAnalytics.percent(it) }
                    Text(if (scale == "normalized") "ציר Y: שינוי בסטיות תקן מהערך הראשון" else "ציר Y: שינוי באחוזים מהערך הראשון",
                        style = MaterialTheme.typography.labelMedium)
                    AnalyticsLines(normalized, weeks, colors, unavailableText = if (scale == "normalized")
                        "הגרף המנורמל דורש לפחות 3 שבועות עם נתונים ושונות בכל מדד." else "נדרשים לפחות שני שבועות עם נתונים לגרף מגמה.") { inspectedWeek = it }
                    series.forEachIndexed { index, line ->
                        val first = line.points.firstOrNull()
                        Text("● ${line.name}: בסיס ${first?.let { "${day(it.week)} · ${fmt(it.value)} ${line.unit}" } ?: "אין נתונים"}", color = colors[index])
                        if (scale == "normalized") {
                            val sd = TrainingAnalytics.summary(line)?.sampleSd
                            when {
                                line.points.size < 3 -> Text("${line.name}: נדרשים לפחות 3 שבועות עם נתונים לנרמול (${line.points.size} כרגע).", style = MaterialTheme.typography.bodySmall)
                                sd == 0.0 -> Text("${line.name}: הערכים קבועים — אין שונות שמאפשרת נרמול. הערכים המקוריים מוצגים בסיכום למטה.", style = MaterialTheme.typography.bodySmall)
                                sd == null || !sd.isFinite() -> Text("${line.name}: אין סקאלה תקינה לנרמול.", style = MaterialTheme.typography.bodySmall)
                                else -> Text("סטיית תקן אחת = ${fmt(sd)} ${line.unit} · השינוי האחרון: ${fmt(normalized[index].points.lastOrNull()?.value)} סטיות תקן",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        } else if (first?.value == 0.0) Text("לא ניתן לחשב שינוי באחוזים מבסיס אפס.")
                    }
                    Text("לחץ על נקודה להצגת הערכים המקוריים באותו שבוע.", style = MaterialTheme.typography.bodySmall)
                } else series.forEachIndexed { index, line -> item(key = "chart:${line.id}") {
                    Text("${line.name} · ${line.unit}", style = MaterialTheme.typography.titleMedium)
                    AnalyticsLines(listOf(line), weeks, listOf(colors[index])) { inspectedWeek = it }
                } }
                item { TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "הסתר סטטיסטיקה" else "סטטיסטיקה ותיאור המגמה") } }
                series.forEachIndexed { index, line -> item(key = "summary:${line.id}") {
                    val summary = TrainingAnalytics.summary(line)
                    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(line.name, color = colors[index], style = MaterialTheme.typography.titleMedium)
                        if (summary == null) Text("אין נתונים מתאימים בטווח הזה") else {
                            Text("ראשון: ${fmt(summary.first)} · אחרון: ${fmt(summary.last)} ${line.unit} · שינוי ${fmt(summary.percentChange)}%")
                            Text("${summary.n} שבועות עם נתונים · ${line.points.sumOf { it.observations }} תצפיות מקור")
                            if (advanced) {
                                Text("ממוצע: ${fmt(summary.mean)} · סטיית תקן מדגמית: ${fmt(summary.sampleSd)}")
                                Text("שיפוע OLS: ${fmt(summary.slopePerWeek)} ${line.unit} לשבוע")
                                Text("החישוב על ממוצעי השבועות; השיפוע תיאורי, ללא בדיקת מובהקות או תיקון לתלות בזמן.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    } }
                } }
            }
            if (correlation) item {
                if (series.size < 2) Text("בחר לפחות שתי סדרות כדי לבדוק את הקשר ביניהן.")
                else if (x != null && y != null) {
                    Text("ציר X", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { series.forEach { line ->
                        FilterChip(x.id == line.id, onClick = { xId = line.id }, label = { Text(line.name) })
                    } }
                    Text("ציר Y", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { series.filter { it.id != x.id }.forEach { line ->
                        FilterChip(y.id == line.id, onClick = { yId = line.id }, label = { Text(line.name) })
                    } }
                    val pairs = TrainingAnalytics.pair(x, y)
                    val raw = pairs.map { it.x to it.y }
                    val differences = TrainingAnalytics.differences(pairs)
                    Text("${pairs.size} שבועות משותפים בלבד · ללא השלמת מדידות חסרות")
                    if (pairs.size >= 2) TrainingScatter(pairs, x, y)
                    Text("Pearson r: ${fmt(Correlation.pearson(raw))} · Spearman ρ: ${fmt(TrainingAnalytics.spearman(raw))}")
                    Text("מתאם השינויים משבוע לשבוע: ${fmt(Correlation.pearson(differences))} · n=${differences.size}")
                    Text("השינויים מחושבים רק בין שבועות רצופים שיש בהם נתונים לשני המדדים. מקף מציין פחות מ־3 זוגות או שונות אפס.", style = MaterialTheme.typography.bodySmall)
                    if (pairs.size < 6) Text("המדגם קטן — המתאמים עשויים להשתנות מאוד עם כל תצפית.")
                    Text("מגמה משותפת בזמן יכולה ליצור מתאם גבוה. זהו ניתוח תיאורי, ולא עדות לכך שאימון גרם לשינוי במדדי הגוף.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    inspectedWeek?.let { week ->
        AlertDialog(onDismissRequest = { inspectedWeek = null }, title = { Text("השבוע של ${day(week)}") }, text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                series.forEach { line -> item {
                    val p = line.points.find { it.week == week }
                    Text("${line.name}: ${fmt(p?.value)} ${line.unit}${p?.let { " · ${it.observations} תצפיות" }.orEmpty()}")
                } }
                state.analyticsWorkouts.filter { it.finishedAt != null && runCatching { TrainingAnalytics.week(LocalDate.parse(it.date)) == week }.getOrDefault(false) }
                    .forEach { workout -> item { TextButton(onClick = { inspectedWeek = null; onOpenWorkout(workout) }) { Text("${workout.date} · ${workout.name} · פתח סטים") } } }
                state.bodyMeasurements.filter { runCatching { TrainingAnalytics.week(LocalDate.parse(it.date)) == week }.getOrDefault(false) }.forEach { m -> item {
                    Text("מדידות ${m.date}: " + MeasurementField.entries.filter { it.id in fields }.mapNotNull { f -> f.of(m)?.let { "${f.label} ${fmt(it)} ${f.unit}" } }.joinToString(" · "))
                } }
            }
        }, confirmButton = { TextButton(onClick = { inspectedWeek = null }) { Text("סגור") } })
    }
}

@Composable
private fun AnalyticsLines(series: List<TrainingSeries>, weeks: List<LocalDate>, colors: List<Color>,
    unavailableText: String = "נדרשים לפחות שני שבועות עם נתונים לגרף מגמה.", onWeek: (LocalDate) -> Unit) {
    val plotted = series.mapIndexed { index, line ->
        val values = line.points.associate { it.week to it.value }
        ChartSeries(line.name, line.unit, colors[index], weeks.map { values[it]?.toFloat() })
    }
    if (plotted.none { it.values.count { value -> value != null } >= 2 }) Text(unavailableText)
    else MultiLineChart(weeks.map { day(it) }, plotted, fitted = true, onPointSelected = { onWeek(weeks[it]) })
}

@Composable
private fun TrainingScatter(pairs: List<PairedTrainingPoint>, x: TrainingSeries, y: TrainingSeries) {
    val xa = ChartAxis.fitted(pairs.minOf { it.x }.toFloat(), pairs.maxOf { it.x }.toFloat())
    val ya = ChartAxis.fitted(pairs.minOf { it.y }.toFloat(), pairs.maxOf { it.y }.toFloat())
    val text = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val color = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    Text("Y: ${y.name} (${y.unit})", style = MaterialTheme.typography.labelMedium)
    Canvas(Modifier.fillMaxWidth().height(230.dp)) {
        val labels = (0..4).map { text.measure(fmt(ya.tickValue(it).toDouble()), style) }
        val left = labels.maxOf { it.size.width }.toFloat() + 8.dp.toPx()
        val right = size.width - 28.dp.toPx()
        val top = 12.dp.toPx()
        val bottom = size.height - 26.dp.toPx()
        (0..4).forEach { i ->
            val yy = bottom - (bottom - top) * i / 4
            drawLine(grid, Offset(left, yy), Offset(right, yy))
            drawText(labels[i], topLeft = Offset(0f, yy - labels[i].size.height / 2))
            val label = text.measure(fmt(xa.tickValue(i).toDouble()), style)
            val xx = left + (right - left) * i / 4
            drawText(label, topLeft = Offset(xx - label.size.width / 2, bottom + 6.dp.toPx()))
        }
        pairs.forEach { p -> drawCircle(color.copy(alpha = .7f), 5.dp.toPx(), Offset(
            left + (right - left) * xa.fraction(p.x.toFloat()), bottom - (bottom - top) * ya.fraction(p.y.toFloat()))) }
    }
    Text("X: ${x.name} (${x.unit})", style = MaterialTheme.typography.labelMedium)
}
