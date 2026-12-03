package com.example.newsly.data.rank

/**
 * Where each outlet the app reads directly is based, for [StoryRanker]'s reach bonus: a story
 * covered in Europe, Asia and Africa is bigger news than one covered three times in London.
 * Outlets reached only through Google News aren't listed and add no reach.
 */
object OutletRegions {
    private val regions = mapOf(
        "Europe" to listOf(
            "BBC News", "BBC", "The Guardian", "Sky News", "Sky Sports", "France 24", "Euronews", "RTÉ",
            "The Local Germany", "ANSA", "The Moscow Times",
        ),
        "North America" to listOf("The New York Times", "ABC News", "Ars Technica", "Wired", "Global News", "Mexico News Daily"),
        "Middle East" to listOf("Al Jazeera", "Arab News", "The National", "Daily Sabah", "The Times of Israel"),
        "East Asia" to listOf("South China Morning Post", "The Japan Times", "CNA", "Rappler", "The Korea Times", "Malay Mail"),
        "South Asia" to listOf(
            "The Hindu", "The Indian Express", "The Times of India", "Hindustan Times", "The Business Standard",
            "Prothom Alo English", "Dawn",
        ),
        "Africa" to listOf("Africanews", "Nation", "Daily Maverick", "MyJoyOnline", "Punch Newspapers"),
        "Latin America" to listOf("Buenos Aires Times", "MercoPress"),
        "Oceania" to listOf("NZ Herald"),
    ).flatMap { (region, outlets) -> outlets.map { it to region } }.toMap()

    fun of(sourceName: String): String? = regions[sourceName]
}
