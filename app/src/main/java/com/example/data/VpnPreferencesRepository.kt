package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppColorPalette
import com.example.model.DnsPreset
import com.example.model.SessionLogItem
import com.example.model.SpeedTestRecord
import com.example.model.ThemeMode
import com.example.model.VpnProtocol
import com.example.model.WireGuardKeyPair
import com.example.model.WireGuardProfile
import com.example.vpn.RealWireGuardManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.vpnDataStore: DataStore<Preferences> by preferencesDataStore(name = "rss_swifttunnel_prefs")

data class PersistedVpnSettings(
    val profiles: List<WireGuardProfile> = emptyList(),
    val selectedProfileId: String = "",
    val selectedCountryCode: String = "",
    val favoriteCountryCodes: Set<String> = emptySet(),
    val protocol: VpnProtocol = VpnProtocol.WIREGUARD,
    val dnsPreset: DnsPreset = DnsPreset.CLOUDFLARE,
    val customDnsIp: String = "",
    val mtuSize: Int = 1380,
    val useProfileDnsAndMtu: Boolean = true,
    val killSwitchEnabled: Boolean = true,
    val splitTunnelingEnabled: Boolean = false,
    val adBlockerEnabled: Boolean = true,
    val ipv6LeakGuardEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val colorPalette: AppColorPalette = AppColorPalette.CYAN,
    val favoriteProfileIds: Set<String> = emptySet(),
    val excludedApps: Set<String> = emptySet(),
    val keyPair: WireGuardKeyPair? = null,
    val speedHistory: List<SpeedTestRecord> = emptyList(),
    val sessionLogs: List<SessionLogItem> = emptyList(),
    val githubRepo: String = "",
    val autoCheckUpdates: Boolean = true,
    val skippedUpdateTag: String = "",
    val lastUpdateCheckLabel: String = ""
)

class VpnPreferencesRepository(private val context: Context) {

    private object Keys {
        val PROFILES_JSON = stringPreferencesKey("wg_profiles_json")
        val SELECTED_PROFILE_ID = stringPreferencesKey("selected_profile_id")
        val SELECTED_COUNTRY_CODE = stringPreferencesKey("selected_country_code")
        val FAVORITE_COUNTRIES = stringSetPreferencesKey("favorite_countries")
        val PROTOCOL = stringPreferencesKey("protocol")
        val DNS_PRESET = stringPreferencesKey("dns_preset")
        val CUSTOM_DNS_IP = stringPreferencesKey("custom_dns_ip")
        val MTU_SIZE = intPreferencesKey("mtu_size")
        val USE_PROFILE_OVERRIDES = booleanPreferencesKey("use_profile_overrides")
        val KILL_SWITCH = booleanPreferencesKey("kill_switch")
        val SPLIT_TUNNEL = booleanPreferencesKey("split_tunnel")
        val AD_BLOCKER = booleanPreferencesKey("ad_blocker")
        val IPV6_GUARD = booleanPreferencesKey("ipv6_guard")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val COLOR_PALETTE = stringPreferencesKey("color_palette")
        val FAVORITE_PROFILES = stringSetPreferencesKey("favorite_profiles")
        val EXCLUDED_APPS = stringSetPreferencesKey("excluded_apps")
        val WG_PUBLIC_KEY = stringPreferencesKey("wg_public_key")
        val WG_PRIVATE_KEY = stringPreferencesKey("wg_private_key")
        val WG_KEY_DATE = stringPreferencesKey("wg_key_date")
        val SPEED_HISTORY_JSON = stringPreferencesKey("speed_history_json")
        val SESSION_LOGS_JSON = stringPreferencesKey("session_logs_json")
        val GITHUB_REPO = stringPreferencesKey("github_repo_slug")
        val AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        val SKIPPED_UPDATE_TAG = stringPreferencesKey("skipped_update_tag")
        val LAST_UPDATE_CHECK = stringPreferencesKey("last_update_check_label")
    }

