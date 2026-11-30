package lt.bettertamo.data

import org.junit.Assert.*
import org.junit.Test

class PersonalizationTest {
    private val rule = LessonRule("r1", "phy", "Astronomija", MatchMode.SLOTS, setOf("2:3"))
    private val event = CustomEvent("e1", "Būrelis", setOf(3), "15:10", "15:55")

    @Test fun `nothing to migrate without personalization`() {
        assertNull(mergePlanners(listOf(PlannerState(), PlannerState(theme = "dark"))))
    }

    @Test fun `the fullest saved copy wins and others only add what's missing`() {
        val full = PlannerState(listOf(rule, rule.copy(id = "r2", slots = setOf("4:1"))), listOf(event), "dark")
        val small = PlannerState(listOf(rule.copy(id = "r3"), rule.copy(id = "r4", slots = setOf("5:2"))), emptyList(), "light")
        val other = PlannerState(events = listOf(event.copy(title = "Senas"), event.copy(id = "e2")))
        val merged = mergePlanners(listOf(small, other, full))!!
        assertEquals(listOf("r1", "r2", "r4"), merged.rules.map { it.id })
        assertEquals(listOf("e1", "e2"), merged.events.map { it.id })
        assertEquals("Būrelis", merged.events.first().title)
        assertEquals("dark", merged.theme)
    }
}
