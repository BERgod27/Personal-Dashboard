package com.bergod27.day.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** [offline]: the server could not be asked, so [news] are the ones from last time. */
class NewsState internal constructor(val news: News?, val offline: Boolean, val loading: Boolean)

/** Gets the news from the server, and keeps the last ones on this phone for when there is no connection. They are the same for everyone. */
class NewsDesk internal constructor(private val dashboard: Dashboard, private val scope: CoroutineScope) {
    private val current = MutableStateFlow(NewsState(null, offline = false, loading = true))
    val state: StateFlow<NewsState> = current

    private val turn = Mutex()
    private var asked = 0L

    /** Shows what this phone has and, unless that is a few minutes old at most, asks the server. [now]: it reads its sources again for this. */
    fun load(now: Boolean = false): Job = scope.launch {
        turn.withLock {
            val had = current.value.news ?: withContext(Dispatchers.IO) { dashboard.read(NEWS) }?.let(::News)
            val offline = current.value.offline
            // By the phone's clock: the one that only goes forward stands still while the phone sleeps.
            if (!now && System.currentTimeMillis() - asked in 0..FRESH) return@withLock
            current.value = NewsState(had, offline, loading = true)
            try {
                val doc = dashboard.ask("GET", if (now) "/api/news/refresh" else "/api/news", orElse = "The news could not be loaded.")
                asked = System.currentTimeMillis()
                current.value = NewsState(News(doc), offline = false, loading = false)
                withContext(Dispatchers.IO) { dashboard.write(NEWS, doc) }
            } catch (e: Failure) {
                current.value = NewsState(had, offline = true, loading = false)
            }
        }
    }

    private companion object {
        const val NEWS = "news"
        const val FRESH = 5 * 60_000L
    }
}
