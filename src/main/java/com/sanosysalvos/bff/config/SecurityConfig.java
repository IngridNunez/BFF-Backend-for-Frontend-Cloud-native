package com.sanosysalvos.bff.config;

import com.sanosysalvos.bff.security.CookieBearerTokenResolver;
import com.sanosysalvos.bff.security.CsrfHeaderFilter;
import com.sanosysalvos.bff.security.JwtFilter;
import com.sanosysalvos.bff.security.LimiteBodyFilter;
import com.sanosysalvos.bff.security.VersionUsuario;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
public class SecurityConfig {

    private final JwtFilter jwtFilter;
    private final List<String> corsAllowedOrigins;
    private final long maxBodyBytes;

    /* los orígenes permitidos se leen de CORS_ALLOWED_ORIGINS (separados por coma); en local queda localhost:5173.
     * El body máximo es bff.max-body-bytes (BFF_MAX_BODY_BYTES), 1 MB por defecto */
    public SecurityConfig(JwtFilter jwtFilter,
                          @Value("${CORS_ALLOWED_ORIGINS:http://localhost:5173}") List<String> corsAllowedOrigins,
                          @Value("${bff.max-body-bytes:1048576}") long maxBodyBytes) {
        this.jwtFilter = jwtFilter;
        this.corsAllowedOrigins = corsAllowedOrigins;
        this.maxBodyBytes = maxBodyBytes;
    }

    @Bean /* configura que rutas son publicas y cuales requieren autenticacion y en que orden se ejecutan los filtros */
    public SecurityFilterChain securityFilterChain(HttpSecurity http, @Qualifier("jwtDecoder") NimbusJwtDecoder jwtDecoder) throws Exception {
        http
            // Los tokens ahora viajan en cookies httpOnly (antes en headers, API
            // stateless sin cookies, por eso CSRF estaba desactivado). Con cookies
            // de sesion vuelve a existir riesgo de CSRF, mitigado con
            // CsrfHeaderFilter (header custom que un ataque cross-site no puede
            // agregar) en vez del mecanismo completo de token CSRF de Spring.
            .csrf(csrf -> csrf.disable())
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health").permitAll()
                .requestMatchers("/error").permitAll() /* sin esto, un sendError() de cualquier filtro (ej. CsrfHeaderFilter) reenvia a /error y esa segunda evaluacion de seguridad pisa el status real con un 401 generico */
                .requestMatchers("/api/v1/auth/**").permitAll() /* entrar/preguntar/salir de la sesion no requiere sesion previa */
                /* acceso por version del usuario (grupos v1, v2 y v3 de Cognito). Van ANTES de los permitAll de abajo,
                 * si no el listado público de mascotas dejaría pasar tambien las zonas calientes y el panel de admin */
                .requestMatchers("/api/v1/chat/**").access(versionMinima(3))
                .requestMatchers(HttpMethod.GET, "/api/v1/mascotas/zonas-calientes").access(versionMinima(3))
                .requestMatchers("/api/v1/mascotas/admin", "/api/v1/mascotas/admin/**").access(versionMinima(2))
                .requestMatchers("/api/v1/alertas/**").access(versionMinima(2))
                .requestMatchers(HttpMethod.POST, "/api/v1/contactos").access(versionMinima(2))
                /* estas dos van ANTES del permitAll de abajo: mis-mascotas y presigned-url
                 * exigen sesión (necesitan X-User-Id), a diferencia del listado/detalle público */
                .requestMatchers(HttpMethod.GET, "/api/v1/mascotas/mis-mascotas").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/v1/mascotas/presigned-url").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/v1/mascotas", "/api/v1/mascotas/**").permitAll() /* listado y detalle público */
                .requestMatchers(HttpMethod.GET, "/api/v1/alertas/zona").permitAll() /* búsqueda de alertas pública */
                .requestMatchers(HttpMethod.POST, "/api/v1/contactos").permitAll() /* cualquiera puede contactar por una mascota, sin cuenta */
                /* link del correo de contacto: el token (no la sesión) autoriza el cambio */
                .requestMatchers(HttpMethod.POST, "/api/v1/mascotas/{id}/confirmar-reunificacion").permitAll()
                .anyRequest().authenticated()
            )
            .oauth2ResourceServer(oauth2 -> oauth2 /* configura el servidor de recursos OAuth2 para usar JWT */
                .bearerTokenResolver(new CookieBearerTokenResolver()) /* el access token viaja en la cookie access_token, no en el header Authorization */
                .jwt(jwt -> jwt.decoder(jwtDecoder)) /* configura el decoder de JWT */
            )
            .addFilterBefore(new CsrfHeaderFilter(), AuthorizationFilter.class) /* rechaza POST/PATCH/DELETE sin el header anti-CSRF antes de decidir si la ruta es publica */
            .addFilterBefore(new LimiteBodyFilter(maxBodyBytes), CsrfHeaderFilter.class) /* primero de todos: corta bodies enormes antes de leer nada */
            .addFilterAfter(jwtFilter, AuthorizationFilter.class); /* ejecutar después de que Spring Security ya decidió si la ruta es pública o requiere autenticación, y ya autenticó el access token */

        return http.build();
    }

    /* sin sesión (invitado) o sin grupo de versión cuenta como versión 1 */
    private static AuthorizationManager<RequestAuthorizationContext> versionMinima(int minima) {
        return (authentication, contexto) -> {
            Authentication actual = authentication.get();
            Jwt token = actual != null && actual.getPrincipal() instanceof Jwt jwt ? jwt : null;
            return new AuthorizationDecision(VersionUsuario.desde(token) >= minima);
        };
    }

    /* permite que el frontend (localhost:5173 en dev, Vercel en producción) llame al bff desde el navegador, mandando cookies */
    private CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(corsAllowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Content-Type", "X-Requested-With"));
        config.setAllowCredentials(true); /* necesario para que el navegador mande/reciba las cookies httpOnly */

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
