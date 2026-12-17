package pl.modpady.app.domain.model

import pl.modpady.app.i18n.AppStringsRepository

/**
 * Concise, practical municipal segregation rules backed by `assets/i18n/<lang>.json`.
 */
data class FractionSegregationInfo(
    val fraction: WasteFraction,
    val containerLabel: String,
    val putIn: List<String>,
    val doNotPutIn: List<String>,
)

object FractionSegregationGuide {

    fun forFraction(fraction: WasteFraction): FractionSegregationInfo {
        val entry = AppStringsRepository.current.fractions.entryFor(fraction)
        return FractionSegregationInfo(
            fraction = fraction,
            containerLabel = entry.containerLabel,
            putIn = entry.putIn,
            doNotPutIn = entry.doNotPutIn,
        )
    }
}
