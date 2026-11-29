package dia_facil.backend.service.auth;

import dia_facil.backend.persistence.entity.*;
import dia_facil.backend.persistence.enums.EstadoCuidador;
import dia_facil.backend.persistence.repository.CuidadorRepository;
import dia_facil.backend.service.auth.SesionCuidadorService.Identidad;
import dia_facil.backend.service.fotos.CloudinaryFotos.Destino;
import dia_facil.backend.service.fotos.FotosPerfilService;
import dia_facil.backend.service.perfiles.EliminarPerfilService;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@ConditionalOnProperty(name = "diafacil.auth.enabled", havingValue = "true")
public class EliminarCuentaService {
    private final CuidadorRepository cuidadores;
    private final EliminarPerfilService perfiles;
    private final EntityManager em;
    private final JdbcTemplate sql;
    private final CriptografiaAutenticacion crypto;
    private final String entorno;

    public EliminarCuentaService(CuidadorRepository cuidadores, EliminarPerfilService perfiles,
            EntityManager em, JdbcTemplate sql, CriptografiaAutenticacion crypto,
            @Value("${diafacil.cloudinary.entorno:dev}") String entorno) {
        this.cuidadores = cuidadores;
        this.perfiles = perfiles;
        this.em = em;
        this.sql = sql;
        this.crypto = crypto;
        this.entorno = entorno;
    }

    public record Emision(String email, String codigo, UUID desafio) {
        @Override public String toString() { return "Emision[contenido reservado]"; }
    }
    private record Desafio(long sesion, String id, String hash, LocalDateTime enviado, LocalDateTime vence, int intentos) {}

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Emision solicitar(Identidad identidad) {
        var cuidador = bloquear(identidad);
        validarSesion(identidad, em.find(SesionCuidador.class, identidad.idSesion(), LockModeType.PESSIMISTIC_WRITE));
        var anterior = desafio(cuidador.getIdCuidador());
        var ahora = crypto.ahora();
        if (anterior != null && ahora.isBefore(anterior.enviado.plusSeconds(PoliticaCodigoAcceso.REENVIO_EN_SEGUNDOS)))
            throw new AutenticacionCuidadorService.RechazoAutenticacion(AutenticacionCuidadorService.Motivo.REENVIO_PREMATURO);
        var id = UUID.randomUUID();
        var codigo = crypto.generarCodigo();
        sql.update("delete from desafio_eliminacion_cuidador where id_cuidador=?", cuidador.getIdCuidador());
        sql.update("""
            insert into desafio_eliminacion_cuidador
            (id_cuidador,id_sesion,desafio,codigo_hash,enviado_en,vence_en) values (?,?,?,?,?,?)
            """, cuidador.getIdCuidador(), identidad.idSesion(), id.toString(),
            crypto.hashCodigo(contexto(identidad, id), codigo), ahora, ahora.plusMinutes(10));
        return new Emision(cuidador.getEmail(), codigo, id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public String confirmar(Identidad identidad, UUID id, String codigo) {
        var cuidador = bloquear(identidad);
        var propietario = cuidador.getIdCuidador();
        var sesiones = em.createQuery("select s from SesionCuidador s where s.cuidador.idCuidador=:id order by s.idSesion", SesionCuidador.class)
            .setParameter("id", propietario).setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
        validarSesion(identidad, sesiones.stream().filter(s -> s.getIdSesion().equals(identidad.idSesion())).findFirst().orElse(null));
        var registro = desafio(propietario);
        if (registro == null || registro.sesion != identidad.idSesion() || !registro.id.equals(id.toString()))
            return "DESAFIO_INVALIDO";
        if (!crypto.ahora().isBefore(registro.vence)) return "DESAFIO_VENCIDO";
        if (registro.intentos >= 5) return "DESAFIO_AGOTADO";
        if (!crypto.coincideCodigo(contexto(identidad, id), codigo, registro.hash)) {
            sql.update("update desafio_eliminacion_cuidador set intentos=intentos+1 where id_cuidador=?", propietario);
            return registro.intentos == 4 ? "DESAFIO_AGOTADO" : "CODIGO_INCORRECTO";
        }

        em.createQuery("select p from PerfilUsuario p where p.idCuidador=:id order by p.idPerfilUsuario", PerfilUsuario.class)
            .setParameter("id", propietario).setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList()
            .forEach(perfiles::eliminarBloqueado);
        FotosPerfilService.programarRetirada(em, cuidador.getFotoReferencia(), null, entorno, Destino.CUIDADORES);
        sql.update("delete from token_push where id_cuidador=?", propietario);
        sql.update("""
            delete c from credencial_sesion_cuidador c join sesion_cuidador s on s.id_sesion=c.id_sesion
            where s.id_cuidador=?
            """, propietario);
        sql.update("delete from sesion_cuidador where id_cuidador=?", propietario);
        // JDBC elimina las filas sin actualizar las sesiones gestionadas por Hibernate.
        sesiones.forEach(em::detach);
        sql.update("delete from configuracion_cuidador where id_cuidador=?", propietario);
        sql.update("delete from codigo_acceso where email=?", cuidador.getEmail());
        em.remove(cuidador);
        em.flush();
        return null;
    }

    private Cuidador bloquear(Identidad p) {
        if (p == null) throw new SesionInvalidada(false);
        return cuidadores.bloquearParaCrearPerfil(p.cuidador().idCuidador())
            .filter(c -> c.getEstado() == EstadoCuidador.ACTIVO).orElseThrow(() -> new SesionInvalidada(false));
    }

    private static void validarSesion(Identidad p, SesionCuidador s) {
        if (!dia_facil.backend.service.push.RegistroPushService.vigente(s, LocalDateTime.now(ZoneOffset.UTC))
                || !s.getCuidador().getIdCuidador().equals(p.cuidador().idCuidador()))
            throw new SesionInvalidada(false);
    }

    private Desafio desafio(Integer id) {
        return sql.query("select * from desafio_eliminacion_cuidador where id_cuidador=?", (r, n) ->
            new Desafio(r.getLong("id_sesion"), r.getString("desafio"), r.getString("codigo_hash"),
                r.getObject("enviado_en", LocalDateTime.class), r.getObject("vence_en", LocalDateTime.class), r.getInt("intentos")), id)
            .stream().findFirst().orElse(null);
    }

    private static String contexto(Identidad p, UUID id) {
        return "eliminacion:" + p.cuidador().idCuidador() + ":" + p.idSesion() + ":" + id;
    }
}