package com.example.newsly.data.rank

import com.example.newsly.data.Article
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/** Headlines and summaries are real ones from the World feed on 3 Dec 2026. */
class StoryRankerTest {
    private val now = Instant.parse("2026-12-03T14:00:00Z")

    private fun story(source: String, rank: Int, title: String, summary: String = "", minutesAgo: Long = 60, photo: Boolean = true) = Article(
        title = title, description = summary, url = "https://example.com/${source.hashCode()}/${title.hashCode()}",
        imageUrl = if (photo) "https://example.com/p.jpg" else null, logoUrl = null, sourceName = source,
        publishedAt = now.minus(Duration.ofMinutes(minutesAgo)), rank = rank,
    )

    private val elNinoScmp = story("South China Morning Post", 3, "UN warns ‘strongest El Niño on record’ to persist well into next year",
        "The current El Nino, the strongest ever recorded, is set to peak in December-January and then run on well into 2027, the United Nations has warned.")
    private val elNinoHindu = story("The Hindu", 3, "Strongest El Nino ever recorded set to peak December-January: UN",
        "The naturally-occurring weather phenomenon’s impact on temperatures, rainfall and marine ecosystems will be felt long afterwards, the UN’s World Meteorological Organization said.")
    private val kyivAj = story("Al Jazeera", 3, "Four killed in Russian attack on Kyiv shopping centre",
        "Missile hits roof of a shopping centre in Obolon in northern Kyiv after days of deadly Russian attacks on the capital.")
    private val kyivBbc = story("BBC News", 2, "Russia strikes shopping centre as wave of deadly attacks causes chaos in Kyiv",
        "The volume of drones and missiles has overwhelmed air defences and caused bloodshed in Kyiv.")
    private val nobelAbc = story("ABC News", 1, "Head of Nobel Peace Prize committee won't get second term in rare move",
        "Norwegian lawmakers declined to nominate the head of the Nobel Peace Prize committee for a second term, effectively ousting him")
    private val nobelHindu = story("The Hindu", 4, "Norway ruling party to axe Nobel Peace Prize committee chief",
        "The Norwegian Nobel Prize Committee has faced politically charged criticism in recent times, notably from U.S. President Donald Trump.")
    private val israelNyt = story("The New York Times", 1, "Eisenkot Overcomes Political Snag in Israel in Effort to Oust Netanyahu",
        "Naftali Bennett, a key opposition leader, had threatened to derail Gadi Eisenkot’s efforts to form a government.")
    private val israelHindu = story("The Hindu", 1, "Israeli MPs enter talks with Eisenkot after Naftali Bennett tried to veto coalition",
        "Gadi Eisenkot has promised to present a new government before a December 6, 2026 deadline.")
    private val marchand = story("Arab News", 0, "Marchand defies ‘pain everywhere’ for second gold in Beijing pool",
        "French swimmer Léon Marchand claimed the men’s 200m butterfly title at the short-course swimming world championships in Beijing, setting a new record.")
    private val coetze = story("Africanews", 0, "South African Pieter Coetzé makes swimming history with 100m backstroke world record",
        "Pieter Coetzé has made swimming history in Beijing, becoming the first man to break the 48-second barrier in the short-course 100-metre backstroke.")
    private val ukCna = story("CNA", 0, "UK to ban schools, hospitals from paying ransomware demands",
        "Critical national infrastructure providers will be barred from paying ransomware demands in order to deter potential hackers.")
    private val ukJt = story("The Japan Times", 0, "U.K. to ban schools and hospitals from paying ransomware demands",
        "Critical national infrastructure providers will be barred from paying ransomware demands.")

