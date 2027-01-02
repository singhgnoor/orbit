package com.gurnoor.orbit.domain

/** Pure domain enums shared by Room entities and logic. */

enum class Energy { LIGHT, STEADY, FULL }

enum class Feeling { HEAVY, OKAY, GOOD }

enum class TaskSource { MANUAL, DUMP, NOTION, CALENDAR }

/** LET_GO (Orbit 3): off every list, kept in history. Never deleted. */
enum class TaskStatus { OPEN, DONE, LET_GO }

/** Orbit 3 · Part A: every task is Quick, Medium or Deep, and looks it. */
enum class TaskSize(val defaultMinutes: Int) { QUICK(5), MEDIUM(30), DEEP(90) }

enum class DumpTag { TODO, IDEA, WORRY, NONE }

/**
 * CALENDAR = it went on the calendar: off Plan candidates, still shown in the dump inbox with its meta.
 * COMMITMENT, DECISION (3.1) = the gate or the decision form was saved from it.
 */
/** WEEK: a task for "sometime this week" (ORBIT_4_SPEC §6). */
enum class Triage { NONE, TOMORROW, TASK, NOTE, CALENDAR, COMMITMENT, DECISION, WEEK }

/** Where a dump item came from (QUICK_CAPTURE_SPEC §4). */
enum class CaptureVia { APP, WIDGET, TILE, SHORTCUT }

enum class NoteTag { IDEA, PROJECT, JOURNAL, NONE }

enum class DropKind { XP, TREAT_DISCOUNT, PAST_NOTE, MOMENT }

enum class NudgeKind { EVENING, FOLLOW_UP, MORNING }
