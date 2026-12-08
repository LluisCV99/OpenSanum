package org.opensanum.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opensanum.app.infrastructure.health.OpenStrapKeyMapper
import org.opensanum.app.infrastructure.health.OpenStrapSqliteReader

class OpenStrapKeyMapperTest {

    @Test
    fun mapsOpenStrapMetricSeriesKeysAndUnits() {
        val rhr = OpenStrapKeyMapper.mapMetricSeriesKey("rhr", 52.0)
        assertNotNull(rhr)
        assertEquals("resting_heart_rate", rhr!!.code)
        assertEquals("bpm", rhr.unit)

        val hrv = OpenStrapKeyMapper.mapMetricSeriesKey("rmssd", 68.4)
        assertEquals("hrv", hrv!!.code)
        assertEquals("ms", hrv.unit)

        val sleep = OpenStrapKeyMapper.mapMetricSeriesKey("tst_min", 450.0)
        assertEquals("sleep", sleep!!.code)
        assertEquals(7.5, sleep.value, 0.01)
        assertEquals("h", sleep.unit)

        val effFraction = OpenStrapKeyMapper.mapMetricSeriesKey("efficiency", 0.92)
        assertEquals(92.0, effFraction!!.value, 0.01)

        val effPercent = OpenStrapKeyMapper.mapMetricSeriesKey("efficiency", 94.0)
        assertEquals(94.0, effPercent!!.value, 0.01)

        val totalCal = OpenStrapKeyMapper.mapMetricSeriesKey("calories_total", 2350.0)
        assertEquals("energy_burned", totalCal!!.code)
        assertFalse(totalCal.isFallbackEnergy)

        val activeCal = OpenStrapKeyMapper.mapMetricSeriesKey("calories", 650.0)
        assertTrue(activeCal!!.isFallbackEnergy)

        val vo2 = OpenStrapKeyMapper.mapMetricSeriesKey("vo2max", 53.2)
        assertEquals("vo2_max", vo2!!.code)

        assertNull(OpenStrapKeyMapper.mapMetricSeriesKey("rhr", 10.0))
        assertNull(OpenStrapKeyMapper.mapMetricSeriesKey("unknown_key", 42.0))
    }

    @Test
    fun detectsSqliteAndGzipBackups() {
        assertTrue(OpenStrapSqliteReader.isSqliteOrGzipBackup("openstrap-20261208-080000.db.gz", ByteArray(0)))
        assertTrue(OpenStrapSqliteReader.isSqliteOrGzipBackup("openstrap.db", ByteArray(0)))
        assertTrue(OpenStrapSqliteReader.isSqliteOrGzipBackup("backup.bin", byteArrayOf(0x1F.toByte(), 0x8B.toByte(), 0x08)))
        assertTrue(
            OpenStrapSqliteReader.isSqliteOrGzipBackup(
                "data.bin",
                "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII),
            ),
        )
        assertFalse(OpenStrapSqliteReader.isSqliteOrGzipBackup("whoop.json", "{\"a\":1}".toByteArray()))
    }
}
