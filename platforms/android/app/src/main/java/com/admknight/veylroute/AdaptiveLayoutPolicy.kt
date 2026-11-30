package com.admknight.veylroute

/** Layout uses current usable window dimensions, never device model or physical resolution. */
internal object AdaptiveLayoutPolicy {
    fun useRail(widthDp: Float, heightDp: Float, fontScale: Float): Boolean =
        widthDp >= 600f && heightDp >= (if (fontScale >= 1.5f) 460f else 360f)
    fun splitDashboard(contentWidthDp: Float, fontScale: Float): Boolean =
        contentWidthDp >= 660f && fontScale <= 1.3f
    fun contentMaxWidth(wideDashboard: Boolean): Float = if (wideDashboard) 1000f else 680f
    fun pagePadding(widthDp: Float): Float = when { widthDp < 360f -> 12f; widthDp >= 840f -> 24f; else -> 18f }
    fun listHeight(heightDp: Float): Float = (heightDp * .46f).coerceIn(140f, 420f)
    fun powerSize(widthDp: Float, heightDp: Float): Float = minOf(widthDp * .40f, heightDp * .36f).coerceIn(88f, 148f)
}
