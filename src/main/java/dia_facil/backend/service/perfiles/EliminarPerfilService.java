package dia_facil.backend.service.perfiles;

import dia_facil.backend.persistence.enums.EstadoPerfil;
import dia_facil.backend.persistence.repository.CuidadorRepository;
import dia_facil.backend.persistence.repository.PerfilUsuarioRepository;
import dia_facil.backend.service.auth.SesionInvalidada;
import dia_facil.backend.service.fotos.CloudinaryFotos.Destino;
import dia_facil.backend.service.fotos.FotosPerfilService;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EliminarPerfilService {
    private final CuidadorRepository cuidadores;
    private final PerfilUsuarioRepository perfiles;
    private final EntityManager em;
    private final JdbcTemplate sql;
    private final String entorno;

    public EliminarPerfilService(CuidadorRepository cuidadores, PerfilUsuarioRepository perfiles,
            EntityManager em, JdbcTemplate sql, @Value("${diafacil.cloudinary.entorno:dev}") String entorno) {
        this.cuidadores = cuidadores;
        this.perfiles = perfiles;
        this.em = em;
        this.sql = sql;
        this.entorno = entorno;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void eliminar(Integer propietario, Integer id) {
        cuidadores.bloquearParaCrearPerfil(propietario).orElseThrow(() -> new SesionInvalidada(false));
        var perfil = perfiles.bloquear(id, propietario, EstadoPerfil.ACTIVO).orElseThrow(RechazoPerfil::noEncontrado);
        eliminarBloqueado(perfil);
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void eliminarBloqueado(dia_facil.backend.persistence.entity.PerfilUsuario perfil) {
        var id = perfil.getIdPerfilUsuario();
        var propietario = perfil.getIdCuidador();
        FotosPerfilService.programarRetirada(em, perfil.getFotoReferencia(), null, entorno, Destino.PERSONAS);

        sql.update("""
            insert into credencial_dispositivo_perfil_eliminado(token_hash, vence_en)
            select c.token_hash, date_add(current_timestamp, interval 30 day)
            from credencial_dispositivo c join dispositivo d on d.id_dispositivo=c.id_dispositivo
            where d.id_perfil_usuario=? and d.estado='ACTIVO'
            """, id);

        // Las entregas pertenecen exclusivamente a la notificacion y se eliminan por su FK.
        sql.update("delete from notificacion_cuidador where id_perfil_usuario=? and id_cuidador=?", id, propietario);
        sql.update("delete from solicitud_ayuda where id_perfil_usuario=?", id);
        sql.update("""
            delete p from progreso_paso p
            join ejecucion_actividad e on e.id_ejecucion_actividad=p.id_ejecucion_actividad
            join actividad a on a.id_actividad=e.id_actividad where a.id_perfil_usuario=?
            """, id);
        sql.update("""
            delete e from ejecucion_actividad e join actividad a on a.id_actividad=e.id_actividad
            where a.id_perfil_usuario=?
            """, id);
        sql.update("""
            delete p from paso_actividad p join actividad a on a.id_actividad=p.id_actividad
            where a.id_perfil_usuario=?
            """, id);
        sql.update("delete from actividad where id_perfil_usuario=?", id); // Incluye versiones por FK.
        sql.update("delete from seguimiento_rutina where id_perfil_usuario=?", id);
        sql.update("delete from configuracion_perfil where id_perfil_usuario=?", id);
        sql.update("delete from dispositivo where id_perfil_usuario=?", id); // Incluye credenciales por FK.
        em.remove(perfil);
        em.flush();
    }
}