    val settingsFlow: Flow<PersistedVpnSettings> = context.vpnDataStore.data.map { prefs ->
        val pub = prefs[Keys.WG_PUBLIC_KEY]
        val priv = prefs[Keys.WG_PRIVATE_KEY]
        val keyDate = prefs[Keys.WG_KEY_DATE] ?: ""
        val keyPair = if (!pub.isNullOrBlank() && !priv.isNullOrBlank()) {
            WireGuardKeyPair(pub, priv, keyDate)
        } else null

        PersistedVpnSettings(
            profiles = decodeProfiles(prefs[Keys.PROFILES_JSON]),
            selectedProfileId = prefs[Keys.SELECTED_PROFILE_ID] ?: "",
            selectedCountryCode = prefs[Keys.SELECTED_COUNTRY_CODE] ?: "",
            favoriteCountryCodes = prefs[Keys.FAVORITE_COUNTRIES] ?: emptySet(),
            protocol = prefs[Keys.PROTOCOL]?.let { name ->
                VpnProtocol.entries.firstOrNull { it.name == name }
            } ?: VpnProtocol.WIREGUARD,
            dnsPreset = prefs[Keys.DNS_PRESET]?.let { name ->
                DnsPreset.entries.firstOrNull { it.name == name }
            } ?: DnsPreset.CLOUDFLARE,
            customDnsIp = prefs[Keys.CUSTOM_DNS_IP] ?: "",
            mtuSize = prefs[Keys.MTU_SIZE] ?: 1380,
            useProfileDnsAndMtu = prefs[Keys.USE_PROFILE_OVERRIDES] ?: true,
            killSwitchEnabled = prefs[Keys.KILL_SWITCH] ?: true,
            splitTunnelingEnabled = prefs[Keys.SPLIT_TUNNEL] ?: false,
            adBlockerEnabled = prefs[Keys.AD_BLOCKER] ?: true,
            ipv6LeakGuardEnabled = prefs[Keys.IPV6_GUARD] ?: true,
            themeMode = prefs[Keys.THEME_MODE]?.let { name ->
                ThemeMode.entries.firstOrNull { it.name == name }
            } ?: ThemeMode.DARK,
            colorPalette = prefs[Keys.COLOR_PALETTE]?.let { name ->
                AppColorPalette.entries.firstOrNull { it.name == name }
            } ?: AppColorPalette.CYAN,
            favoriteProfileIds = prefs[Keys.FAVORITE_PROFILES] ?: emptySet(),
            excludedApps = prefs[Keys.EXCLUDED_APPS] ?: emptySet(),
            keyPair = keyPair,
            speedHistory = decodeSpeedHistory(prefs[Keys.SPEED_HISTORY_JSON]),
            sessionLogs = decodeSessionLogs(prefs[Keys.SESSION_LOGS_JSON]),
            githubRepo = prefs[Keys.GITHUB_REPO] ?: "",
            autoCheckUpdates = prefs[Keys.AUTO_CHECK_UPDATES] ?: true,
            skippedUpdateTag = prefs[Keys.SKIPPED_UPDATE_TAG] ?: "",
            lastUpdateCheckLabel = prefs[Keys.LAST_UPDATE_CHECK] ?: ""
        )
    }

