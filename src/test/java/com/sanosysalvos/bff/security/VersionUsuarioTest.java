package com.sanosysalvos.bff.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VersionUsuarioTest {

    private Jwt tokenConGrupos(Object grupos) {
        Jwt.Builder b = Jwt.withTokenValue("t").header("alg", "none").subject("u")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60));
        if (grupos != null) {
            b.claim("cognito:groups", grupos);
        }
        return b.build();
    }

    @Test
    void sinTokenOSinGruposEsVersion1() {
        assertEquals(1, VersionUsuario.desde((Jwt) null));
        assertEquals(1, VersionUsuario.desde(tokenConGrupos(null)));
        assertEquals(1, VersionUsuario.desde((List<String>) null));
        assertEquals(1, VersionUsuario.desde(List.of()));
    }

    @Test
    void ganaLaVersionMasAltaDeSusGrupos() {
        assertEquals(2, VersionUsuario.desde(List.of("v2")));
        assertEquals(3, VersionUsuario.desde(List.of("v1", "v3", "v2")));
        assertEquals(3, VersionUsuario.desde(tokenConGrupos(List.of("Administradores", "v3"))));
    }

    @Test
    void ignoraLosGruposQueNoSonDeVersion() {
        assertEquals(1, VersionUsuario.desde(List.of("Administradores", "version3", "V3", "v", "v10")));
    }
}
