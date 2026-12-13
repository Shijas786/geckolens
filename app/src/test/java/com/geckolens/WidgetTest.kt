package com.geckolens

import com.geckolens.widget.Pin
import com.geckolens.widget.adding
import com.geckolens.widget.marketNotes
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetTest {
    private fun bonk(mint: String) = Pin(mint, "BONK", "$0.00001", "+5%", "74/100", "CAUTION")

    @Test fun watchlistKeepsNamesakesAndMovesRepinnedMintsToFront() {
        val pins = listOf(bonk("a"), bonk("b"), bonk("c"))
        assertEquals(listOf("b", "a", "c"), pins.adding(bonk("b")).map { it.mint })
        assertEquals(listOf("d", "a", "b"), pins.adding(bonk("d")).map { it.mint })
    }

    @Test fun storedTileRetainsMintAndRisk() {
        val pin = bonk("BonkUg9t46HnxF4erZzmnB4Ae6oEcDS4V66zqUoUhwWY")
        assertEquals(pin, Pin(JSONObject(pin.json().toString())))
        assertEquals("Bonk…hwWY", pin.tag)
    }

    @Test fun mixedSourcesFollowThePinnedRowEvenAfterReordering() {
        val regular = bonk("a").copy(source = "CoinGecko")
        val mixed = bonk("b").copy(source = "CoinGecko + DEX Screener")
        val fallback = bonk("c").copy(source = "DEX Screener")
        assertEquals("", listOf(regular).marketNotes())
        assertEquals("24h: DEX Screener", listOf(Pin(mixed.json())).marketNotes())
        val pins = listOf(regular, mixed, fallback)
        assertEquals("2. 24h: DEX Screener · 3. Markets: DEX Screener", pins.marketNotes())
        assertEquals("1. Markets: DEX Screener · 3. 24h: DEX Screener", pins.adding(fallback).marketNotes())
    }

    @Test fun legacyPinsDoNotInventAMarketSource() {
        val legacy = bonk("legacy").json().apply { remove("source") }
        assertEquals("Source unknown", Pin(legacy).marketNote)
    }
}
