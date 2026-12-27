<p align="center"><img src="docs/logo.svg" width="120" alt="Newsly logo"></p>

# Newsly

A clean, modern news reader for Android. Newsly puts **world headlines** and **news from where you are** side by side, with categories, search, bookmarks and offline reading, all in a calm editorial design. Alongside the news it shows **the weather and air quality** where you are, **markets** (the dollar, gold, silver, local and world stocks, and crypto), and an optional **live headline** in the notification drawer.

Built with Kotlin and Jetpack Compose. No API key or account needed.

## Screenshots

| Welcome | Make it yours | Near you |
|:---:|:---:|:---:|
| <img src="docs/screenshots/welcome.png" width="240" alt="Welcome screen with the handwritten Newsly wordmark"> | <img src="docs/screenshots/theme-picker.png" width="240" alt="Theme picker with appearance, accent colour and text size"> | <img src="docs/screenshots/near-you.png" width="240" alt="Near you feed showing local London news"> |

| Story options | Search | Dark mode |
|:---:|:---:|:---:|
| <img src="docs/screenshots/story-options.png" width="240" alt="Long-press options: share, save, copy link, open in browser"> | <img src="docs/screenshots/search.png" width="240" alt="Search results for climate change"> | <img src="docs/screenshots/dark-mode.png" width="240" alt="Near you feed in dark mode"> |

### New in 0.2.0

| Weather | Air quality & 7 days | Markets |
|:---:|:---:|:---:|
| <img src="docs/screenshots/weather.png" width="240" alt="Weather tab: current temperature, next 24 hours and air quality for London"> | <img src="docs/screenshots/forecast.png" width="240" alt="Pollutant levels and a 7-day forecast with temperature range bars"> | <img src="docs/screenshots/markets.png" width="240" alt="Markets tab: pound against the dollar, gold and silver with local prices per gram"> |

| Local & world markets | Price chart | Crypto |
|:---:|:---:|:---:|
| <img src="docs/screenshots/markets-local.png" width="240" alt="FTSE 100 as the local market, then world indices with sparklines"> | <img src="docs/screenshots/market-chart.png" width="240" alt="One-year gold chart with a touch tooltip and day stats"> | <img src="docs/screenshots/crypto.png" width="240" alt="Crypto prices in dollars with local-currency equivalents"> |

| Live headline settings | Markets in dark mode |
|:---:|:---:|
| <img src="docs/screenshots/live-settings.png" width="240" alt="Live headline settings: worldwide or near me, interests and topics"> | <img src="docs/screenshots/markets-dark.png" width="240" alt="Markets tab in dark mode"> |

<p align="center"><img src="docs/screenshots/live-headline.png" width="480" alt="The live headline in the notification drawer, with Next and Refresh buttons"><br><sub>The live headline in the notification drawer</sub></p>

<sub>Screenshots show headlines and publisher logos from live feeds; the World feed's story photos belong to their publishers and aren't reproduced here. The 0.2.0 screenshots use the debug build's pretend location (London).</sub>

## Features

