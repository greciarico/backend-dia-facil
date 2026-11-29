package dia_facil.backend.web.auth;

import dia_facil.backend.service.auth.*;
import dia_facil.backend.service.auth.SesionCuidadorService.Identidad;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.*;
import org.springframework.mail.MailException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/cuidador/eliminacion")
@ConditionalOnProperty(name = "diafacil.auth.enabled", havingValue = "true")
public class EliminarCuentaController {
    private final EliminarCuentaService cuentas;
    private final EnvioCodigoAcceso correo;

    public EliminarCuentaController(EliminarCuentaService cuentas, EnvioCodigoAcceso correo) {
        this.cuentas = cuentas;
        this.correo = correo;
    }

    public record Solicitud(UUID idDesafio) {}
    public record Confirmacion(@NotNull UUID idDesafio, @NotBlank @Pattern(regexp = "[0-9]{6}") String codigo) {
        @Override public String toString() { return "Confirmacion[contenido reservado]"; }
    }

    @PostMapping("/solicitar")
    public ResponseEntity<Solicitud> solicitar(@AuthenticationPrincipal Identidad p) {
        var emision = cuentas.solicitar(p);
        try { correo.enviarEliminacion(emision.email(), emision.codigo()); }
        catch (MailException error) { throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE); }
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(new Solicitud(emision.desafio()));
    }

    @PostMapping("/confirmar")
    public ResponseEntity<?> confirmar(@AuthenticationPrincipal Identidad p, @Valid @RequestBody Confirmacion datos) {
        var rechazo = cuentas.confirmar(p, datos.idDesafio(), datos.codigo());
        if (rechazo == null) return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        var problema = ProblemDetail.forStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        problema.setProperty("codigo", rechazo);
        return ResponseEntity.unprocessableContent().cacheControl(CacheControl.noStore()).body(problema);
    }
}