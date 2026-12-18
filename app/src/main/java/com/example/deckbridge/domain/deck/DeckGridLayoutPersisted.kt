package com.example.deckbridge.domain.deck

/** Touch grid. The physical deck addresses the first nine slots in reading order. */
data class DeckGridLayoutPersisted(
    val buttons: List<DeckGridButtonPersisted>,
    /** Optional user-defined label for this page (e.g. "Gaming", "Editing"). Null = unnamed. */
    val name: String? = null,
    val columns: Int = 3,
    val rows: Int = 3,
) {
    init {
        require(columns in 1..MAX_SIDE && rows in 1..MAX_SIDE && buttons.size == columns * rows)
    }

    fun sortedButtons(): List<DeckGridButtonPersisted> = buttons.sortedBy { it.sortIndex }

    companion object {
        const val GRID_SLOT_COUNT: Int = 9
        const val MAX_SIDE = 6
    }
}

/**
 * Versioned wrapper for DataStore JSON: grid + three knobs, each with CCW / CW / press actions.
 */
data class DeckPersistedSurface(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val grid: DeckGridLayoutPersisted,
    val knobs: DeckKnobsLayoutPersisted,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION: Int = 2
    }
}
