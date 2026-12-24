package com.example.tracemap.presentation.map.renderer

/**
 * 高级现代地图配色方案（白昼 / 暗黑双套独立设计）。
 * 参考百度/高德热力图符号系统：未访问采用优雅素雅底色，已访问使用温暖翡翠-琥珀-珊瑚-朱砂渐变色带，
 * 选中高亮采用柔和双层描边 + 半透明微光，彻底告别刺眼荧光黄。
 */
data class MapPalette(
    val isDark: Boolean,
    val ocean: Int,
    val unvisitedFill: Int,
    val borderColor: Int,
    val provinceOverlayColor: Int,
    val landShadowColor: Int,
    val tierColors: IntArray, // length 6: [0]=unvisited, [1..5]=ramp
    val selectionFillOverlay: Int,
    val selectionGlowColor: Int,
    val selectionStrokeColor: Int,
    val labelTextColor: Int,
    val labelHaloColor: Int,
    val visitedLabelTextColor: Int,
    val visitedLabelHaloColor: Int
) {
    fun fillForTier(tier: Int): Int {
        return tierColors[tier.coerceIn(0, tierColors.lastIndex)]
    }

    companion object {
        val Light = MapPalette(
            isDark = false,
            ocean = 0xFFEAF1F6.toInt(),           // 柔和瓷蓝海面
            unvisitedFill = 0xFFF7F8FA.toInt(),   // 温润宣纸白陆地
            borderColor = 0xFFCFD8E3.toInt(),     // 细腻灰蓝内边界
            provinceOverlayColor = 0xFF64748B.toInt(), // 清晰石板灰省界
            landShadowColor = 0x181E293B,         // 柔和陆地浮雕阴影
            tierColors = intArrayOf(
                0xFFF7F8FA.toInt(), // 0: 未访问
                0xFFD4EFE3.toInt(), // 1: 浅玉绿（初访/低覆盖）
                0xFF7FD1AE.toInt(), // 2: 清新青玉
                0xFFF9B872.toInt(), // 3: 暖杏琥珀
                0xFFF27D52.toInt(), // 4: 活力珊瑚橙
                0xFFD94330.toInt()  // 5: 典雅朱砂红（高频/高探索）
            ),
            selectionFillOverlay = 0x1F0D8A6A,    // 极轻翡翠光晕叠层
            selectionGlowColor = 0x55FFFFFF,      // 白色外柔光
            selectionStrokeColor = 0xFF0D6E59.toInt(), // 高级深翡翠描边
            labelTextColor = 0xFF334155.toInt(),
            labelHaloColor = 0xE6FFFFFF.toInt(),
            visitedLabelTextColor = 0xFF0F172A.toInt(),
            visitedLabelHaloColor = 0xF0FFFFFF.toInt()
        )

        val Dark = MapPalette(
            isDark = true,
            ocean = 0xFF0B1220.toInt(),           // 深邃夜空海面
            unvisitedFill = 0xFF1A2436.toInt(),   // 静谧暮蓝陆地
            borderColor = 0xFF2B3A52.toInt(),     // 低干扰暗蓝内界
            provinceOverlayColor = 0xFF64748B.toInt(), // 明朗冷灰省界
            landShadowColor = 0x40000000,         // 深层轮廓阴影
            tierColors = intArrayOf(
                0xFF1A2436.toInt(), // 0: 未访问
                0xFF1D4D4A.toInt(), // 1: 深海松绿
                0xFF237A67.toInt(), // 2: 玉青
                0xFFC98A2E.toInt(), // 3: 鎏金琥珀
                0xFFE06C3E.toInt(), // 4: 暮光珊瑚
                0xFFEF4E3D.toInt()  // 5: 绯红热度
            ),
            selectionFillOverlay = 0x2634D399,    // 柔和青玉微光
            selectionGlowColor = 0x660B1220,      // 深色底衬对比边
            selectionStrokeColor = 0xFF34D399.toInt(), // 明澈翡翠亮边
            labelTextColor = 0xFFCBD5E1.toInt(),
            labelHaloColor = 0xCC0B1220.toInt(),
            visitedLabelTextColor = 0xFFFFFFFF.toInt(),
            visitedLabelHaloColor = 0xE00B1220.toInt()
        )

        fun forDark(isDark: Boolean): MapPalette = if (isDark) Dark else Light
    }
}