    /** 40 unrelated real headlines from the same feed, so word weights resemble a real feed's. */
    private val filler = listOf(
        story("Nation", 5, "Reverend preached peace for 10 years, then died in her own sanctuary", "She had preached against domestic violence for a decade. She was then killed inside her own..."),
        story("BBC News", 5, "Botswana investigates deaths of over 40 elephants after water pump failure", "Botswana is home to the world's largest elephant population, with more than 130,000 animals."),
        story("South China Morning Post", 5, "Thai mall shooting: gunman kills pregnant woman, injures boy", "A gunman opened fire in a shopping centre in Thailand on Thursday, killing a pregnant woman and wounding a 10-year-old child, a first responder said. The 20-yea"),
        story("Nation", 5, "New Bill seeks to cap loan interest at amount borrowed", "The proposed law seeks to extend the rule to digital lenders, SACCOs and microfinance..."),
        story("Al Jazeera", 5, "Spotify Wrapped sparks backlash over data and links to Israel and ICE", "As Spotify Wrapped dominates social media, the platform faces criticism over data privacy, its links to ICE and Israel."),
        story("Arab News", 5, "Spanish right, far right begin talks to form next govt", "MADRID: Spain’s main conservative Popular Party (PP) and far-right Vox on Thursday said their leaders had met to discuss forming a new government after defeatin"),
        story("Arab News", 5, "FIA President Ben Sulayem to set out next year’s priorities in Shanghai", "DUBAI: FIA President Mohammed Ben Sulayem will spotlight the federation’s achievements across motorsport and mobility in 2026 at next week’s FIA General Assembl"),
        story("ABC News", 5, "Florence exhibition reunites a prized triptych from the Medici dynasty", "A prized triptych from Florence's Medici dynasty has been reunited for the first time in two centuries"),
        story("South China Morning Post", 5, "Indonesia rights group urges restraint after deadly Papua riots", "Indonesia’s human rights commission urged restraint on Thursday following the deaths of at least 13 people, including a policeman, in riots linked to the indepe"),
        story("ABC News", 5, "India’s parliamentary expansion draws scrutiny over gerrymandering and political gains for Modi", "Prime Minister Narendra Modi has initiated a significant electoral overhaul in India, aiming to expand Parliament and redraw voting boundaries before the 2029 g"),
        story("South China Morning Post", 5, "Unvaccinated 3-year-old boy becomes fourth child fatality of Hong Kong flu season", "A three-year-old boy died from influenza on Thursday after spending more than a month in hospital, marking the fourth death of a child recorded by Hong Kong’s h"),
        story("Africanews", 5, "Senegal opens investigation into leak of confidential military documents linked to France", "In a statement on Wednesday, Senegal's military headquarters firmly rejected allegations that a Senegalese soldier had leaked the documents, saying there was no"),
        story("Nation", 5, "LSK loses court battle over Sh6.7bn Nairobi traffic system", "High Court rules that LSK failed to provide specific evidence of constitutional violations."),
        story("South China Morning Post", 5, "Hong Kong raises CLP Power’s capital spending to HK\$54 billion", "Hong Kong’s biggest electricity utility, CLP Power, has been granted an additional HK\$1.3 billion (US\$165 million) for its capital expenditure plan between 2024"),
        story("Nation", 5, "‘Dead body is not property,’ court orders release of man’s remains", "Judge directs Makindu Medical Centre to release the remains of Philip Kieti."),
        story("France 24", 5, "Denmark to sign nuclear deterrence scheme with France", "Denmark is set to sign up to a joint nuclear deterrence scheme with France on Thursday, making it the latest European nation to seek shelter under Paris's nucle"),
        story("Nation", 5, "Nakuru's human-wildlife conflict escalates", "During the day, baboons and monkeys have been scaling walls and destroying property."),
        story("France 24", 5, "'Music is a pure act of love': Portuguese Fado star Mariza", "One of the most famous acts in the world music scene has told FRANCE 24 that music is a pure act of love without frontiers. Mariza is a star of Portuguese Fado "),
        story("Africanews", 5, "Milan's La Scala production of 'Otello' drops blackface", "When Verdi’s Otello opens next week at Milan’s La Scala opera house, for the first time in the company's history, the title role will not be played in blackface"),
        story("Buenos Aires Times", 5, "BHP and Lundin approve US\$8.7-billion copper mine in Argentina", "￼\n\nProduction at the Vicuña site, in Argentina’s emerging copper belt, is slated to start in the second half of 2030. Leer más"),
        story("Africanews", 5, "Record number of migrants arrive in Spain's Canary Islands in November", "The arrival by boat of almost 16,000 people in one month has overwhelmed immigration services on El Hierro, the smallest of the islands."),
        story("The Hindu", 5, "China has not accepted North Korea as nuclear weapons state, says South Korea official", "Analysts and South Korean media have raised concerns that the omission ‌could signal Chinese acquiescence to North Korea's nuclear status and leave Seoul sideli"),
        story("Africanews", 5, "Pix of the Day, 3rd December 2026: Achraf Hakimi wins Men's African Player of the Year award", "Morocco’s Achraf Hakimi and Malawi’s Temwa Chaŵinga were crowned African players of the year at the CAF awards on Wednesday."),
        story("CNA", 5, "EU says Meta failing to protect Facebook, Instagram users from scam ads", "The European Commission said its investigation found \"millions of these deceptive advertisements\" on Facebook and Instagram, exposing users \"to a risk of severe"),
        story("France 24", 5, "Asterix goes to Africa, Romeo Beckham hits the court and Michael Caine remembered", "On this week's arts24 French film show, we pay tribute to British screen legend Michael Caine, who has died at 93, and look at his enduring connection with Fren"),
        story("France 24", 5, "FRANCE 24 turns 20: InfoMigrants, migration news to counter misinformation", "Created in 2017 to combat misinformation and rumours surrounding migration journeys, the InfoMigrants website occupies a unique position within FRANCE 24 and Fr"),
        story("BBC News", 5, "US Supreme Court divided over bans on assault-style rifles used in many mass shootings", "The nine justices are hearing arguments about whether bans on rifles like the AR-15s, which have been used in recent mass shootings, are constitutional."),
        story("Sky News", 5, "British charity runner in critical condition after traffic accident in Colombia", "A British endurance athlete running the length of South America to raise money for Motor Neurone Disease (MND) research is in a critical condition after a road "),
        story("The New York Times", 5, "Leo Reich Says Gen Z Has No Real Problems (and That’s Hilarious)", "“It Gets Worse,” the British comedian’s six-episode series on Paramount+, is about three 20-somethings who — despite what they feel — are totally fine."),
        story("Sky News", 5, "Kim Jong Un visits historic shopping district and takes night cruise as China trip ends", "Kim Jong Un has seen an historic shopping district and taken a night cruise as his state visit to China came to an end."),
        story("The Japan Times", 5, "‘The Chain of Roses’ delivers comic rhythms with crackling tension", "Erika Sawajiri and Ryuhei Maruyama star in Sakichi Sato's action comedy about an amnesiac duo whose fates are entwined."),
        story("The Hindu", 5, "Asia has awakened, future is bullish, says Indonesian President Prabowo", "The two-day New Asia Forum, organised by Danantara, Indonesia’s sovereign wealth fund, seeks to strengthen international cooperation and encourage investment ac"),
        story("The Japan Times", 5, "‘My Crazy Feminist Girlfriend’: Middling adaptation of hit novel retains real-world relevance", "Netflix's lackluster take on a hit South Korean novel lacks teeth, but its themes are depressingly relevant."),
        story("The Japan Times", 5, "Time is right for sovereign AI in Japan, Sakana AI CEO says", "David Ha of Sakana AI and Trend Micro's Eva Chen deny that Japan is behind on AI development."),
        story("Buenos Aires Times", 5, "Trophies just keep coming for the Xeneize", "￼\n\nAfter a four-year drought there seems to be no end in sight to the current flood of silverware that threatens to engulf La Bombonera. Leer más"),
        story("Sky News", 5, "Fort Hood mass killer to be executed on Saturday by method not used since Second World War", "The planned firing squad execution of a former psychiatrist who killed 13 people on a military base will now take place on Saturday, the US army has said."),
        story("Buenos Aires Times", 5, "Poverty rose to 43.4% in third quarter of 2026, says UCA observatory", "￼\n\nExtreme poverty also increased; Report warns economic stabilisation has failed to deliver lasting improvements in living standards. Leer más"),
        story("Sky News", 5, "Temperatures break records, and hit levels not expected for years", "Earth's average temperature in November smashed records - and soared to a level of warmth that many climate models did not expect for another eight years."),
        story("Buenos Aires Times", 5, "Boca Juniors beat Platense to claim third trophy in less than a month", "￼\n\nXeneize cruise to 3-0 victory in Santiago del Estero as Rodolfo Arruabarrena's side continue remarkable run of title-winning form in Copa Argentina final. Le"),
        story("Buenos Aires Times", 5, "Milei’s approval rating tops 40% for first time since February", "￼\n\nAround 57.2% of Argentines say they disapprove of Milei compared to 40.4% who approve, according to latest LatAm Pulse survey. Leer más"),
    )

