package dia_facil.backend.configuration;

import dia_facil.backend.web.error.ProblemasHttp;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import tools.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import dia_facil.backend.service.auth.SesionCuidadorService;

@Configuration(proxyBeanMethods = false)
@org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication(type = org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type.SERVLET)
public class SecurityConfiguration {
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectMapper mapper, ObjectProvider<SesionCuidadorService> sesiones) throws Exception {
        var paths = PathPatternRequestMatcher.withDefaults();
        var solicitar = paths.matcher(HttpMethod.POST, "/api/auth/cuidadores/solicitar-codigo");
        var verificar = paths.matcher(HttpMethod.POST, "/api/auth/cuidadores/verificar-codigo");
        var completar = paths.matcher(HttpMethod.POST, "/api/auth/cuidadores/completar-registro");
        var renovar = paths.matcher(HttpMethod.POST, "/api/auth/cuidadores/renovar-sesion");
        var cerrar = paths.matcher(HttpMethod.POST, "/api/auth/cuidadores/cerrar-sesion");
        var verDatos = paths.matcher(HttpMethod.GET, "/api/auth/cuidadores/datos-personales");
        var solicitarEliminacion = paths.matcher(HttpMethod.POST, "/api/cuidador/eliminacion/solicitar");
        var confirmarEliminacion = paths.matcher(HttpMethod.POST, "/api/cuidador/eliminacion/confirmar");
        var editarDatos = paths.matcher(HttpMethod.PUT, "/api/auth/cuidadores/datos-personales");
        var fotoCuidador = paths.matcher(HttpMethod.GET, "/api/auth/cuidadores/foto");
        var fotoPersona = paths.matcher(HttpMethod.GET, "/api/perfiles/{idPerfilUsuario}/foto");
        var sesion = paths.matcher(HttpMethod.GET, "/api/auth/cuidadores/sesion");
        var perfiles = paths.matcher(HttpMethod.GET, "/api/perfiles");
        var crearPerfil = paths.matcher(HttpMethod.POST, "/api/perfiles");
        var eliminarPerfil = paths.matcher(HttpMethod.DELETE, "/api/perfiles/{idPerfilUsuario}");
        var detallePerfil = paths.matcher(HttpMethod.GET, "/api/perfiles/{idPerfilUsuario}");
        var listaDispositivos = paths.matcher(HttpMethod.GET, "/api/perfiles/{idPerfilUsuario}/dispositivos");
        var retirarDispositivo = paths.matcher(HttpMethod.DELETE, "/api/perfiles/{idPerfilUsuario}/dispositivos/{idDispositivo}");
        var vinculacion = paths.matcher(HttpMethod.GET, "/api/perfiles/{idPerfilUsuario}/vinculacion");
        var renovarCodigo = paths.matcher(HttpMethod.POST, "/api/perfiles/{idPerfilUsuario}/vinculacion/renovar-codigo");
        var seguimiento = paths.matcher(HttpMethod.GET, "/api/perfiles/{idPerfilUsuario}/seguimiento");
        var detalleSeguimiento = paths.matcher(HttpMethod.GET, "/api/perfiles/{idPerfilUsuario}/seguimiento/{idActividad}");
        var actividades = paths.matcher(HttpMethod.GET, "/api/perfiles/{idPerfilUsuario}/actividades");
        var eliminarActividad = paths.matcher(HttpMethod.DELETE, "/api/perfiles/{idPerfilUsuario}/actividades/{idActividad}");
        var editarPerfil = paths.matcher(HttpMethod.PUT, "/api/perfiles/{idPerfilUsuario}");
        var editarActividad = paths.matcher(HttpMethod.PUT, "/api/perfiles/{idPerfilUsuario}/actividades/{idActividad}");
        var detalleActividad = paths.matcher(HttpMethod.GET, "/api/perfiles/{idPerfilUsuario}/actividades/{idActividad}");
        var crearActividad = paths.matcher(HttpMethod.POST, "/api/perfiles/{idPerfilUsuario}/actividades");
        var iconos = paths.matcher(HttpMethod.GET, "/api/iconos-actividad");
        var plantilla = paths.matcher(HttpMethod.GET, "/api/plantillas-actividad/sugerencia");
        var pictogramas = paths.matcher(HttpMethod.GET, "/api/pictogramas/arasaac");
        var ajustes = paths.matcher(HttpMethod.GET, "/api/perfiles/{idPerfilUsuario}/accesibilidad");
        var cambiarAjustes = paths.matcher(HttpMethod.PATCH, "/api/perfiles/{idPerfilUsuario}/accesibilidad");
        var restablecerAjustes = paths.matcher(HttpMethod.POST, "/api/perfiles/{idPerfilUsuario}/accesibilidad/restablecer");
        var ajustesCuidador = paths.matcher(HttpMethod.GET, "/api/cuidador/accesibilidad");
        var cambiarCuidador = paths.matcher(HttpMethod.PATCH, "/api/cuidador/accesibilidad");
        var restablecerCuidador = paths.matcher(HttpMethod.POST, "/api/cuidador/accesibilidad/restablecer");
        var notificaciones = paths.matcher(HttpMethod.GET,"/api/notificaciones");
        var notificacion = paths.matcher(HttpMethod.GET,"/api/notificaciones/{id}");
        var leida = paths.matcher(HttpMethod.PUT,"/api/notificaciones/{id}/leida");
        var pushGet=paths.matcher(HttpMethod.GET,"/api/push/registro");
        var pushPut=paths.matcher(HttpMethod.PUT,"/api/push/registro");
        var pushDelete=paths.matcher(HttpMethod.DELETE,"/api/push/registro");
        var privados = new org.springframework.security.web.util.matcher.OrRequestMatcher(sesion, verDatos, editarDatos, solicitarEliminacion, confirmarEliminacion, fotoCuidador, fotoPersona, perfiles, crearPerfil, detallePerfil, editarPerfil, eliminarPerfil, listaDispositivos, retirarDispositivo, vinculacion, renovarCodigo, seguimiento, detalleSeguimiento, actividades, crearActividad, detalleActividad, editarActividad, eliminarActividad, iconos, plantilla, pictogramas, ajustes, cambiarAjustes, restablecerAjustes, ajustesCuidador, cambiarCuidador, restablecerCuidador, notificaciones, notificacion, leida, pushGet, pushPut, pushDelete);
        var bearer = AutenticacionBearerCuidador.filtro(sesiones, mapper);
        bearer.setRequestMatcher(privados);
        return http.authorizeHttpRequests(auth -> auth.requestMatchers(solicitar, verificar, completar, renovar, cerrar).permitAll()
                .requestMatchers(sesion, verDatos, editarDatos, solicitarEliminacion, confirmarEliminacion, fotoCuidador, fotoPersona, perfiles, crearPerfil, detallePerfil, editarPerfil, eliminarPerfil, listaDispositivos, retirarDispositivo, vinculacion, renovarCodigo, seguimiento, detalleSeguimiento, actividades, crearActividad, detalleActividad, editarActividad, eliminarActividad, iconos, plantilla, pictogramas, ajustes, cambiarAjustes, restablecerAjustes, ajustesCuidador, cambiarCuidador, restablecerCuidador, notificaciones, notificacion, leida, pushGet, pushPut, pushDelete).hasRole("CUIDADOR")
                .anyRequest().denyAll())
            .csrf(csrf -> csrf.ignoringRequestMatchers(editarDatos, solicitarEliminacion, confirmarEliminacion, eliminarPerfil, retirarDispositivo, solicitar, verificar, completar, renovar, cerrar, crearPerfil, editarPerfil, crearActividad, editarActividad, eliminarActividad, renovarCodigo, cambiarAjustes, restablecerAjustes, cambiarCuidador, restablecerCuidador, leida, pushPut, pushDelete))
            .addFilterBefore(bearer, org.springframework.security.web.authentication.AnonymousAuthenticationFilter.class)
            .formLogin(form -> form.disable())
            .httpBasic(basic -> basic.disable())
            .logout(logout -> logout.disable())
            .requestCache(cache -> cache.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((request, response, error) -> {
                    if (privados.matches(request)) ProblemasHttp.escribir(response, mapper, request.getRequestURI(), 401, "SESION_REQUIERE_RENOVACION", "Verifica nuevamente tu acceso.");
                    else ProblemasHttp.accesoDenegado(mapper, request, response);
                })
                .accessDeniedHandler((request, response, error) -> ProblemasHttp.accesoDenegado(mapper, request, response)))
            .build();
    }
}
