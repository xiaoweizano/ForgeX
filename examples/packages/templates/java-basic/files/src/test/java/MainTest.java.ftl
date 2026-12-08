package ${project.packageName};

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Verifies the greeting behavior of the generated application. */
class MainTest {

    @Test
    void greetsANamedPerson() {
        assertEquals("Hello, ForgeX", Main.greet("ForgeX"));
    }

    @Test
    void fallsBackToStrangerForBlankNames() {
        assertEquals("Hello, stranger", Main.greet("  "));
        assertEquals("Hello, stranger", Main.greet(null));
    }

    @Test
    void trimsSurroundingWhitespace() {
        assertEquals("Hello, world", Main.greet("  world  "));
    }
}
