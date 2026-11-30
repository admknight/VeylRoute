package com.admknight.veylroute

/** Presentation preferences do not alter routing or security policy. */
internal object VeylThemePolicy {
    const val WALLPAPER_PREF = "wallpaper_colors"
    const val MIN_DYNAMIC_API = 31
    fun supportsWallpaper(api: Int): Boolean = api >= MIN_DYNAMIC_API
    fun useWallpaper(api: Int, requested: Boolean): Boolean = requested && supportsWallpaper(api)
    fun dark(appearance: Appearance, systemDark: Boolean): Boolean = when (appearance) {
        Appearance.SYSTEM -> systemDark
        Appearance.DARK -> true
        Appearance.LIGHT -> false
    }

    // VeylRoute's own palette: use paired foreground/background roles, not isolated accent colors.
    data class Brand(
        val primary: Long, val onPrimary: Long, val primaryContainer: Long, val onPrimaryContainer: Long,
        val secondary: Long, val onSecondary: Long, val secondaryContainer: Long, val onSecondaryContainer: Long,
        val tertiary: Long, val onTertiary: Long, val tertiaryContainer: Long, val onTertiaryContainer: Long,
        val background: Long, val onBackground: Long, val surface: Long, val onSurface: Long,
        val surfaceVariant: Long, val onSurfaceVariant: Long, val outline: Long, val outlineVariant: Long,
        val containerLowest: Long, val containerLow: Long, val container: Long, val containerHigh: Long,
        val containerHighest: Long, val surfaceDim: Long, val surfaceBright: Long,
        val inverseSurface: Long, val inverseOnSurface: Long, val inversePrimary: Long
    ) {
        fun textPairs(): List<Pair<Long, Long>> = listOf(
            onPrimary to primary, onPrimaryContainer to primaryContainer,
            onSecondary to secondary, onSecondaryContainer to secondaryContainer,
            onTertiary to tertiary, onTertiaryContainer to tertiaryContainer,
            onBackground to background, onSurface to surface, onSurfaceVariant to surfaceVariant,
            inverseOnSurface to inverseSurface, primary to background, primary to containerHigh,
            onSurfaceVariant to background, onSurfaceVariant to containerLow,
            onSurfaceVariant to containerHigh, onSurface to containerLowest, onSurface to containerLow,
            onSurface to container, onSurface to containerHigh, onSurface to containerHighest
        )
    }
    val light = Brand(
        0xFF006B77, 0xFFFFFFFF, 0xFFB5EFF3, 0xFF002E36,
        0xFF405F6A, 0xFFFFFFFF, 0xFFD4E8F0, 0xFF17333D,
        0xFF47618B, 0xFFFFFFFF, 0xFFD9E3FF, 0xFF1B335C,
        0xFFF4F7FA, 0xFF142539, 0xFFF7FAFC, 0xFF142539,
        0xFFDAE4E9, 0xFF455663, 0xFF657782, 0xFFB8C8D1,
        0xFFFFFFFF, 0xFFEDF3F7, 0xFFE8EFF4, 0xFFE0EAF0,
        0xFFD9E4EB, 0xFFD7E2EA, 0xFFF9FCFE,
        0xFF263544, 0xFFF0F5F8, 0xFF79D8E2
    )
    val dark = Brand(
        0xFF38C7D5, 0xFF00363C, 0xFF13454D, 0xFFB5EFF3,
        0xFFABC8D3, 0xFF1B3741, 0xFF304B57, 0xFFD4E8F0,
        0xFFB2C7F8, 0xFF203960, 0xFF344F78, 0xFFD9E3FF,
        0xFF091625, 0xFFEAF4FA, 0xFF101E2C, 0xFFEAF4FA,
        0xFF334754, 0xFFB4C1CE, 0xFF8497A3, 0xFF405564,
        0xFF071321, 0xFF0E1B2A, 0xFF142539, 0xFF1C3042,
        0xFF253B4E, 0xFF091625, 0xFF2E4355,
        0xFFE3EDF4, 0xFF263544, 0xFF006B77
    )
}

/**
 * Connection-state colours, fixed in both themes (never wallpaper-derived) so the state is
 * recognisable at a glance. Each is paired with a text label; colour is never the only signal.
 * Light values keep at least 4.5:1 contrast on the light background.
 */
internal object StateColors {
    enum class State { UNPROTECTED, CONNECTING, CONNECTED, PROBLEM }
    fun state(phase: Phase): State = when (phase) {
        Phase.IDLE -> State.UNPROTECTED
        Phase.STARTING, Phase.STOPPING -> State.CONNECTING
        Phase.TEST_ROUTING -> State.CONNECTED
        Phase.BLOCKED, Phase.ERROR -> State.PROBLEM
    }
    fun argb(state: State, dark: Boolean): Long = when (state) {
        State.UNPROTECTED -> if (dark) 0xFFFF8A65 else 0xFFC2410C
        State.CONNECTING -> if (dark) 0xFFF4BE4F else 0xFF8A5A00
        State.CONNECTED -> if (dark) 0xFF4ADE94 else 0xFF166534
        State.PROBLEM -> if (dark) 0xFFF87171 else 0xFFB91C1C
    }
}
