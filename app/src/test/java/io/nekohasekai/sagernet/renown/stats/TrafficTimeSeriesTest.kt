package io.nekohasekai.sagernet.renown.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrafficTimeSeriesTest {

    @Test
    fun floorBucketAlignsToFiveMinuteBoundaries() {
        val fiveMin = TrafficTimeSeries.RAW_BUCKET_MS
        val base = 1_700_000_000_000L
        val aligned = TrafficTimeSeries.floorBucket(base)
        assertEquals(0L, aligned % fiveMin)
        assertEquals(aligned, TrafficTimeSeries.floorBucket(aligned + 4L * 60L * 1000L))
        assertEquals(aligned + fiveMin, TrafficTimeSeries.floorBucket(aligned + fiveMin))
    }

    @Test
    fun aggregateProducesFixedTimeSeriesBucketsSeparatingProxyAndDirect() {
        val hour = 60L * 60L * 1000L
        val now = 20_000L * hour // exact hour boundary
        val samples = listOf(
            // Two profiles in the same 1h display bucket -> summed cleanly
            TrafficSampleEntity(now - 2 * hour + 60_000L, profileId = 1, groupId = 1, proxyRx = 1000, proxyTx = 500, directRx = 200, directTx = 100),
            TrafficSampleEntity(now - 2 * hour + 300_000L, profileId = 2, groupId = 1, proxyRx = 2000, proxyTx = 0, directRx = 50, directTx = 0),
            // Current bucket
            TrafficSampleEntity(now, profileId = 1, groupId = 1, proxyRx = 4000, proxyTx = 1000, directRx = 0, directTx = 0),
            // Out-of-range sample (48h old) -> excluded from 24H window
            TrafficSampleEntity(now - 48 * hour, profileId = 1, groupId = 1, proxyRx = 999_999, proxyTx = 0, directRx = 0, directTx = 0),
        )

        val buckets = TrafficTimeSeries.aggregate(samples, TrafficTimeSeries.Range.HOURS_24, nowMs = now)
        assertEquals(24, buckets.size)

        // Total inside 24H window must NOT include the 48h-old sample
        assertEquals(8500L, buckets.sumOf { it.totalProxy })
        assertEquals(350L, buckets.sumOf { it.totalDirect })

        // Bucket at now - 2h is index 21 (since index 23 is `now`)
        val b2h = buckets[21]
        assertEquals(3000L, b2h.proxyRx)
        assertEquals(500L, b2h.proxyTx)
        assertEquals(250L, b2h.directRx)
        assertEquals(100L, b2h.directTx)

        // Zero-traffic intervals stay 0 (genuine time-series continuity)
        assertEquals(0L, buckets[22].totalBytes)
        assertTrue(buckets.last().totalProxy == 5000L)
    }
}