    private val feed = listOf(elNinoScmp, elNinoHindu, kyivAj, kyivBbc, nobelAbc, nobelHindu, israelNyt, israelHindu, marchand, coetze, ukCna, ukJt) + filler

    private fun together(a: Article, b: Article) = StoryRanker.events(feed, OutletRegions::of, now).any { a in it.stories && b in it.stories }

    @Test fun groupsTheSameEventAcrossOutlets() {
        assertTrue("El Nino, accents folded", together(elNinoScmp, elNinoHindu))
        assertTrue("Kyiv strike", together(kyivAj, kyivBbc))
        assertTrue("Nobel committee", together(nobelAbc, nobelHindu))
        assertTrue("Israeli coalition, shared rare names", together(israelNyt, israelHindu))
        assertTrue("UK and U.K.", together(ukCna, ukJt))
    }

    @Test fun keepsDifferentStoriesApart() {
        assertFalse("two swimmers at the same championships", together(marchand, coetze))
        assertFalse(together(kyivAj, israelHindu))
        assertFalse(together(nobelAbc, elNinoHindu))
    }

    @Test fun nothingIsDropped() {
        assertEquals(feed.toSet(), StoryRanker.bySignificance(feed, OutletRegions::of, now).toSet())
        assertEquals(feed.size, StoryRanker.withTopStoryFirst(feed, OutletRegions::of, now).size)
    }

