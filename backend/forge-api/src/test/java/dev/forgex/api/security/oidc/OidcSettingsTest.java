package dev.forgex.api.security.oidc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.forgex.common.error.ForgeXException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** V2.1 OIDC settings: parsing, validation and URL safety. */
class OidcSettingsTest {

    private static OidcSettings enabled() {
        return new OidcSettings(
                true,
                "https://idp.example.com",
                "forgex-ui",
                "https://idp.example.com/authorize",
                "https://idp.example.com/token",
                "https://idp.example.com/jwks",
                "preferred_username",
                "MEMBER",
                true,
                "");
    }

    @Test
    void disabledSettingsNeedNoEndpoints() {
        OidcSettings settings = OidcSettings.validate(OidcSettings.disabled());

        assertThat(settings.enabled()).isFalse();
        assertThat(settings.usernameClaim()).isEqualTo("preferred_username");
        assertThat(settings.defaultRole()).isEqualTo("MEMBER");
        assertThat(settings.autoProvision()).isTrue();
    }

    @Test
    void enabledSettingsRequirePlainHttpsEndpoints() {
        assertThat(OidcSettings.validate(enabled()).enabled()).isTrue();

        assertThatThrownBy(() -> OidcSettings.validate(withIssuer(enabled(), "")))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("issuer");
        assertThatThrownBy(() -> OidcSettings.validate(withIssuer(enabled(), "http://idp.example.com")))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("issuer");
        assertThatThrownBy(() -> OidcSettings.validate(withIssuer(enabled(), "https://user:pw@idp.example.com")))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("issuer");
        assertThatThrownBy(() -> OidcSettings.validate(new OidcSettings(
                        true,
                        "https://idp.example.com",
                        "",
                        "https://idp.example.com/authorize",
                        "https://idp.example.com/token",
                        "https://idp.example.com/jwks",
                        "preferred_username",
                        "MEMBER",
                        true,
                        "")))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("clientId");
        assertThatThrownBy(() -> OidcSettings.validate(new OidcSettings(
                        true,
                        "https://idp.example.com",
                        "forgex-ui",
                        "ftp://idp.example.com/authorize",
                        "https://idp.example.com/token",
                        "https://idp.example.com/jwks",
                        "preferred_username",
                        "MEMBER",
                        true,
                        "")))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("authorizationEndpoint");
        assertThatThrownBy(() -> OidcSettings.validate(new OidcSettings(
                        true,
                        "https://idp.example.com",
                        "forgex-ui",
                        "https://idp.example.com/authorize",
                        "https://idp.example.com/token?x=1",
                        "https://idp.example.com/jwks",
                        "preferred_username",
                        "MEMBER",
                        true,
                        "")))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("tokenEndpoint");
        assertThatThrownBy(() -> OidcSettings.validate(new OidcSettings(
                        true,
                        "https://idp.example.com",
                        "forgex-ui",
                        "https://idp.example.com/authorize",
                        "https://idp.example.com/token",
                        "https://idp.example.com/jwks",
                        "preferred_username",
                        "OWNER",
                        true,
                        "")))
                .isInstanceOf(ForgeXException.class)
                .hasMessageContaining("defaultRole");
    }

    @Test
    void loopbackHttpIsAcceptedForLocalDevelopment() {
        assertThat(OidcSettings.validUrl("http://localhost:9000/authorize")).isTrue();
        assertThat(OidcSettings.validUrl("http://127.0.0.1:9000/authorize")).isTrue();
        assertThat(OidcSettings.validUrl("http://idp.example.com/authorize")).isFalse();
        assertThat(OidcSettings.validUrl("https://idp.example.com/authorize#frag"))
                .isFalse();
    }

    @Test
    void settingMapRoundTrips() {
        OidcSettings settings = enabled();
        Map<String, String> map = new LinkedHashMap<>(settings.toSettingMap());

        OidcSettings restored = OidcSettings.parse(map);

        assertThat(restored).isEqualTo(settings);
    }

    private static OidcSettings withIssuer(OidcSettings base, String issuer) {
        return new OidcSettings(
                base.enabled(),
                issuer,
                base.clientId(),
                base.authorizationEndpoint(),
                base.tokenEndpoint(),
                base.jwksUri(),
                base.usernameClaim(),
                base.defaultRole(),
                base.autoProvision(),
                base.redirectUri());
    }
}