    suspend fun saveProfiles(profiles: List<WireGuardProfile>) {
        val arr = JSONArray()
        profiles.forEach { p ->
            arr.put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("endpoint", p.endpoint)
                    put("publicKey", p.publicKey)
                    put("privateKey", p.privateKey)
                    put("address", p.address)
                    put("dns", p.dns)
                    put("mtu", p.mtu)
                    put("allowedIps", p.allowedIps)
                    put("presharedKey", p.presharedKey)
                    put("persistentKeepalive", p.persistentKeepalive)
                    put("rawConfig", p.rawConfig)
                    put("countryLabel", p.countryLabel)
                    put("countryCode", p.countryCode)
                }
            )
        }
        context.vpnDataStore.edit { it[Keys.PROFILES_JSON] = arr.toString() }
    }

    suspend fun setSelectedProfileId(id: String) {
        context.vpnDataStore.edit { it[Keys.SELECTED_PROFILE_ID] = id }
    }

    suspend fun setSelectedCountryCode(code: String) {
        context.vpnDataStore.edit { it[Keys.SELECTED_COUNTRY_CODE] = code }
    }

    suspend fun setFavoriteCountries(codes: Set<String>) {
        context.vpnDataStore.edit { it[Keys.FAVORITE_COUNTRIES] = codes }
    }

    suspend fun setProtocol(protocol: VpnProtocol) {
        context.vpnDataStore.edit { it[Keys.PROTOCOL] = protocol.name }
    }

    suspend fun setDns(preset: DnsPreset, customIp: String) {
        context.vpnDataStore.edit {
            it[Keys.DNS_PRESET] = preset.name
            it[Keys.CUSTOM_DNS_IP] = customIp
        }
    }

    suspend fun setMtuSize(mtu: Int) {
        context.vpnDataStore.edit { it[Keys.MTU_SIZE] = mtu.coerceIn(1280, 1420) }
    }

    suspend fun setUseProfileDefaults(enabled: Boolean) {
        context.vpnDataStore.edit { it[Keys.USE_PROFILE_OVERRIDES] = enabled }
    }

    suspend fun setKillSwitch(enabled: Boolean) {
        context.vpnDataStore.edit { it[Keys.KILL_SWITCH] = enabled }
    }

    suspend fun setSplitTunneling(enabled: Boolean) {
        context.vpnDataStore.edit { it[Keys.SPLIT_TUNNEL] = enabled }
    }

    suspend fun setAdBlocker(enabled: Boolean) {
        context.vpnDataStore.edit { it[Keys.AD_BLOCKER] = enabled }
    }

    suspend fun setIpv6Guard(enabled: Boolean) {
        context.vpnDataStore.edit { it[Keys.IPV6_GUARD] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.vpnDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setColorPalette(palette: AppColorPalette) {
        context.vpnDataStore.edit { it[Keys.COLOR_PALETTE] = palette.name }
    }

    suspend fun setFavoriteProfiles(ids: Set<String>) {
        context.vpnDataStore.edit { it[Keys.FAVORITE_PROFILES] = ids }
    }

    suspend fun setExcludedApps(apps: Set<String>) {
        context.vpnDataStore.edit { it[Keys.EXCLUDED_APPS] = apps }
    }

    suspend fun saveKeyPair(keyPair: WireGuardKeyPair) {
        context.vpnDataStore.edit {
            it[Keys.WG_PUBLIC_KEY] = keyPair.publicKey
            it[Keys.WG_PRIVATE_KEY] = keyPair.privateKey
            it[Keys.WG_KEY_DATE] = keyPair.generatedAtLabel
        }
    }

    suspend fun getOrCreateKeyPair(): WireGuardKeyPair {
        val current = settingsFlow.first().keyPair
        if (current != null) return current
        val created = RealWireGuardManager.generateRealKeyPair()
        saveKeyPair(created)
        return created
    }

    suspend fun setGitHubRepo(slug: String) {
        context.vpnDataStore.edit { it[Keys.GITHUB_REPO] = slug.trim() }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) {
        context.vpnDataStore.edit { it[Keys.AUTO_CHECK_UPDATES] = enabled }
    }

    suspend fun setSkippedUpdateTag(tag: String) {
        context.vpnDataStore.edit { it[Keys.SKIPPED_UPDATE_TAG] = tag }
    }

    suspend fun setLastUpdateCheckLabel(label: String) {
        context.vpnDataStore.edit { it[Keys.LAST_UPDATE_CHECK] = label }
    }

    suspend fun saveSpeedHistory(records: List<SpeedTestRecord>) {
        val json = JSONArray()
        records.take(10).forEach { r ->
            json.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("ts", r.timestampLabel)
                    put("serverName", r.serverName)
                    put("protocol", r.protocolName)
                    put("dl", r.downloadMbps)
                    put("ul", r.uploadMbps)
                    put("ping", r.pingMs)
                    put("jitter", r.jitterMs)
                    put("loss", r.packetLossPct)
                }
            )
        }
        context.vpnDataStore.edit { it[Keys.SPEED_HISTORY_JSON] = json.toString() }
    }

    suspend fun saveSessionLogs(logs: List<SessionLogItem>) {
        val json = JSONArray()
        logs.take(12).forEach { l ->
            json.put(
                JSONObject().apply {
                    put("id", l.id)
                    put("serverName", l.serverName)
                    put("protocol", l.protocolName)
                    put("duration", l.durationLabel)
                    put("dataMb", l.dataUsedMb)
                    put("endedAt", l.endedAtLabel)
                }
            )
        }
        context.vpnDataStore.edit { it[Keys.SESSION_LOGS_JSON] = json.toString() }
    }

    private fun decodeProfiles(raw: String?): List<WireGuardProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val pName = o.getString("name")
                    val pEndpoint = o.getString("endpoint")
                    var cLabel = o.optString("countryLabel", "")
                    var cCode = o.optString("countryCode", "")

                    if (pName.contains("auto", ignoreCase = true) ||
                        pName.contains("warp", ignoreCase = true) ||
                        pEndpoint.contains("cloudflareclient.com", ignoreCase = true)
                    ) {
                        cLabel = "Nearest Edge (Anycast)"
                        cCode = ""
                    }

                    add(
                        WireGuardProfile(
                            id = o.getString("id"),
                            name = pName,
                            endpoint = pEndpoint,
                            publicKey = o.getString("publicKey"),
                            privateKey = o.getString("privateKey"),
                            address = o.optString("address", "10.0.0.2/32"),
                            dns = o.optString("dns", "1.1.1.1"),
                            mtu = o.optInt("mtu", 1380),
                            allowedIps = o.optString("allowedIps", "0.0.0.0/0, ::/0"),
                            presharedKey = o.optString("presharedKey", ""),
                            persistentKeepalive = o.optInt("persistentKeepalive", 25),
                            rawConfig = o.optString("rawConfig", ""),
                            countryLabel = cLabel,
                            countryCode = cCode
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun decodeSpeedHistory(raw: String?): List<SpeedTestRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        SpeedTestRecord(
                            id = o.getString("id"),
                            timestampLabel = o.getString("ts"),
                            serverName = o.getString("serverName"),
                            protocolName = o.getString("protocol"),
                            downloadMbps = o.getDouble("dl"),
                            uploadMbps = o.getDouble("ul"),
                            pingMs = o.getInt("ping"),
                            jitterMs = o.getInt("jitter"),
                            packetLossPct = o.getDouble("loss")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun decodeSessionLogs(raw: String?): List<SessionLogItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        SessionLogItem(
                            id = o.getString("id"),
                            serverName = o.getString("serverName"),
                            protocolName = o.getString("protocol"),
                            durationLabel = o.getString("duration"),
                            dataUsedMb = o.getDouble("dataMb"),
                            endedAtLabel = o.getString("endedAt")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
