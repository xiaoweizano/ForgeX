package dev.forgex.core.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlatformTypesTest {

    @Test
    void runtimeModeParsesAndExposesApiNames() {
        assertThat(RuntimeMode.parse(" local ")).isEqualTo(RuntimeMode.LOCAL);
        assertThat(RuntimeMode.parse("SERVER")).isEqualTo(RuntimeMode.SERVER);
        assertThat(RuntimeMode.SERVER.apiName()).isEqualTo("server");
        assertThatThrownBy(() -> RuntimeMode.parse("cluster")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void storageDiagnosticsProtectsItsLists() {
        List<StorageAreaUsage> areas = new ArrayList<>();
        areas.add(new StorageAreaUsage("packages", 1, 10));
        List<String> messages = new ArrayList<>();
        StorageDiagnostics diagnostics = new StorageDiagnostics(true, true, 100, 50, areas, messages);

        areas.clear();
        messages.add("late mutation");

        assertThat(diagnostics.areas()).hasSize(1);
        assertThat(diagnostics.messages()).isEmpty();
    }

    @Test
    void platformMetadataRejectsMissingValues() {
        assertThatThrownBy(() -> new PlatformMetadata(
                        "1", null, Instant.EPOCH, "1", "2026.12.1", "1", false, BuildVerificationIsolation.DISABLED))
                .isInstanceOf(NullPointerException.class);
    }
}
