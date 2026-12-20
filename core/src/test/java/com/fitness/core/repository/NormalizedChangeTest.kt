package com.fitness.core.repository

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class NormalizedChangeTest {
    private fun series(vararg values: Double) = TrainingSeries("arm", "זרוע", "ס״מ", values.mapIndexed { index, value ->
        WeeklyTrainingPoint(LocalDate.parse("2026-10-05").plusWeeks(index.toLong()), value, index+1)
    })

    @Test fun `different starting circumference does not magnify identical absolute movement`() {
        val arm = series(30.0,31.0,32.0)
        val waist = series(90.0,91.0,92.0)
        val a = TrainingAnalytics.normalizedChange(arm).points.map { it.value }
        val b = TrainingAnalytics.normalizedChange(waist).points.map { it.value }
        assertEquals(listOf(0.0,1.0,2.0),a)
        assertEquals(a,b)
        assertTrue(TrainingAnalytics.percent(arm).points.last().value > TrainingAnalytics.percent(waist).points.last().value)
    }
    @Test fun `unit conversion and shifting the baseline preserve the normalized path`() {
        val original = series(2.0,4.0,3.0,8.0)
        val converted = original.copy(points=original.points.map { it.copy(value=it.value*1000+75) })
        val a=TrainingAnalytics.normalizedChange(original).points
        val b=TrainingAnalytics.normalizedChange(converted).points
        a.zip(b).forEach { (x,y) -> assertEquals(x.value,y.value,1e-10) }
    }
    @Test fun `uses sample variance and preserves direction including a zero baseline`() {
        val result=TrainingAnalytics.normalizedChange(series(0.0,-1.0,-2.0))
        assertEquals(listOf(0.0,-1.0,-2.0),result.points.map { it.value })
        assertEquals("סטיות תקן",result.unit)
    }
    @Test fun `insufficient constant or nonfinite data never produce fabricated normalization`() {
        listOf(series(),series(1.0),series(1.0,2.0),series(5.0,5.0,5.0),series(1.0,Double.NaN,3.0),
            series(1.0,Double.POSITIVE_INFINITY,3.0)).forEach { assertTrue(TrainingAnalytics.normalizedChange(it).points.isEmpty()) }
    }
    @Test fun `missing weeks stay missing and observation counts and source values survive`() {
        val input=series(10.0,11.0,12.0).let { it.copy(points=it.points.mapIndexed { i,p -> p.copy(week=p.week.plusWeeks((i*2).toLong())) }) }
        val result=TrainingAnalytics.normalizedChange(input)
        assertEquals(input.points.map { it.week },result.points.map { it.week })
        assertEquals(input.points.map { it.observations },result.points.map { it.observations })
        assertEquals(10.0,input.points.first().value,0.0)
        assertEquals(input.id,result.id)
    }
    @Test fun `changing selected range recomputes baseline and denominator from that range`() {
        val input=series(10.0,11.0,12.0,20.0)
        val subset=input.copy(points=input.points.take(3))
        assertEquals(2.0,TrainingAnalytics.normalizedChange(subset).points.last().value,1e-10)
        assertTrue(TrainingAnalytics.normalizedChange(input).points[2].value < 2.0)
        val later=input.copy(points=input.points.drop(1))
        assertEquals(0.0,TrainingAnalytics.normalizedChange(later).points.first().value,0.0)
    }
}
