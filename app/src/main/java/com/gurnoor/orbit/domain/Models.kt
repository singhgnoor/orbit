package com.gurnoor.orbit.domain

/** Pure domain enums shared by Room entities and logic. */

enum class Energy { LIGHT, STEADY, FULL }

enum class Feeling { HEAVY, OKAY, GOOD }

enum class TaskSource { MANUAL, DUMP, NOTION, CALENDAR }

enum class TaskStatus { OPEN, DONE }

enum class DumpTag { TODO, IDEA, WORRY, NONE }

enum class Triage { NONE, TOMORROW, TASK, NOTE }

enum class NoteTag { IDEA, PROJECT, JOURNAL, NONE }

enum class DropKind { XP, TREAT_DISCOUNT, PAST_NOTE, MOMENT }

enum class NudgeKind { EVENING, FOLLOW_UP, MORNING }
