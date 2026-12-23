package lat.pam.muslimculture.domain.udzur

data class UdzurHistory(
    val isActive: Boolean = false,
    val activeSinceMillis: Long? = null,
    val periods: List<UdzurPeriod> = emptyList(),
    val hasUnknownHistory: Boolean = false
)