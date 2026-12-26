package com.suci.vocab.ui.adaptive

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class WindowLayoutClass {
    /** Phone portrait (< 600dp) */
    COMPACT,
    /** Small tablet, foldable unfolded, or landscape phone (600dp ..< 840dp) */
    MEDIUM,
    /** Tablet landscape / large screen (>= 840dp) */
    EXPANDED;

    val isTabletLike: Boolean get() = this != COMPACT
}

fun calculateWindowLayoutClass(width: Dp): WindowLayoutClass = when {
    width < 600.dp -> WindowLayoutClass.COMPACT
    width < 840.dp -> WindowLayoutClass.MEDIUM
    else -> WindowLayoutClass.EXPANDED
}

val LocalWindowLayoutClass = staticCompositionLocalOf { WindowLayoutClass.COMPACT }
