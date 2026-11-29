package dia_facil.backend.service.auth;

import dia_facil.backend.persistence.entity.Cuidador;
import dia_facil.backend.persistence.entity.SesionCuidador;
import dia_facil.backend.persistence.repository.CuidadorRepository;
import dia_facil.backend.service.perfiles.EliminarPerfilService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.*;
import java.security.SecureRandom;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EliminarCuentaServiceTest {
    @Test void emiteCodigoLigadoAlCuidadorSesionYProposito() {
        var cuidadores = mock(CuidadorRepository.class);
        var perfiles = mock(EliminarPerfilService.class);
        var em = mock(EntityManager.class);
        var sql = mock(JdbcTemplate.class);
        var secret = new byte[32];
        var registration = new byte[32];
        registration[0] = 1;
        var crypto = new CriptografiaAutenticacion(Clock.systemUTC(), new SecureRandom(), secret, registration);
        var cuidador = Cuidador.crear("prueba@example.invalid", "Prueba");
        ReflectionTestUtils.setField(cuidador, "idCuidador", 7);
        var p = new SesionCuidadorService.Identidad(12L, SesionCuidadorService.CuidadorResumen.de(cuidador));
        var now = LocalDateTime.now(ZoneOffset.UTC);
        var sesion = SesionCuidador.crear(cuidador, now, now.plusHours(1), now.plusHours(2));
        when(cuidadores.bloquearParaCrearPerfil(7)).thenReturn(Optional.of(cuidador));
        when(em.find(SesionCuidador.class, 12L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(sesion);
        var service = new EliminarCuentaService(cuidadores, perfiles, em, sql, crypto, "dev");

        var emitido = service.solicitar(p);
        var hash = crypto.hashCodigo("eliminacion:7:12:" + emitido.desafio(), emitido.codigo());
        assertNotEquals(crypto.hashCodigo(emitido.email(), emitido.codigo()), hash);
        verify(sql).update(startsWith("insert into desafio_eliminacion_cuidador"),
            eq(7), eq(12L), eq(emitido.desafio().toString()), eq(hash), any(LocalDateTime.class), any(LocalDateTime.class));
        verifyNoInteractions(perfiles);
        verify(em, never()).remove(any());
    }
}