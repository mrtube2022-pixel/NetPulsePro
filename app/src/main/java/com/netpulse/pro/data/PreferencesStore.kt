package com.netpulse.pro.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.netpulse.pro.diagnostics.BenchmarkRecord
import com.netpulse.pro.dns.DnsResolverProfile
import com.netpulse.pro.signal.SignalSpot
import com.netpulse.pro.ui.i18n.AppLanguage
import com.netpulse.pro.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "netpulse_prefs")

data class UserPreferences(
    val language: AppLanguage = AppLanguage.FA,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val proMode: Boolean = false,
    val domesticSafeMode: Boolean = true,
    val activeResolverIds: Set<String> = setOf("cloudflare", "google", "quad9"),
    val showRegionalPresets: Boolean = false,
    val fastestIpProbingEnabled: Boolean = true,
    val customResolvers: List<DnsResolverProfile> = emptyList(),
    val signalSpots: List<SignalSpot> = emptyList(),
    val benchmarkHistory: List<BenchmarkRecord> = emptyList()
)

class PreferencesStore(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PRO_MODE = booleanPreferencesKey("pro_mode")
        val DOMESTIC_SAFE_MODE = booleanPreferencesKey("domestic_safe_mode")
        val ACTIVE_RESOLVERS = stringSetPreferencesKey("active_resolvers")
        val SHOW_REGIONAL = booleanPreferencesKey("show_regional_presets")
        val FASTEST_IP_PROBE = booleanPreferencesKey("fastest_ip_probe")
        val CUSTOM_RESOLVERS_JSON = stringPreferencesKey("custom_resolvers_json")
        val SIGNAL_SPOTS_JSON = stringPreferencesKey("signal_spots_json")
        val BENCHMARK_HISTORY_JSON = stringPreferencesKey("benchmark_history_json")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        val lang = prefs[Keys.LANGUAGE]?.let { code ->
            AppLanguage.entries.firstOrNull { it.code == code }
        } ?: AppLanguage.FA

        val theme = prefs[Keys.THEME_MODE]?.let { name ->
            ThemeMode.entries.firstOrNull { it.name == name }
        } ?: ThemeMode.DARK

        val proMode = prefs[Keys.PRO_MODE] ?: false
        val domesticSafeMode = prefs[Keys.DOMESTIC_SAFE_MODE] ?: true
        val activeResolvers = prefs[Keys.ACTIVE_RESOLVERS] ?: setOf("cloudflare", "google", "quad9")
        val showRegional = prefs[Keys.SHOW_REGIONAL] ?: false
        val fastestIpProbe = prefs[Keys.FASTEST_IP_PROBE] ?: true

        val customResolvers: List<DnsResolverProfile> = prefs[Keys.CUSTOM_RESOLVERS_JSON]
            ?.let { runCatching { json.decodeFromString<List<DnsResolverProfile>>(it) }.getOrNull() }
            ?: emptyList()

        val spots: List<SignalSpot> = prefs[Keys.SIGNAL_SPOTS_JSON]
            ?.let { runCatching { json.decodeFromString<List<SignalSpot>>(it) }.getOrNull() }
            ?: emptyList()

        val history: List<BenchmarkRecord> = prefs[Keys.BENCHMARK_HISTORY_JSON]
            ?.let { runCatching { json.decodeFromString<List<BenchmarkRecord>>(it) }.getOrNull() }
            ?: emptyList()

        UserPreferences(
            language = lang,
            themeMode = theme,
            proMode = proMode,
            domesticSafeMode = domesticSafeMode,
            activeResolverIds = activeResolvers,
            showRegionalPresets = showRegional,
            fastestIpProbingEnabled = fastestIpProbe,
            customResolvers = customResolvers,
            signalSpots = spots,
            benchmarkHistory = history
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setProMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PRO_MODE] = enabled }
    }

    suspend fun setDomesticSafeMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DOMESTIC_SAFE_MODE] = enabled }
    }

    suspend fun setActiveResolvers(ids: Set<String>) {
        if (ids.isEmpty()) return
        context.dataStore.edit { it[Keys.ACTIVE_RESOLVERS] = ids }
    }

    suspend fun setShowRegionalPresets(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_REGIONAL] = show }
    }

    suspend fun setFastestIpProbing(enabled: Boolean) {
        context.dataStore.edit { it[Keys.FASTEST_IP_PROBE] = enabled }
    }

    suspend fun addCustomResolver(profile: DnsResolverProfile) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_RESOLVERS_JSON]
                ?.let { runCatching { json.decodeFromString<List<DnsResolverProfile>>(it) }.getOrNull() }
                ?: emptyList()
            val updated = current.filterNot { it.id == profile.id } + profile
            prefs[Keys.CUSTOM_RESOLVERS_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun removeCustomResolver(id: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_RESOLVERS_JSON]
                ?.let { runCatching { json.decodeFromString<List<DnsResolverProfile>>(it) }.getOrNull() }
                ?: emptyList()
            val updated = current.filterNot { it.id == id }
            prefs[Keys.CUSTOM_RESOLVERS_JSON] = json.encodeToString(updated)
            val active = prefs[Keys.ACTIVE_RESOLVERS] ?: setOf("cloudflare", "google", "quad9")
            val newActive = (active - id).ifEmpty { setOf("cloudflare", "google", "quad9") }
            prefs[Keys.ACTIVE_RESOLVERS] = newActive
        }
    }

    suspend fun addSignalSpot(spot: SignalSpot) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SIGNAL_SPOTS_JSON]
                ?.let { runCatching { json.decodeFromString<List<SignalSpot>>(it) }.getOrNull() }
                ?: emptyList()
            val updated = (listOf(spot) + current).take(50)
            prefs[Keys.SIGNAL_SPOTS_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun deleteSignalSpot(id: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SIGNAL_SPOTS_JSON]
                ?.let { runCatching { json.decodeFromString<List<SignalSpot>>(it) }.getOrNull() }
                ?: emptyList()
            val updated = current.filterNot { it.id == id }
            prefs[Keys.SIGNAL_SPOTS_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun clearSignalSpots(type: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.SIGNAL_SPOTS_JSON]
                ?.let { runCatching { json.decodeFromString<List<SignalSpot>>(it) }.getOrNull() }
                ?: emptyList()
            val updated = current.filterNot { it.type == type }
            prefs[Keys.SIGNAL_SPOTS_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun addBenchmarkRecord(record: BenchmarkRecord) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.BENCHMARK_HISTORY_JSON]
                ?.let { runCatching { json.decodeFromString<List<BenchmarkRecord>>(it) }.getOrNull() }
                ?: emptyList()
            val updated = (listOf(record) + current).take(30)
            prefs[Keys.BENCHMARK_HISTORY_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun clearBenchmarkHistory() {
        context.dataStore.edit { prefs ->
            prefs[Keys.BENCHMARK_HISTORY_JSON] = "[]"
        }
    }
}
