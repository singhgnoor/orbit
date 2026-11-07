package com.gurnoor.orbit.domain

/** Energy decides how many slots tomorrow gets. Light days still count as good days. */
object PlanSizing {

    data class Size(val required: Int, val optional: Int) {
        val total: Int get() = required + optional
    }

    fun sizeFor(energy: Energy): Size = when (energy) {
        Energy.LIGHT -> Size(required = 1, optional = 0)
        Energy.STEADY -> Size(required = 2, optional = 1)
        Energy.FULL -> Size(required = 3, optional = 0)
    }

    /** True when slot index (0-based) is an optional one for this energy. */
    fun isOptional(energy: Energy, index: Int): Boolean {
        val s = sizeFor(energy)
        return index >= s.required && index < s.total
    }
}
