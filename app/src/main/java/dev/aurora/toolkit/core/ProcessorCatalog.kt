package dev.aurora.toolkit.core

import java.util.Locale

data class ProcessorArtwork(
    val url: String,
    val cropHeight: Float,
    val centerY: Float = 0.5f
)

data class ProcessorInfo(val name: String, val artwork: ProcessorArtwork? = null)

object ProcessorCatalog {
    private const val qualcomm = "https://s7d1.scene7.com/is/image/dmqualcommprod/"
    private const val samsung = "https://image.semiconductor.samsung.com/image/samsung/p6/semiconductor/products/processor/mobile-processor/"
    private const val mediatek = "https://www.mediatek.com/hs-fs/hubfs/Mediatek_Corporate_Assets_June2025/Brand_Logos_Chips_june2025/CHIPS%20IMAGE/DIMENSITY%20PNG/"
    private val catalog = listOf(
        ProcessorInfo("Snapdragon 8 Elite", ProcessorArtwork(qualcomm + "8-elite-social-chip?wid=640", 0.46f, 0.49f)) to
            listOf("sm8750", "snapdragon 8 elite"),
        ProcessorInfo("Snapdragon 8 Gen 3", ProcessorArtwork(qualcomm + "8-gen-3-social-image?wid=640", 0.32f, 0.49f)) to
            listOf("sm8650", "snapdragon 8 gen 3"),
        ProcessorInfo("Snapdragon 8 Gen 2", ProcessorArtwork(qualcomm + "sd-8-gen-2-social?wid=640", 0.46f, 0.5f)) to
            listOf("sm8550", "snapdragon 8 gen 2"),
        ProcessorInfo("Snapdragon 8+ Gen 1") to listOf("sm8475", "snapdragon 8+ gen 1"),
        ProcessorInfo("Snapdragon 8 Gen 1") to listOf("sm8450", "snapdragon 8 gen 1"),
        ProcessorInfo("Exynos 2400", ProcessorArtwork(samsung + "exynos-2400/th-exynos2400-og-image.png", 0.33f, 0.51f)) to
            listOf("s5e9945", "exynos 2400"),
        ProcessorInfo("Exynos 2200") to listOf("s5e9925", "exynos 2200"),
        ProcessorInfo("Dimensity 9400", ProcessorArtwork(mediatek + "Dimensity_9400_EN_Transparent_Front_0924-1.png?width=520", 0.42f)) to
            listOf("dimensity 9400"),
        ProcessorInfo("Dimensity 9300", ProcessorArtwork(mediatek + "Dimensity_9300_EN_Transparent_Front_0823.png?width=520", 0.42f)) to
            listOf("dimensity 9300")
    )

    fun identify(vararg identifiers: String?): ProcessorInfo? {
        val values = identifiers.mapNotNull { it?.trim()?.takeIf(::isReported) }
        for (value in values) {
            val normalized = value.lowercase(Locale.ROOT).removePrefix("qualcomm ").removeSuffix(" for galaxy")
            val match = catalog.firstOrNull { (_, aliases) ->
                aliases.any { alias ->
                    normalized == alias || (alias.startsWith("sm") && normalized.startsWith("$alias-"))
                }
            }
            if (match != null) return match.first
        }
        return values.firstOrNull()?.let { ProcessorInfo(it) }
    }

    private fun isReported(value: String) = value.isNotBlank() && !value.equals("unknown", true)
}
