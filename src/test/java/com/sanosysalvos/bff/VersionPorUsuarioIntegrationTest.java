package com.sanosysalvos.bff;

import com.sanosysalvos.bff.service.ProxyService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/* Cada ruta de una experiencia posterior exige la versión del usuario (grupos v1, v2 y v3 de Cognito) en la cadena real de seguridad. */
@SpringBootTest(properties = {
        "chat.ticket-secret=secreto-de-prueba-de-al-menos-32-caracteres!!",
        "chat.ws-url=ws://localhost:8084/api/v1/ws/chat"
})
@AutoConfigureMockMvc
class VersionPorUsuarioIntegrationTest {

    private static final String COOKIES = "access_token=access-token; id_token=id-token; refresh_token=refresh-token";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProxyService proxyService;

    @MockitoBean
    private NimbusJwtDecoder jwtDecoder;

    @MockitoBean
    private NimbusJwtDecoder idTokenDecoder;

    private Jwt token(String... grupos) {
        return Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("usuario-1")
                .claim("sub", "usuario-1")
                .claim("token_use", "access")
                .claim("cognito:groups", List.of(grupos))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
    }

    private void usuarioConGrupos(String... grupos) {
        when(jwtDecoder.decode(any())).thenReturn(token(grupos));
        when(idTokenDecoder.decode(any())).thenReturn(token(grupos));
        when(proxyService.proxy(any(HttpServletRequest.class), any())).thenReturn(ResponseEntity.ok("ok".getBytes()));
    }

    @Test
    void zonasCalientesSoloLasVeLaVersion3() throws Exception {
        usuarioConGrupos("v2");
        mockMvc.perform(get("/api/v1/mascotas/zonas-calientes").header("Cookie", COOKIES))
                .andExpect(status().isForbidden());

        usuarioConGrupos("v3");
        mockMvc.perform(get("/api/v1/mascotas/zonas-calientes").header("Cookie", COOKIES))
                .andExpect(status().isOk());
    }

    @Test
    void zonasCalientesSinSesionDevuelve401() throws Exception {
        mockMvc.perform(get("/api/v1/mascotas/zonas-calientes")).andExpect(status().isUnauthorized());
        verifyNoInteractions(proxyService);
    }

    @Test
    void elChatSoloLoUsaLaVersion3() throws Exception {
        usuarioConGrupos("v2");
        mockMvc.perform(post("/api/v1/chat/ticket").header("Cookie", COOKIES).header("X-Requested-With", "web"))
                .andExpect(status().isForbidden());

        usuarioConGrupos("v3");
        mockMvc.perform(post("/api/v1/chat/ticket").header("Cookie", COOKIES).header("X-Requested-With", "web"))
                .andExpect(status().isOk());
    }

    @Test
    void elPanelDeAdministracionEsDesdeLaVersion2() throws Exception {
        usuarioConGrupos("Administradores", "v1");
        mockMvc.perform(get("/api/v1/mascotas/admin/pendientes").header("Cookie", COOKIES))
                .andExpect(status().isForbidden());

        usuarioConGrupos("Administradores", "v2");
        mockMvc.perform(get("/api/v1/mascotas/admin/pendientes").header("Cookie", COOKIES))
                .andExpect(status().isOk());
    }

    @Test
    void lasAlertasSonDesdeLaVersion2() throws Exception {
        mockMvc.perform(get("/api/v1/alertas/zona")).andExpect(status().isUnauthorized());

        usuarioConGrupos("v1");
        mockMvc.perform(get("/api/v1/alertas/zona").header("Cookie", COOKIES)).andExpect(status().isForbidden());

        usuarioConGrupos("v2");
        mockMvc.perform(get("/api/v1/alertas/zona").header("Cookie", COOKIES)).andExpect(status().isOk());
    }

    @Test
    void contactarAlDuenoEsDesdeLaVersion2() throws Exception {
        usuarioConGrupos("v1");
        mockMvc.perform(post("/api/v1/contactos").header("Cookie", COOKIES).header("X-Requested-With", "web")
                        .contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());

        usuarioConGrupos("v2");
        mockMvc.perform(post("/api/v1/contactos").header("Cookie", COOKIES).header("X-Requested-With", "web")
                        .contentType("application/json").content("{}"))
                .andExpect(status().isOk());
    }

    @Test
    void loDeLaVersion1SigueSiendoPublico() throws Exception {
        when(proxyService.proxy(any(HttpServletRequest.class), any())).thenReturn(ResponseEntity.ok("ok".getBytes()));

        mockMvc.perform(get("/api/v1/mascotas")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/mascotas/m1")).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/mascotas/m1/confirmar-reunificacion").header("X-Requested-With", "web")
                        .contentType("application/json").content("{}"))
                .andExpect(status().isOk());
    }
}
