package pl.modpady.app.domain.model

import pl.modpady.app.i18n.AppStringsRepository

/**
 * Canonical Warsaw 19115 waste fractions with accessible Light Mode surfaces,
 * geometric indicator colors, and JSON-localized labels (`assets/i18n/<lang>.json`).
 */
enum class WasteFraction(
    val code: String,
    val indicatorHex: Long,
    val tagBgHex: Long,
    val tagTextHex: Long,
    val sortRank: Int,
) {
    ZM(
        code = "ZM",
        indicatorHex = 0xFF5A6270,
        tagBgHex = 0xFFF2F2F5,
        tagTextHex = 0xFF343B46,
        sortRank = 0,
    ),
    MT(
        code = "MT",
        indicatorHex = 0xFFE0A200,
        tagBgHex = 0xFFFFF8DC,
        tagTextHex = 0xFF4D3600,
        sortRank = 1,
    ),
    OP(
        code = "OP",
        indicatorHex = 0xFF007AFF,
        tagBgHex = 0xFFEBF4FF,
        tagTextHex = 0xFF0A3A7A,
        sortRank = 2,
    ),
    OS(
        code = "OS",
        indicatorHex = 0xFF1E8E3E,
        tagBgHex = 0xFFEAF7EE,
        tagTextHex = 0xFF0F4A20,
        sortRank = 3,
    ),
    BK(
        code = "BK",
        indicatorHex = 0xFF8C5629,
        tagBgHex = 0xFFF6EFE8,
        tagTextHex = 0xFF44260D,
        sortRank = 4,
    ),
    OZ(
        code = "OZ",
        indicatorHex = 0xFF4D9421,
        tagBgHex = 0xFFF0F8E8,
        tagTextHex = 0xFF274A0F,
        sortRank = 5,
    ),
    WG(
        code = "WG",
        indicatorHex = 0xFF7B3FE4,
        tagBgHex = 0xFFF4EEFE,
        tagTextHex = 0xFF391873,
        sortRank = 6,
    ),
    BG(
        code = "BG",
        indicatorHex = 0xFFD45218,
        tagBgHex = 0xFFFDF1EA,
        tagTextHex = 0xFF4F1D07,
        sortRank = 7,
    );

    val displayName: String
        get() = AppStringsRepository.current.fractions.entryFor(this).displayName

    val shortName: String
        get() = AppStringsRepository.current.fractions.entryFor(this).shortName

    val officialName: String
        get() = AppStringsRepository.current.fractions.entryFor(this).officialName

    companion object {
        fun fromCode(code: String): WasteFraction? =
            entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) }

        fun fromLegendLabel(label: String): WasteFraction? {
            val low = label.trim().lowercase()
            return when {
                low.contains("restaurac") || low.contains("gastr") -> BG
                low.contains("papier") || low.contains("tektur") -> OP
                low.contains("zmieszan") || low.contains("niesegreg") -> ZM
                low.contains("metal") || low.contains("tworzyw") || low.contains("opakowaniow") -> MT
                low.contains("szk") -> OS
                low.contains("wielkogab") || low.contains("gabaryt") -> WG
                low.contains("zielon") -> OZ
                low == "bio" || low.contains("kuchenne") || low.contains("biodegrad") -> BK
                else -> null
            }
        }
    }
}
