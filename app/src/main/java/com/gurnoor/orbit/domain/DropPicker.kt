package com.gurnoor.orbit.domain

import java.time.LocalDate
import kotlin.random.Random

/**
 * "A little something": a weighted random reward, seeded by date so reopening the app
 * on the same day can't re-roll it.
 *   50% XP (+20…+60, in steps of 5) · 20% a treat 25% cheaper this week ·
 *   20% a note from past you (falls back to XP) · 10% just this moment.
 */
object DropPicker {

    data class Drop(val kind: DropKind, val xp: Int = 0, val treatId: Long? = null, val noteText: String? = null, val noteDate: LocalDate? = null)

    data class PastNote(val text: String, val writtenOn: LocalDate)

    fun pick(date: LocalDate, treatIds: List<Long>, pastNotes: List<PastNote>): Drop {
        val rnd = Random(date.toEpochDay() * 31 + 7)
        val roll = rnd.nextInt(100)
        val xp = 20 + rnd.nextInt(9) * 5 // 20..60
        return when {
            roll < 50 -> Drop(DropKind.XP, xp = xp)
            roll < 70 -> if (treatIds.isNotEmpty()) {
                Drop(DropKind.TREAT_DISCOUNT, treatId = treatIds[rnd.nextInt(treatIds.size)])
            } else {
                Drop(DropKind.XP, xp = xp)
            }
            roll < 90 -> {
                val eligible = pastNotes.filter { !it.writtenOn.isAfter(date.minusDays(7)) }
                if (eligible.isNotEmpty()) {
                    val n = eligible[rnd.nextInt(eligible.size)]
                    Drop(DropKind.PAST_NOTE, noteText = n.text, noteDate = n.writtenOn)
                } else {
                    Drop(DropKind.XP, xp = xp)
                }
            }
            else -> Drop(DropKind.MOMENT)
        }
    }

    const val TREAT_DISCOUNT_PERCENT = 25

    fun discounted(cost: Int): Int = cost - cost * TREAT_DISCOUNT_PERCENT / 100
}