- **World and Near you.** Top stories from about twenty outlets across every region, including BBC News, The Guardian, The New York Times, Al Jazeera, South China Morning Post, The Japan Times, CNA, The Hindu, Arab News, Africanews, Nation (Kenya), Buenos Aires Times and Euronews. Next to them is local news for your city, topped up with stories from across your country, detected from your approximate location.
- **Any country.** Filter World to a single country, from a searchable list of every country, to see news from and about it.
- **Sort.** Order stories by *Latest*, *Top picks* (biggest stories first: the events the most outlets cover most prominently) or *By outlet*.
- **Top story by significance, not age.** The story that leads World, Near you and the live headline is chosen by editorial consensus: stories about the same event are grouped across outlets, and each event is scored on how many outlets cover it, how prominently each places it, how many world regions they span, and how recent it is. Nothing is removed from the feed; only the order changes. See `StoryRanker.kt`.
- **Categories.** Top, Business, Tech, Science, Health, Sports and Entertainment, for both world and local news.
- **Search.** Results appear as you type, covering the past week across thousands of outlets, with recent searches kept for quick reuse.
- **In-app reading.** Tap a story to read it in full inside the app, with its photos and in Newsly's own type and theme. Stories the app can't show (subscriber-only ones, and sites that refuse the request) show their summary and open on the publisher's page, still inside the app.
- **Share anything.** A share button on top stories, and a long-press menu on every story to share, save, copy the link or open it in the browser.
- **Bookmarks.** Save stories to a Saved grid that stays readable offline, full text included where the app can show it, with undo on removal.
- **Always fresh, offline first.** Every feed is saved on the device, so the app opens instantly. Coming back after a while refreshes anything older than 10 minutes in the background: after half an hour or more away a spinner shows it's happening. If you're at the top the new stories just appear, and if you're mid-read a "new stories" pill lets you jump up when you're ready. Offline, a clear banner says how old the stories are.
- **Follows you.** Travel to another city and Near you switches to it the next time you open the app.
- **Make it yours.** Light, dark or system theme, five accent colours and a larger text option, chosen on first launch and changeable any time.
- **First-launch welcome.** The Newsly wordmark writes itself out like pen on paper. It respects the system's reduced-motion setting.
- **Weather.** A Weather tab with the temperature, conditions and "feels like" where you are, the next 24 hours, a 7-day forecast, humidity, wind and gusts, UV, pressure, visibility, rain, sunrise and sunset.
- **Air quality.** The US Air Quality Index with plain-language health advice, a warning when it's due to get worse later in the day, and PM2.5, PM10, ozone, NO₂, SO₂ and CO levels.
- **Markets.** A Markets tab that leads with the dollar, gold and silver, both on world markets and in your own currency (gold and silver per gram, and per bhori or tola in Bangladesh, India, Pakistan and Nepal). Then your country's stock market (DSEX with top gainers and losers in Bangladesh; the main index in about 30 other countries), world indices and the main cryptocurrencies. Tap anything for a chart over 1 day, 1 week, 1 month, 1 year or 5 years; touch and drag to read values.
- **Live headline.** An optional notification that keeps one story from your interests in the notification drawer, with Next and Refresh buttons. Choose worldwide stories or only ones from where you are, pick categories and add your own topics. It refreshes itself every half hour and plays a short chime when a new top story arrives (can be turned off).
- **Built-in ad blocker.** Publisher pages opened in the app skip requests to about 150 ad, tracking and "sponsored stories" networks, and hide the empty ad slots left behind. It's on by default, shows how many requests it blocked on the page, and can be turned off from the page's menu.

## Tech stack

| Area | Library |
|---|---|
| UI | Jetpack Compose, Material 3 |
| Architecture | ViewModel + StateFlow, repository pattern, manual dependency container |
| Networking | OkHttp, Android's XmlPullParser for RSS / Media RSS |
| Article text | jsoup, with the app's own story extractor |
| Images | Coil, with a 150 MB disk cache for offline photos |
| Storage | Room (bookmarks, feed cache), SharedPreferences (settings, recent searches) |
| Location | Fused Location Provider (coarse only) + Geocoder |
| Reading | WebView reader with a built-in ad and tracker blocker, Chrome Custom Tabs for "Open in browser" |
| Background work | WorkManager (live headline refresh) |
| Weather | Open-Meteo forecast and air quality APIs |
| Markets | Yahoo Finance chart data, Dhaka Stock Exchange site; charts drawn with Compose Canvas |

Min SDK 26 (Android 8.0), target SDK 35.

## Getting started

Requirements: Android Studio (Ladybug or newer) with JDK 17+, and the Android 15 (API 35) SDK.

1. Clone the repository:
   ```bash
   git clone https://github.com/ashifReza/newsly.git
   ```
2. Open the project in Android Studio and let Gradle sync.
3. Run the `app` configuration on a device or emulator.

Or from the command line:

```bash
./gradlew installDebug
```

### Testing Near you in other places

Debug builds can pretend to be somewhere else, so you can check local news without travelling. Leave the app and come back after each command; it picks up the new place on return.

```bash
adb shell "am broadcast -a com.example.newsly.DEBUG_SET_LOCATION --es city Paris --es country_code FR --es country France"
adb shell am broadcast -a com.example.newsly.DEBUG_SET_LOCATION --ez clear true
```

The Markets tab and the live headline use the pretend place too. To move the Weather tab as well, add coordinates:

```bash
adb shell "am broadcast -a com.example.newsly.DEBUG_SET_LOCATION --es city Paris --es country_code FR --es country France --ef lat 48.86 --ef lon 2.35"
```

Release builds don't include this.

## Project structure

