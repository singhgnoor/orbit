package com.gurnoor.orbit.ui

import com.gurnoor.orbit.data.AppContainer
import com.gurnoor.orbit.data.NoteEntity
import com.gurnoor.orbit.ui.screens.dump.DumpUi
import com.gurnoor.orbit.ui.screens.dump.dumpUi
import com.gurnoor.orbit.ui.screens.log.LogUi
import com.gurnoor.orbit.ui.screens.log.logUi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate

/**
 * What the Log, Dump and Notes pages show, read once shortly after Orbit opens. A page then has its
 * content in its very first frame, instead of appearing empty and filling in halfway through the
 * change of page. Only a head start: each page still follows the database from the moment it opens,
 * and each value is handed out once, so an old one never comes back.
 */
object WarmPages {
    private var log: LogUi? = null
    private var dump: DumpUi? = null
    private var notes: List<NoteEntity>? = null

    @Synchronized fun takeLog(today: LocalDate): LogUi? = log?.takeIf { it.today == today }.also { log = null }
    @Synchronized fun takeDump(today: LocalDate): DumpUi? = dump?.takeIf { it.today == today }.also { dump = null }
    @Synchronized fun takeNotes(): List<NoteEntity>? = notes.also { notes = null }

    suspend fun load(c: AppContainer) {
        val today = c.clock.today()
        val l = logUi(c, today, flowOf(null)).first()
        val d = dumpUi(c).first()
        val n = c.notes.all.first()
        synchronized(this) { log = l; dump = d; notes = n }
    }
}
