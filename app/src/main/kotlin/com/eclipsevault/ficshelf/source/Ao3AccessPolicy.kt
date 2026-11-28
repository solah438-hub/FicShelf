package com.eclipsevault.ficshelf.source

import android.content.Context
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.DateFormat
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.concurrent.TimeUnit

internal class Ao3AccessPolicy(context: Context) {
    private val saved = context.getSharedPreferences("ao3_request_limits", Context.MODE_PRIVATE)
    private val requests = Mutex()
    private var lastFinished: Long? = null
    private var retryAt = saved.getLong(RETRY_AT, 0)
    private var failures = saved.getInt(FAILURES, 0)

    suspend fun <T> request(block: suspend () -> T): T = requests.withLock {
        if (retryAt > System.currentTimeMillis()) throw cooldown(retryAt)
        lastFinished?.let {
            val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - it)
            if (elapsed < 1_500) delay(1_500 - elapsed)
        }
        try {
            block()
        } finally {
            lastFinished = System.nanoTime()
        }
    }

    fun limited(retryAfter: String?, serverDate: String?, unavailable: Boolean = false): SourceProblem {
        val now = System.currentTimeMillis()
        retryAt = retryDeadline(retryAfter, serverDate, now, failures)
        failures = (failures + 1).coerceAtMost(5)
        persist()
        return cooldown(retryAt, unavailable)
    }

    fun received() {
        if (retryAt == 0L && failures == 0) return
        retryAt = 0
        failures = 0
        persist()
    }

    private fun persist() {
        saved.edit().putLong(RETRY_AT, retryAt).putInt(FAILURES, failures).commit()
    }

    private fun cooldown(until: Long, unavailable: Boolean = false): SourceProblem {
        val whenAvailable = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(until))
        val status = if (unavailable) "AO3 is temporarily unavailable." else "AO3 requests are paused."
        return SourceProblem("$status Try again after $whenAvailable.", retryAt = until)
    }

    companion object {
        private const val RETRY_AT = "retry_at"
        private const val FAILURES = "consecutive_limits"
    }
}

internal fun retryDeadline(retryAfter: String?, serverDate: String?, now: Long, previousLimits: Int): Long {
    val value = retryAfter?.trim().orEmpty()
    val wait = if (value.isNotEmpty() && value.all { it in '0'..'9' }) {
        val seconds = value.toLongOrNull() ?: Long.MAX_VALUE
        TimeUnit.SECONDS.toMillis(seconds)
    } else {
        httpDate(value)?.let { deadline -> deadline - (httpDate(serverDate) ?: now) }
    }
    val fallback = 60_000L * (1L shl previousLimits.coerceIn(0, 4))
    val duration = (wait?.takeIf { it >= 0 } ?: fallback).coerceAtLeast(1_000)
    return if (duration > Long.MAX_VALUE - now) Long.MAX_VALUE else now + duration
}

private fun httpDate(value: String?): Long? = value?.let {
    runCatching { ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
}