```
app/src/main/java/com/example/newsly/
├── data/
│   ├── remote/       RSS client, publisher feeds, Google News feeds
│   ├── cache/        Room database holding the last copy of every feed
│   ├── bookmarks/    Room database for saved stories
│   ├── weather/      Open-Meteo forecast and air quality
│   ├── markets/      Market quotes and charts, DSE reader, country → index and currency
│   ├── reader/       Full story text: page extractor, Google News links, saved copies
│   ├── rank/         StoryRanker: groups stories by event and scores their significance
│   ├── NewsRepository.kt   Show-saved-then-refresh logic, search cache
│   ├── AppSettings.kt      Theme, accent, text size, onboarding state
│   └── Category.kt, RecentSearches.kt, Article.kt
├── location/         Approximate location → city and country, with fallbacks
├── live/             Live headline: story picking, notification, WorkManager refresh
├── web/              Ad and tracker blocker for the in-app reader
├── ui/
│   ├── theme/        Colours, typography, text scaling
│   ├── components/   Cards, chips, toggles, banners, line icons
│   ├── onboarding/   Pen-written wordmark, theme picker
│   ├── weather/      Weather tab
│   ├── markets/      Markets tab, sparklines and price charts
│   ├── HomeScreen.kt, SearchScreen.kt, SavedScreen.kt
│   ├── ArticleDetailScreen.kt, ArticleWebScreen.kt
│   ├── LiveHeadlinesSettings.kt  Live headline on/off, scope, interests, topics
│   ├── NewsApp.kt          Bottom navigation and screen stack
│   └── NewsViewModel.kt
└── util/             Sharing, Custom Tabs
```

## How the news is sourced

