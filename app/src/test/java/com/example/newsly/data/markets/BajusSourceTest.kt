package com.example.newsly.data.markets

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.time.LocalDate

class BajusSourceTest {
    private class MemoryStore(var value: String? = null) : RatesStore {
        override fun load() = value
        override fun save(value: String) { this.value = value }
    }

    private val page = """
        <a href="/storage/files/shares/Gold Price/3-Dec-2026.pdf">PDF</a>
        <h6> 22 KARAT Gold </h6><span class="price">17,500 BDT/GRAM</span>
        <h6> 22 KARAT Silver </h6><span class="price">280 BDT/GRAM</span>
    """
    private val readAt = Instant.parse("2026-12-03T10:00:00Z")

    private fun source(store: RatesStore, fetch: suspend () -> String) =
        BajusSource(fetch, store, retryDelayMs = 0, now = { readAt })

    @Test fun liveRatesAreSaved() = runBlocking {
        val store = MemoryStore()
        val rates = source(store) { page }.rates()
        assertEquals(RatesSource.LIVE, rates.source)
        assertEquals(17500.0, rates.gold[0].perGram, 0.0)
        assertNotNull(store.value)
    }

    @Test fun secondAttemptCanSucceed() = runBlocking {
        var calls = 0
        val rates = source(MemoryStore()) { if (++calls == 1) throw IOException("timeout") else page }.rates()
        assertEquals(RatesSource.LIVE, rates.source)
        assertEquals(2, calls)
    }

    @Test fun siteDownUsesSavedRates() = runBlocking {
        val store = MemoryStore()
        source(store) { page }.rates() // An earlier successful read.
        val rates = source(store) { throw IOException("site down") }.rates()
        assertEquals(RatesSource.SAVED, rates.source)
        assertEquals(17500.0, rates.gold[0].perGram, 0.0)
        assertEquals(280.0, rates.silver[0].perGram, 0.0)
        assertEquals(LocalDate.of(2026, 12, 3), rates.date)
        assertEquals(readAt, rates.readAt)
    }

    @Test fun redesignedPageUsesSavedRates() = runBlocking {
        val store = MemoryStore()
        source(store) { page }.rates()
        val rates = source(store) { "<html>New design, no table</html>" }.rates()
        assertEquals(RatesSource.SAVED, rates.source)
    }

    @Test fun nothingSavedUsesBuiltInRates() = runBlocking {
        val rates = source(MemoryStore()) { throw IOException("offline") }.rates()
        assertEquals(RatesSource.BUILT_IN, rates.source)
        assertEquals(4, rates.gold.size)
    }

    @Test fun corruptSavedCopyUsesBuiltInRates() = runBlocking {
        val rates = source(MemoryStore("garbage")) { throw IOException("offline") }.rates()
        assertEquals(RatesSource.BUILT_IN, rates.source)
    }
}
