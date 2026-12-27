package com.focusos.app.data

import java.time.LocalDate

object Exams {
    fun all(s: Settings): List<Exam> = listOf(
        Exam(Subject.ENGLISH, ExamKind.PB2, LocalDate.of(2027, 1, 2)),
        Exam(Subject.SCIENCE, ExamKind.PB2, LocalDate.of(2027, 1, 4)),
        Exam(Subject.HINDI, ExamKind.PB2, LocalDate.of(2027, 1, 6)),
        Exam(Subject.SS, ExamKind.PB2, LocalDate.of(2027, 1, 8)),
        Exam(Subject.MATHS, ExamKind.PB2, LocalDate.of(2027, 1, 11)),
        Exam(Subject.IT, ExamKind.PB2, LocalDate.of(2027, 1, 13)),
        Exam(Subject.MATHS, ExamKind.BOARD, LocalDate.of(2027, 2, 17)),
        Exam(Subject.SCIENCE, ExamKind.BOARD, s.scienceBoardDate),
        Exam(Subject.IT, ExamKind.BOARD, LocalDate.of(2027, 2, 24)),
        Exam(Subject.ENGLISH, ExamKind.BOARD, LocalDate.of(2027, 2, 26)),
        Exam(Subject.HINDI, ExamKind.BOARD, LocalDate.of(2027, 3, 3)),
        Exam(Subject.SS, ExamKind.BOARD, LocalDate.of(2027, 3, 8)),
    ).sortedBy { it.date }

    fun upcoming(s: Settings, from: LocalDate) = all(s).filter { !it.date.isBefore(from) }
    fun next(s: Settings, from: LocalDate) = upcoming(s, from).firstOrNull()
    fun nextFor(s: Settings, subject: Subject, from: LocalDate) = upcoming(s, from).firstOrNull { it.subject == subject }
    fun boards(s: Settings) = all(s).filter { it.kind == ExamKind.BOARD }
    fun onDate(s: Settings, d: LocalDate) = all(s).firstOrNull { it.date == d }
}
