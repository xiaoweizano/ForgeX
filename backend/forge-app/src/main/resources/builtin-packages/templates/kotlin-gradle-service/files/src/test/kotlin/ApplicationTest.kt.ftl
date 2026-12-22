package ${project.packageName}

import kotlin.test.Test
import kotlin.test.assertEquals

class ApplicationTest {

    @Test
    fun greetsAName() {
        assertEquals("Hello, ForgeX", greet("  ForgeX  "))
    }

    @Test
    fun fallsBackToStrangerForBlankNames() {
        assertEquals("Hello, stranger", greet("   "))
    }
}