    @Test fun widelyCoveredEventBeatsANewerSingleLead() {
        // One outlet's lead story, just published, versus an hour-old event four outlets lead with.
        val solo = story("Nation", 0, "County assembly approves new budget for roads", minutesAgo = 5)
        val big = listOf(
            story("BBC News", 0, "Earthquake of magnitude 7.8 strikes off Chile coast, tsunami warning issued", "A powerful earthquake struck off Chile's coast."),
            story("Al Jazeera", 0, "Powerful earthquake strikes off coast of Chile, tsunami warning issued", "The earthquake struck off Chile's northern coast."),
            story("South China Morning Post", 1, "Chile earthquake: magnitude 7.8 quake triggers tsunami warning", "Chile issued a tsunami warning."),
            story("Africanews", 2, "Tsunami warning after magnitude 7.8 earthquake hits Chile", "An earthquake hit off Chile."),
        )
        val top = StoryRanker.withTopStoryFirst(listOf(solo) + big, OutletRegions::of, now).first()
        assertTrue(top in big)
    }

    @Test fun verbatimCopiesCountOnce() {
        // The same press release printed by three outlets is one voice, not three.
        val release = (1..3).map { story("Outlet $it", 30, "Dhaka Bank launches CRM booth at IUBAT", "Dhaka Bank has launched a CRM booth at IUBAT campus.") }
        val event = StoryRanker.events(release, now = now).single()
        assertEquals(StoryRanker.prominence(30), event.score / 0.5.pow(1.0 / 6), 1e-6)
    }

    @Test fun leadPrefersTheBestPlacedCopyWithAPhoto() {
        val noPhoto = story("BBC News", 0, "Earthquake strikes off Chile coast, tsunami warning issued", photo = false)
        val withPhoto = story("Al Jazeera", 1, "Powerful earthquake strikes off coast of Chile, tsunami warning issued")
        assertEquals(withPhoto, StoryRanker.events(listOf(noPhoto, withPhoto), now = now).single().lead)
    }

    private fun Double.pow(x: Double) = Math.pow(this, x)
}
