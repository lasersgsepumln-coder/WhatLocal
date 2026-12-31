package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Default Electric Violet Brand Palette
val ElectricViolet = Color(0xFF8B5CF6)
val ElectricVioletLight = Color(0xFFA78BFA)
val ElectricVioletDark = Color(0xFF6D28D9)
val VioletContainerDark = Color(0xFF2B214A)
val VioletContainerLight = Color(0xFFEDE9FE)

// Secondary Local-Signal Accent
val SignalCyan = Color(0xFF22D3EE)
val SignalEmerald = Color(0xFF34D399)
val SignalRose = Color(0xFFF43F5E)
val SignalAmber = Color(0xFFF59E0B)

// Dark Surfaces (Obsidian Charcoal-Purple — Default Theme)
val DarkBackground = Color(0xFF0C0A12)
val DarkSurface = Color(0xFF13101C)
val DarkSurfaceLow = Color(0xFF181424)
val DarkSurfaceContainer = Color(0xFF1F1A2E)
val DarkSurfaceHigh = Color(0xFF28223A)
val DarkSurfaceHighest = Color(0xFF332B4A)
val DarkOutline = Color(0xFF3F365A)
val DarkOutlineVariant = Color(0xFF2A233D)
val DarkOnSurface = Color(0xFFF3F0FA)
val DarkOnSurfaceMuted = Color(0xFFA99EC2)

// Light Surfaces
val LightBackground = Color(0xFFF7F5FC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceLow = Color(0xFFF2EFFA)
val LightSurfaceContainer = Color(0xFFECE7F7)
val LightSurfaceHigh = Color(0xFFE3DCF2)
val LightSurfaceHighest = Color(0xFFD8CFE9)
val LightOutline = Color(0xFFC2B7D9)
val LightOutlineVariant = Color(0xFFE0D9EE)
val LightOnSurface = Color(0xFF191526)
val LightOnSurfaceMuted = Color(0xFF615875)

// Status Colors
val StatusOnline = Color(0xFF34D399)
val StatusOffline = Color(0xFF7D7491)
val StatusWarning = Color(0xFFF59E0B)
val StatusDanger = Color(0xFFF43F5E)
val StatusInfo = Color(0xFF38BDF8)

enum class AccentOption(
    val id: String,
    val label: String,
    val primaryDark: Color,
    val primaryLight: Color,
    val containerDark: Color,
    val containerLight: Color
) {
    VIOLET(
        id = "violet",
        label = "Morado eléctrico",
        primaryDark = Color(0xFF9B72FF),
        primaryLight = Color(0xFF6D28D9),
        containerDark = Color(0xFF2D2152),
        containerLight = Color(0xFFEDE9FE)
    ),
    CYAN(
        id = "cyan",
        label = "Cian señal",
        primaryDark = Color(0xFF22D3EE),
        primaryLight = Color(0xFF0E7490),
        containerDark = Color(0xFF123442),
        containerLight = Color(0xFFCFFAFE)
    ),
    EMERALD(
        id = "emerald",
        label = "Esmeralda",
        primaryDark = Color(0xFF34D399),
        primaryLight = Color(0xFF047857),
        containerDark = Color(0xFF12352C),
        containerLight = Color(0xFFD1FAE5)
    ),
    ROSE(
        id = "rose",
        label = "Magenta",
        primaryDark = Color(0xFFFB7185),
        primaryLight = Color(0xFFBE123C),
        containerDark = Color(0xFF3D1926),
        containerLight = Color(0xFFFFE4E6)
    ),
    AMBER(
        id = "amber",
        label = "Ámbar",
        primaryDark = Color(0xFFFBBF24),
        primaryLight = Color(0xFFB45309),
        containerDark = Color(0xFF3B2B12),
        containerLight = Color(0xFFFEF3C7)
    );

    companion object {
        fun fromId(id: String): AccentOption = entries.firstOrNull { it.id == id } ?: VIOLET
    }
}
