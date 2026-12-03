package com.example.newsly.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { LIGHT, DARK, SYSTEM }

enum class Accent { EMBER, COBALT, JADE, VIOLET, SAFFRON }

enum class TextSize { STANDARD, LARGE }

/** Where the live headline's stories come from. */
enum class LiveScope { WORLD, NEAR_ME }

data class Settings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: Accent = Accent.EMBER,
    val textSize: TextSize = TextSize.STANDARD,
    val onboardingDone: Boolean = false,
    /** Block ads and trackers on publisher pages opened in the app. */
    val blockAds: Boolean = true,
    /** A live headline in the notification drawer, picked from [interests] and [keywords]. */
    val liveHeadlines: Boolean = false,
    val interests: Set<Category> = setOf(Category.TOP),
    val liveScope: LiveScope = LiveScope.WORLD,
    /** A short chime when the live headline gets a new top story. */
    val liveSound: Boolean = true,
    /** Extra topics the user typed, such as "cricket" or "Bangladesh economy". */
    val keywords: List<String> = emptyList(),
)

/** Appearance choices and first-launch state, kept in SharedPreferences. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    fun setThemeMode(mode: ThemeMode) = update { it.copy(themeMode = mode) }
    fun setAccent(accent: Accent) = update { it.copy(accent = accent) }
    fun setTextSize(size: TextSize) = update { it.copy(textSize = size) }
    fun setBlockAds(enabled: Boolean) = update { it.copy(blockAds = enabled) }
    fun setLiveHeadlines(enabled: Boolean) = update { it.copy(liveHeadlines = enabled) }
    fun setLiveScope(scope: LiveScope) = update { it.copy(liveScope = scope) }
    fun setLiveSound(enabled: Boolean) = update { it.copy(liveSound = enabled) }
    fun toggleInterest(category: Category) = update {
        val new = if (category in it.interests) it.interests - category else it.interests + category
        it.copy(interests = new)
    }
    fun addKeyword(keyword: String) = update {
        val k = keyword.trim().replace(Regex("\\s+"), " ").take(MAX_KEYWORD_LENGTH)
        if (k.isEmpty() || it.keywords.any { old -> old.equals(k, ignoreCase = true) } || it.keywords.size >= MAX_KEYWORDS) it
        else it.copy(keywords = it.keywords + k)
    }
    fun removeKeyword(keyword: String) = update { it.copy(keywords = it.keywords - keyword) }
    fun finishOnboarding() = update { it.copy(onboardingDone = true) }

    private fun update(change: (Settings) -> Settings) {
        val new = change(_settings.value)
        prefs.edit()
            .putString(KEY_MODE, new.themeMode.name)
            .putString(KEY_ACCENT, new.accent.name)
            .putString(KEY_TEXT_SIZE, new.textSize.name)
            .putBoolean(KEY_ONBOARDING_DONE, new.onboardingDone)
            .putBoolean(KEY_BLOCK_ADS, new.blockAds)
            .putBoolean(KEY_LIVE, new.liveHeadlines)
            .putString(KEY_LIVE_SCOPE, new.liveScope.name)
            .putBoolean(KEY_LIVE_SOUND, new.liveSound)
            .putString(KEY_INTERESTS, new.interests.joinToString(",") { it.name })
            .putString(KEY_KEYWORDS, new.keywords.joinToString("\n"))
            .apply()
        _settings.value = new
    }

    private fun load() = Settings(
        themeMode = enumOr(prefs.getString(KEY_MODE, null), ThemeMode.SYSTEM),
        accent = enumOr(prefs.getString(KEY_ACCENT, null), Accent.EMBER),
        textSize = enumOr(prefs.getString(KEY_TEXT_SIZE, null), TextSize.STANDARD),
        onboardingDone = prefs.getBoolean(KEY_ONBOARDING_DONE, false),
        blockAds = prefs.getBoolean(KEY_BLOCK_ADS, true),
        liveHeadlines = prefs.getBoolean(KEY_LIVE, false),
        liveScope = enumOr(prefs.getString(KEY_LIVE_SCOPE, null), LiveScope.WORLD),
        liveSound = prefs.getBoolean(KEY_LIVE_SOUND, true),
        interests = prefs.getString(KEY_INTERESTS, null)
            ?.split(',')?.mapNotNull { runCatching { enumValueOf<Category>(it) }.getOrNull() }?.toSet()
            ?: setOf(Category.TOP),
        keywords = prefs.getString(KEY_KEYWORDS, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty(),
    )

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        name?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default

    private companion object {
        const val KEY_MODE = "theme_mode"
        const val KEY_ACCENT = "accent"
        const val KEY_TEXT_SIZE = "text_size"
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_BLOCK_ADS = "block_ads"
        const val KEY_LIVE = "live_headlines"
        const val KEY_LIVE_SCOPE = "live_scope"
        const val KEY_LIVE_SOUND = "live_sound"
        const val KEY_INTERESTS = "interests"
        const val KEY_KEYWORDS = "keywords"
        const val MAX_KEYWORDS = 8
        const val MAX_KEYWORD_LENGTH = 40
    }
}
