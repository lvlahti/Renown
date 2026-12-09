package io.nekohasekai.sagernet.renown.stats

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Query

/**
 * Real persistent time-series traffic measurement bucket (5-minute resolution).
 *
 * Distinct from cumulative per-profile totals stored in `profiles.traffic_dl/traffic_up`:
 * each row captures actual bytes transferred during `[bucketStartMs, bucketStartMs + 5m)`
 * split by Proxy vs Direct outbounds so Renown can plot genuine historical traffic trends.
 */
@Entity(
    tableName = "traffic_samples",
    primaryKeys = ["bucket_start_ms", "profile_id"],
    indices = [Index(value = ["bucket_start_ms"]), Index(value = ["profile_id"])],
)
data class TrafficSampleEntity(
    @ColumnInfo(name = "bucket_start_ms") val bucketStartMs: Long,
    @ColumnInfo(name = "profile_id") val profileId: Long,
    @ColumnInfo(name = "group_id") val groupId: Long,
    @ColumnInfo(name = "proxy_rx") val proxyRx: Long = 0L,
    @ColumnInfo(name = "proxy_tx") val proxyTx: Long = 0L,
    @ColumnInfo(name = "direct_rx") val directRx: Long = 0L,
    @ColumnInfo(name = "direct_tx") val directTx: Long = 0L,
) {
    val totalProxy: Long get() = proxyRx + proxyTx
    val totalDirect: Long get() = directRx + directTx
    val totalBytes: Long get() = totalProxy + totalDirect
}

data class AggregatedTrafficBucket(
    val bucketStartMs: Long,
    val proxyRx: Long,
    val proxyTx: Long,
    val directRx: Long,
    val directTx: Long,
) {
    val totalProxy: Long get() = proxyRx + proxyTx
    val totalDirect: Long get() = directRx + directTx
    val totalBytes: Long get() = totalProxy + totalDirect
}

@Dao
interface TrafficSampleDao {

    @Query(
        """
        INSERT INTO traffic_samples (bucket_start_ms, profile_id, group_id, proxy_rx, proxy_tx, direct_rx, direct_tx)
        VALUES (:bucketStartMs, :profileId, :groupId, :proxyRx, :proxyTx, :directRx, :directTx)
        ON CONFLICT(bucket_start_ms, profile_id) DO UPDATE SET
            group_id = excluded.group_id,
            proxy_rx = proxy_rx + excluded.proxy_rx,
            proxy_tx = proxy_tx + excluded.proxy_tx,
            direct_rx = direct_rx + excluded.direct_rx,
            direct_tx = direct_tx + excluded.direct_tx
        """
    )
    fun recordDelta(
        bucketStartMs: Long,
        profileId: Long,
        groupId: Long,
        proxyRx: Long,
        proxyTx: Long,
        directRx: Long,
        directTx: Long,
    )

    @Query("SELECT * FROM traffic_samples WHERE bucket_start_ms >= :sinceMs ORDER BY bucket_start_ms ASC")
    fun samplesSince(sinceMs: Long): List<TrafficSampleEntity>

    @Query("DELETE FROM traffic_samples WHERE bucket_start_ms < :cutoffMs")
    fun pruneOlderThan(cutoffMs: Long)

    @Query("DELETE FROM traffic_samples")
    fun deleteAll()
}

/** Pure time-series bucketing & retention helpers shared by TrafficLooper, UI, and JVM unit tests. */
object TrafficTimeSeries {

    const val RAW_BUCKET_MS = 5L * 60L * 1000L // 5 minutes
    const val RETENTION_MS = 30L * 24L * 60L * 60L * 1000L // 30 days

    enum class Range(val label: String, val durationMs: Long, val displayBucketMs: Long) {
        HOUR_1("1H", 60L * 60L * 1000L, 5L * 60L * 1000L),          // 12 buckets x 5m
        HOURS_24("24H", 24L * 60L * 60L * 1000L, 60L * 60L * 1000L), // 24 buckets x 1h
        DAYS_7("7D", 7L * 24L * 60L * 60L * 1000L, 6L * 60L * 60L * 1000L), // 28 buckets x 6h
        DAYS_30("30D", 30L * 24L * 60L * 60L * 1000L, 24L * 60L * 60L * 1000L), // 30 buckets x 1d
    }

    fun floorBucket(timestampMs: Long, bucketSizeMs: Long = RAW_BUCKET_MS): Long =
        (timestampMs / bucketSizeMs) * bucketSizeMs

    /**
     * Roll raw 5-minute [samples] into evenly-spaced display buckets spanning `[nowMs - range.durationMs, nowMs]`.
     * Always fills zero-traffic intervals so the time-series chart reflects real elapsed time accurately.
     */
    fun aggregate(
        samples: List<TrafficSampleEntity>,
        range: Range,
        nowMs: Long = System.currentTimeMillis(),
    ): List<AggregatedTrafficBucket> {
        val bucketMs = range.displayBucketMs
        val endBucket = floorBucket(nowMs, bucketMs)
        val bucketCount = (range.durationMs / bucketMs).toInt().coerceAtLeast(1)
        val startBucket = endBucket - (bucketCount - 1L) * bucketMs

        val byBucket = HashMap<Long, LongArray>(bucketCount)
        for (sample in samples) {
            val aligned = floorBucket(sample.bucketStartMs, bucketMs)
            if (aligned < startBucket || aligned > endBucket) continue
            val acc = byBucket.getOrPut(aligned) { LongArray(4) }
            acc[0] += sample.proxyRx
            acc[1] += sample.proxyTx
            acc[2] += sample.directRx
            acc[3] += sample.directTx
        }

        val out = ArrayList<AggregatedTrafficBucket>(bucketCount)
        for (i in 0 until bucketCount) {
            val ts = startBucket + i * bucketMs
            val acc = byBucket[ts]
            out.add(
                AggregatedTrafficBucket(
                    bucketStartMs = ts,
                    proxyRx = acc?.get(0) ?: 0L,
                    proxyTx = acc?.get(1) ?: 0L,
                    directRx = acc?.get(2) ?: 0L,
                    directTx = acc?.get(3) ?: 0L,
                )
            )
        }
        return out
    }
}