- **World** comes straight from publishers' own RSS feeds, which include photos and summaries. Each outlet contributes at most 5 stories to Top (10 to other categories) so no single source dominates. Filtering to a country uses Google News coverage of it, plus that country's own outlets where listed.
- **Near you** combines Google News RSS (the city's feed, a city search and a country-wide search) with the country's own outlets' feeds, which carry photos. Outlets are listed for about 30 countries in `PublisherFeeds.kt`. Stories from the World outlets that mention the country are mixed in too, and recent photo stories are always kept. Countries without English outlets of their own show mostly Google News stories, with logos instead of photos. When a story arrives from both, the outlet's copy (with its photo) is kept, and no outlet gets more than 8 stories.
- **Search** uses Google News RSS. Google News doesn't carry photos, so those cards show the publisher's logo instead.
- Stories from feeds without photos (Al Jazeera) get the article page's preview image (`og:image`), looked up once per story and saved.
- The full text of a story is read from the publisher's page when you open or save it (`data/reader/`), credited with a link to the original, and kept on the device for 14 days, or longer for saved stories. Paywalls are respected: stories marked as subscriber-only, and sites that refuse the request, open on the publisher's own page.
- To check the extractor against live stories from every listed outlet: `NEWSLY_LIVE=1 ./gradlew testDebugUnitTest --tests '*LivePublisherCheck'`, then see `app/build/reader-check.txt`.
- Third-party ad and tracking requests are blocked by default (publishers' own ads aren't); the blocker can be turned off.
- Story links are only opened if they're ordinary web (`http`/`https`) links, and a page in the reader can only hand off to other apps (`mailto:`, `tel:`, `sms:`, `market:`) when you tap a link.
- Only coarse location is requested. News uses only the resulting city and country name. The Weather tab sends Open-Meteo your position rounded to about 1 km; no other coordinates leave the device.

## Weather and market data

- **Weather and air quality** come from [Open-Meteo](https://open-meteo.com) (CC BY 4.0, credited in the app). No key is needed. Its free tier is for non-commercial use.
- **Dollar, indices and crypto** come from Yahoo Finance's chart endpoint, with no key. Prices may be delayed.
- **Gold and silver** headline prices are live spot prices from [gold-api.com](https://gold-api.com) (free, no key). Yahoo's gold and silver futures are used only for the charts and the day's % move, since futures run ahead of spot and jump when contracts roll over.
- **Bangladesh's official gold and silver rates** (22K, 21K, 18K and traditional, per gram and per bhori) are read from the [BAJUS rate page](https://www.bajus.org/gold-price), the official source that sites such as GoldR.org also use. BAJUS has no data feed, so the app reads its page and has backups: it retries once, then shows the last rates it read successfully (saved on the device), and on a device that has never read them, rates built into the app. A warning on the card says when rates aren't live. If the world price feeds are down too, the cards still show the official rates. Elsewhere, local gold and silver figures are the world spot price converted at the current dollar rate, not shop prices.
- **Bangladesh's market (DSEX and the day's movers)** is read from data embedded in the Dhaka Stock Exchange home page, as there's no free feed. A redesign of dse.com.bd can break it; the card then says the data isn't available. The change shown is since that session's open.
- Nothing on the Markets tab is investment advice, and the app says so.

### Before publishing to a store

Showing publishers' full article text inside the app is fine for personal use, but a published app would generally need their permission or a licensed source.

Google News RSS is unofficial: its format can change without notice, and its terms for use in published apps are unclear. Publisher feeds have their own terms too, and some allow personal use only. Before a public release, move to a licensed news API (for example NewsData.io) behind your own backend, which also lets you cache responses for all users and keep any API keys off the device.

The same goes for the new data: Yahoo Finance's endpoint is unofficial, the DSE data is read from a web page, and Open-Meteo's free tier is non-commercial. A published app needs a licensed market data provider and an Open-Meteo subscription (or another weather API).

## Design

- **Type:** Bricolage Grotesque for headlines, Figtree for body text, and Dancing Script for the welcome wordmark.
- **Colour:** an off-white / near-black base with one accent colour (Ember by default).
- **Shape:** large rounded cards, pill controls, and a Home / Weather / Markets / Search / Saved bottom bar.
- **Charts:** one series each, 2px lines over a light wash, hairline gridlines, and green ▲ / red ▼ that always comes with the arrow and the figure, never colour alone.

## Changelog

### Unreleased

- **Read stories in the app.** Full text and photos, saved on the device, for publisher and Google News stories alike. Falls back to the publisher's page where that isn't possible.
- Shimmering placeholders while news, search results, saved stories, weather, markets and story text load.
- Gold and silver details lead with the official BAJUS rates in Bangladesh, and open even when the world price chart has no data.
- Returning after a long time away always refreshes, on Home, Weather and Markets; a feed that failed to load is retried too. One slow outlet no longer holds up the whole feed.
- A light tick when you've pulled far enough to refresh.
- Official BAJUS gold and silver rates for Bangladesh on the Markets tab, with the old-jewellery buyback price (BAJUS's 15% rule).
- Gold and silver headline prices now use live spot prices instead of futures.
- Backups for when BAJUS or a price feed is down: retry, saved rates, built-in rates, with a warning on screen.
- Unit tests for the BAJUS parser and its fallbacks.
- Live headline starts with the top story (the same one Home leads with) and shows its photo: a thumbnail when collapsed, the full picture when expanded. Stories without a photo show the publisher's logo.
- A short chime (an original two-note sound, `res/raw/newsly_chime.wav`) when the live headline gets a new top story; Next and refreshes with the same story stay silent. It can be turned off in Settings.
- Top story and *Top picks* now ranked by significance (cross-outlet coverage, placement, reach, recency) instead of recency. Each outlet's two leading stories are always kept, where before only its newest made the cut.
- Fixed pull to refresh sometimes stopping without refreshing, when a background update (such as the location re-check on returning to the app) started at the same time. A refresh you start also retries once if it fails.

### 0.2.0

- New **Weather** tab: current conditions, next 24 hours, 7-day forecast, air quality and pollutants, and today's details.
- New **Markets** tab: the dollar, gold and silver in world and local terms, your country's stock market, world indices and crypto, with interactive charts.
- New **live headline** notification, worldwide or near you, picked from your interests and topics.
- **Built-in ad and tracker blocker** for publisher pages.
- **Security:** feed links must be web links, and pages in the reader can't open other apps without a tap.
- Debug builds can pretend to be somewhere else for the Weather tab too.

### 0.1.0

- First release: World and Near you news, categories, search, bookmarks, offline reading, sharing and theming.

## Logo

The Newsly mark is an original design: a single pen-stroke "N" followed by the accent dot from the "Newsly." wordmark. The source is [`docs/logo.svg`](docs/logo.svg); the Android adaptive icon (with a themed-icon layer) is in `app/src/main/res/drawable/ic_launcher_*.xml`.

## Third-party licences

The fonts are bundled from [Google Fonts](https://fonts.google.com) under the SIL Open Font License 1.1. The licence texts are in [`third_party_licenses/fonts/`](third_party_licenses/fonts/).

News content, logos and photos belong to their respective publishers.
