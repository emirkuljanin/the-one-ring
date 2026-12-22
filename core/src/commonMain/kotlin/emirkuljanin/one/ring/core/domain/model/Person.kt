package emirkuljanin.one.ring.core.domain.model

/** What resting calories depend on, next to age and weight. */
enum class Sex {
    Female,
    Male,

    /** The average of the two formulas. */
    Unspecified,
}

/** Who a day's calories are for. Personal, so it never prints its values. */
data class Person(
    val sex: Sex,
    val ageYears: Int,
    val weightKg: Double,
) {
    override fun toString(): String = "Person(redacted)"
}
