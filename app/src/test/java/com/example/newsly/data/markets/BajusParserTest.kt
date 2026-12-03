package com.example.newsly.data.markets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** The markup here mirrors bajus.org/gold-price (Dec 2026), trimmed to the parts the parser reads. */
class BajusParserTest {
    private fun row(label: String, price: String) = """
        <tr>
            <th scope="row"><h6>
                $label
            </h6></th>
            <td class="align-middle"><p>CADMIUM (HALLMARKED GOLD)</p></td>
            <td class="align-middle text-center"><span class="price">$price BDT/GRAM</span></td>
        </tr>
    """

    private val page = """
        <div class="report-page-title mb-4">Gold And Silver Rate
            <a href="https://www.bajus.org/storage/files/shares/Gold Price/2-Dec-2026 V2.pdf">View In PDF</a></div>
        <table class="gold-table"><tbody>
        ${row("22 KARAT Gold", "17,370")}${row("21 KARAT Gold", "16,590")}
        ${row("18 KARAT Gold", "14,250")}${row("TRADITIONAL Gold", "11,615")}
        </tbody></table>
        <table class="gold-table"><tbody>
        ${row("22 KARAT Silver", "275")}${row("TRADITIONAL Silver", "170")}
        </tbody></table>
    """

    @Test fun readsGoldSilverAndDate() {
        val rates = BajusParser.parse(page)!!
        assertEquals(listOf("22K", "21K", "18K", "Traditional"), rates.gold.map { it.grade })
        assertEquals(17370.0, rates.gold[0].perGram, 0.0)
        assertEquals(listOf("22K", "Traditional"), rates.silver.map { it.grade })
        assertEquals(170.0, rates.silver[1].perGram, 0.0)
        assertEquals(LocalDate.of(2026, 12, 2), rates.date)
    }

    @Test fun bhoriAndBuyback() {
        val r = MetalRate("22K", 17370.0)
        assertEquals(202_604.0, r.perBhori, 1.0) // Matches the per-bhori rate BAJUS publishes.
        assertEquals(172_213.0, r.buybackPerBhori, 1.0)
    }

    @Test fun pageWithoutRatesGivesNull() {
        assertNull(BajusParser.parse("<html><body>Maintenance</body></html>"))
    }
}
