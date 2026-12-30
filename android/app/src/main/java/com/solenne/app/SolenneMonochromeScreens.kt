package com.solenne.app

import androidx.compose.runtime.Composable

enum class SolennePage(val id: String, val label: String, val subtitle: String) {
    CLOCK("clock", "Faces", "Custom lock-screen faces & widgets"),
    MUSIC("music", "Music", "Now Playing & synced lyrics"),
    DECK("deck", "Deck", "Monochrome touch macro deck"),
    STATS("stats", "PC Stats", "CPU, GPU, Memory, Network & Disk"),
    NUMPAD("numpad", "Numpad", "Quick monochrome keypad"),
    FOCUS("focus", "Focus", "Focus, Timer & Stopwatch");

    companion object {
        val DEFAULT_CSV: String = listOf(CLOCK, MUSIC, DECK, STATS, NUMPAD).joinToString(",") { it.id }

        fun fromId(id: String): SolennePage? = entries.firstOrNull { it.id == id.trim() }

        fun parseEnabled(raw: String): List<SolennePage> {
            val parsed = raw.split(",")
                .mapNotNull { fromId(it) }
                .distinct()
            return when {
                parsed.isEmpty() -> listOf(CLOCK)
                CLOCK !in parsed -> listOf(CLOCK) + parsed
                else -> parsed
            }
        }
    }
}

// =========================================================================
// PAGE 3: FULL MONOCHROME HYBRID DECK (iOS CONTROL CENTER STYLE)
// =========================================================================
@Composable
fun MonochromeDeckPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    onTriggerDeck: (buttonId: String, confirmed: Boolean, newWindow: Boolean) -> Unit,
    onSelectProfile: (String) -> Unit,
    onSetVolume: (Int) -> Unit = {},
    onToggleMute: () -> Unit = {},
    onToggleMicMute: () -> Unit = {},
    onSetAppVolume: (String, Int) -> Unit = { _, _ -> },
    onToggleAppMute: (String) -> Unit = {},
    onSetMonitorBrightness: (target: String, pct: Int, linkedMode: String) -> Unit = { _, _, _ -> },
    onSwitchDisplayMode: (String) -> Unit = {},
    onSystemToggle: (String) -> Unit = {},
    initialNote: String = "",
    onSaveNote: (String) -> Unit = {},
    onSendClipboardToPc: (String) -> Unit = {},
    onFocusWindow: (Long) -> Unit = {},
    onCloseWindow: (Long) -> Unit = {},
    onToggleAutoContext: (Boolean) -> Unit = {},
    onResumeAutoContext: () -> Unit = {},
    homeThemeMode: String = "dark",
    onOpenSettings: () -> Unit,
) {
    SolenneHybridDeckScreen(
        ui = ui,
        onTriggerDeck = onTriggerDeck,
        onSelectProfile = onSelectProfile,
        onSetVolume = onSetVolume,
        onToggleMute = onToggleMute,
        onToggleMicMute = onToggleMicMute,
        onSetAppVolume = onSetAppVolume,
        onToggleAppMute = onToggleAppMute,
        onSetMonitorBrightness = onSetMonitorBrightness,
        onSwitchDisplayMode = onSwitchDisplayMode,
        onSystemToggle = onSystemToggle,
        initialNote = initialNote,
        onSaveNote = onSaveNote,
        onSendClipboardToPc = onSendClipboardToPc,
        onFocusWindow = onFocusWindow,
        onCloseWindow = onCloseWindow,
        onToggleAutoContext = onToggleAutoContext,
        onResumeAutoContext = onResumeAutoContext,
        onOpenSettings = onOpenSettings,
    )
}

// =========================================================================
// PAGE 4: PC STATS (PURE OBSIDIAN LANDSCAPE TELEMETRY)
// =========================================================================
@Composable
fun PcStatsPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    onRequestTopProcesses: (String) -> Unit = {},
    homeThemeMode: String = "dark",
    onOpenSettings: () -> Unit,
) {
    SolennePcStatsScreen(
        ui = ui,
        onRequestTopProcesses = onRequestTopProcesses,
    )
}

// =========================================================================
// PAGE 5: 3-IN-1 FOCUS / TIMER / STOPWATCH (VERTICAL SWIPE SUITE)
// =========================================================================
@Composable
fun FocusPomodoroPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    onSelectStudyProfile: () -> Unit,
    onPauseMusic: () -> Unit,
    homeThemeMode: String = "dark",
    onOpenSettings: () -> Unit,
) {
    SolenneFocusSuiteScreen(
        onSelectStudyProfile = onSelectStudyProfile,
        onPauseMusic = onPauseMusic,
    )
}

// =========================================================================
// PAGE 6: OPTIONAL QUICK NUMPAD (PURE OBSIDIAN LANDSCAPE KEYPAD)
// =========================================================================
@Composable
fun QuickNumpadPage(
    isLandscape: Boolean,
    ui: SolenneUiState,
    onSendKey: (String) -> Unit,
    hapticsEnabled: Boolean = true,
    homeThemeMode: String = "dark",
    onOpenSettings: () -> Unit,
) {
    SolenneNumpadScreen(
        ui = ui,
        onSendKey = onSendKey,
        hapticsEnabled = hapticsEnabled,
    )
}
