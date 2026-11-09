package com.gurnoor.orbit.domain

/** Pure domain enums shared by Room entities and logic. */

enum class Energy { LIGHT, STEADY, FULL }

enum class Feeling { HEAVY, OKAY, GOOD }

enum class TaskSource { MANUAL, DUMP, NOTION, CALENDAR }

enum class TaskStatus { OPEN, DONE }

enum class DumpTag { TODO, IDEA, WORRY, NONE }

/** CALENDAR = it went on the calendar: off Plan candidates, still shown in the dump inbox with its meta. */
enum class Triage { NONE, TOMORROW, TASK, NOTE, CALENDAR }

/** Where a dump item came from (QUICK_CAPTURE_SPEC §4). */
enum class CaptureVia { APP, WIDGET, TILE, SHORTCUT }

enum class NoteTag { IDEA, PROJECT, JOURNAL, NONE }

enum class DropKind { XP, TREAT_DISCOUNT, PAST_NOTE, MOMENT }

enum class NudgeKind { EVENING, FOLLOW_UP, MORNING }
