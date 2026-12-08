package ${project.packageName}.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CoreTest {

    @Test
    void exposesTheProjectVersion() {
        assertEquals("${project.version?xml}", Core.version());
    }
}
