package com.gurnoor.orbit.ui

/** One calm line at the bottom with Undo (to-do ticked off, "Already done", "Let it go"). */
data class UndoLine(val message: Int, val arg: Int? = null, val undo: suspend () -> Unit)
