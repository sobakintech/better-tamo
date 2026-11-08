package lt.bettertamo.data

import org.junit.Assert.*
import org.junit.Test

class GradesTest {
    @Test fun `average stays absent for no numeric marks`() {
        assertNull(gradeAverage(emptyList()))
        assertNull(gradeAverage(DemoGrades.grades.filter { it.value == null }.mapNotNull { it.value }))
    }

    @Test fun `hypothetical grades affect only the projected average`() {
        val actual = listOf(6, 7)
        assertEquals(6.5, gradeAverage(actual)!!, 0.0001)
        assertEquals(23.0 / 3, gradeAverage(actual + 10)!!, 0.0001)
        assertEquals(6.5, gradeAverage(actual)!!, 0.0001)
        assertEquals(1.0, gradeAverage(listOf(1))!!, 0.0001)
        assertEquals(10.0, gradeAverage(listOf(10, 10))!!, 0.0001)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero is not a grade`() { gradeAverage(listOf(0)) }

    @Test(expected = IllegalArgumentException::class)
    fun `grade cannot exceed ten`() { gradeAverage(listOf(11)) }

    @Test fun `group identity follows rules rather than equal display names`() {
        val biology = DemoData.lessons.first { it.id == "1-2" }
        val chemistry = DemoData.lessons.first { it.id == "2-2" }
        val sameNames = DemoData.initialState.rules.map { it.copy(name = "Tas pats") }
        assertNotEquals(subjectGroup(biology, sameNames), subjectGroup(chemistry, sameNames))
        assertEquals(subjectGroup(biology, DemoData.initialState.rules), subjectGroup(biology, sameNames))
        assertEquals(subjectGroup(biology, emptyList()), subjectGroup(chemistry, emptyList()))
    }

    @Test fun `each grade belongs to exactly one group including same teacher splits`() {
        val rules = DemoData.initialState.rules
        val groups = DemoData.lessons.groupBy { subjectGroup(it, rules) }
        val gradesByGroup = groups.mapValues { (_, lessons) -> DemoGrades.grades.filter { grade -> lessons.any { it.id == grade.lessonId } } }
        assertEquals(DemoGrades.grades.size, gradesByGroup.values.flatten().distinctBy { it.id }.size)
        assertEquals(DemoGrades.grades.size, gradesByGroup.values.sumOf { it.size })
        assertTrue(gradesByGroup.getValue("rule:demo-grammar").all { it.lessonId in setOf("1-3", "3-3", "4-3") })
        assertTrue(gradesByGroup.getValue("rule:demo-literature").all { it.lessonId in setOf("2-1", "5-6") })
    }

    private val tuesday = java.time.LocalDate.of(2025, 10, 7)
    private fun lesson(id: String, date: java.time.LocalDate, slot: Int, teacher: String = "Ona Mokytoja") =
        Lesson(id, "phy", "Fizika", teacher, teacher, date.dayOfWeek.value, slot, "", date = date)
    private fun record(id: String, date: java.time.LocalDate, slot: Int, teacher: String = "Ona Mokytoja") =
        LessonRecord(id, date, "Fizika", teacher, "", "", "", null, slot)

    @Test fun `grade entries take the name of the lesson they were given in`() {
        val lessons = listOf(lesson("a", tuesday, 3), lesson("b", tuesday.plusDays(2), 5))
        val rules = listOf(LessonRule("r", "phy", "Astronomija", MatchMode.SLOTS, setOf("2:3")))
        val entries = listOf(
            DiaryEntry("g1", "Fizika", tuesday, "9", "Kontrolinis"),
            DiaryEntry("g2", "Fizika", tuesday.plusDays(2), "7", ""),
            DiaryEntry("f:b:0", "Fizika", tuesday, "+", "", DiaryKind.FORMATIVE),
            DiaryEntry("g4", "Chemija", tuesday, "10", ""),
        )
        assertEquals(mapOf("g1" to "Astronomija", "g2" to "Fizika", "f:b:0" to "Fizika"), entryLessonNames(entries, lessons, emptyList(), rules))
        assertTrue(entryLessonNames(entries, lessons, emptyList(), emptyList()).isEmpty())
        assertFalse("g1" in entryLessonNames(entries, lessons + lesson("d", tuesday, 6), emptyList(), rules))
    }

    @Test fun `unloaded weeks use the lesson history and never guess`() {
        val lessons = listOf(lesson("a", tuesday, 3))
        val later = tuesday.plusDays(14)
        val slotRule = listOf(LessonRule("r", "phy", "Astronomija", MatchMode.SLOTS, setOf("2:3")))
        val entries = listOf(DiaryEntry("g1", "Fizika", later, "8", ""), DiaryEntry("g2", "Fizika", later.plusDays(1), "6", ""))
        assertEquals(mapOf("g1" to "Astronomija"), entryLessonNames(entries, lessons, listOf(record("x", later, 3)), slotRule))
        assertEquals(mapOf("g1" to "Fizika"), entryLessonNames(entries, lessons, listOf(record("x", later, 5)), slotRule))
        assertTrue(entryLessonNames(entries, lessons, listOf(record("x", later, 0)), slotRule).isEmpty())
        assertTrue(entryLessonNames(entries, lessons, emptyList(), slotRule).isEmpty())
    }

    @Test fun `upcoming tests take the name of the lesson they are held in`() {
        val rules = listOf(LessonRule("r", "phy", "Astronomija", MatchMode.SLOTS, setOf("2:3")))
        val lessons = listOf(lesson("a", tuesday, 3).copy(label = "Kontrolinis darbas"), lesson("b", tuesday, 5), lesson("c", tuesday.plusDays(1), 2), lesson("d", tuesday.plusDays(1), 4))
        val events = listOf(
            UpcomingEvent("t1", tuesday, null, "", "Kontrolinis darbas: Fizika", ""),
            UpcomingEvent("t2", tuesday.plusDays(1), null, "", "Kontrolinis darbas: Fizika", ""),
            UpcomingEvent("t3", tuesday.plusDays(14), null, "", "Kontrolinis darbas: Fizika", ""),
        )
        assertEquals(mapOf("t1" to "Astronomija"), upcomingLessonNames(events, "Fizika", lessons, emptyList(), rules))
        assertEquals(mapOf("t1" to "Astronomija", "t3" to "Astronomija"), upcomingLessonNames(events, "Fizika", lessons, listOf(record("x", tuesday.plusDays(14), 3)), rules))
    }

    @Test fun `teacher renames split one subject by who taught the lesson`() {
        val lessons = listOf(lesson("a", tuesday, 3, "Ona Mokytoja"), lesson("b", tuesday.plusDays(1), 2, "Rūta Kita"))
        val rules = listOf(LessonRule("r", "phy", "Biologija", MatchMode.TEACHER, teacherId = "Ona Mokytoja"))
        val later = tuesday.plusDays(14)
        val entries = listOf(DiaryEntry("g1", "Fizika", later, "8", ""), DiaryEntry("g2", "Fizika", later.plusDays(1), "6", ""), DiaryEntry("g3", "Fizika", later.plusDays(2), "5", ""))
        val records = listOf(record("x", later, 3, "Mokytoja Ona"), record("y", later.plusDays(1), 2, "Rūta Kita"), record("z", later.plusDays(2), 4, "Nauja Mokytoja"))
        assertEquals(mapOf("g1" to "Biologija", "g2" to "Fizika"), entryLessonNames(entries, lessons, records, rules))
    }

    @Test fun `a mark opens the lesson that carries it`() {
        val first = lesson("a", tuesday, 1).copy(assessment = "4")
        val second = lesson("b", tuesday, 2).copy(assessment = "n")
        val lessons = listOf(first, second, lesson("c", tuesday.plusDays(1), 1))
        assertEquals(first, entryLesson(DiaryEntry("g:0", "Fizika", tuesday, "4", ""), lessons))
        assertEquals(second, entryLesson(DiaryEntry("a:0", "fizika ", tuesday, "N", "", DiaryKind.ATTENDANCE), lessons))
        val both = first.copy(assessment = "9 · įsk.")
        assertEquals(both, entryLesson(DiaryEntry("g:1", "Fizika", tuesday, "įsk.", ""), listOf(both, second)))
    }

    @Test fun `a mark falls back to the only lesson of that subject that day`() {
        val only = lesson("a", tuesday, 1)
        assertEquals(only, entryLesson(DiaryEntry("g:0", "Fizika", tuesday, "9", ""), listOf(only)))
        assertNull(entryLesson(DiaryEntry("g:0", "Chemija", tuesday, "9", ""), listOf(only)))
        assertNull(entryLesson(DiaryEntry("g:0", "Fizika", tuesday.plusDays(7), "9", ""), listOf(only)))
    }

    @Test fun `a mark never guesses between lessons`() {
        val first = lesson("a", tuesday, 1).copy(assessment = "nl")
        val second = lesson("b", tuesday, 2).copy(assessment = "nl")
        assertNull(entryLesson(DiaryEntry("a:0", "Fizika", tuesday, "nl", "", DiaryKind.ATTENDANCE), listOf(first, second)))
        assertNull(entryLesson(DiaryEntry("g:0", "Fizika", tuesday, "9", ""), listOf(first, second)))
    }

    @Test fun `a formative follows its lesson id before the date`() {
        fun formative(value: String) = LessonDetail("Kaupiamasis", "", key = "formative", badge = value)
        val linked = lesson("a", tuesday, 1)
        val other = lesson("b", tuesday.plusDays(2), 2)
        assertEquals(linked, entryLesson(DiaryEntry("f:a:0", "Fizika", tuesday.plusDays(2), "+", "", DiaryKind.FORMATIVE), listOf(linked, other)))
        val first = lesson("c", tuesday, 3).copy(details = listOf(formative("+")))
        val second = lesson("d", tuesday, 4).copy(details = listOf(formative("-")))
        assertEquals(second, entryLesson(DiaryEntry("f:gone:0", "Fizika", tuesday, "-", "", DiaryKind.FORMATIVE), listOf(first, second)))
    }

    @Test fun `attendance TAMO already details is not repeated on the sheet`() {
        fun titles(lesson: Lesson) = lt.bettertamo.ui.lessonEntries(lesson, emptyList()).filter { it.key == "attendance" }.map { it.title }
        val detailed = lesson("a", tuesday, 1).copy(assessment = "nl", details = listOf(LessonDetail("Lankomumas", "Pateisinta (dėl ligos)", key = "attendance", badge = "nl")))
        assertEquals(listOf("Lankomumas"), titles(detailed))
        assertEquals(listOf("Praleista dėl ligos"), titles(detailed.copy(details = emptyList())))
    }

    @Test fun `only marks given in a known lesson open from the feed`() {
        val grade = SchoolNotice("1", tuesday.plusDays(3), "Fizika", "", kind = NoticeKind.GRADE, value = "9", lessonDate = tuesday)
        assertEquals(DiaryEntry("1", "Fizika", tuesday, "9", "", DiaryKind.GRADE), grade.diaryEntry())
        assertNull(grade.copy(lessonDate = null).diaryEntry())
        assertNull(grade.copy(kind = NoticeKind.HOMEWORK).diaryEntry())
    }

    @Test fun `split averages count only linked grades`() {
        val entries = listOf(
            DiaryEntry("g1", "Fizika", tuesday, "9", ""), DiaryEntry("g2", "Fizika", tuesday, "7", ""),
            DiaryEntry("g3", "Fizika", tuesday, "4", ""), DiaryEntry("g4", "Fizika", tuesday, "10", ""),
            DiaryEntry("a1", "Fizika", tuesday, "n", "", DiaryKind.ATTENDANCE),
        )
        val split = lessonSplit("Fizika", entries, mapOf("g1" to "Astronomija", "g2" to "Astronomija", "g3" to "Fizika", "a1" to "Astronomija"))!!
        assertEquals(listOf(LessonAverage("Astronomija", 8.0, 2), LessonAverage("Fizika", 4.0, 1)), split.averages)
        assertEquals(1, split.unlinked)
        assertNull(lessonSplit("Fizika", entries.take(3), mapOf("g1" to "Fizika", "g2" to "Fizika", "g3" to "Fizika")))
        assertNull(lessonSplit("Fizika", entries.take(2), mapOf("g1" to "Astronomija", "g2" to "Astronomija")))
        assertNotNull(lessonSplit("Fizika", entries.take(3), mapOf("g1" to "Astronomija", "g2" to "Astronomija")))
    }
}
