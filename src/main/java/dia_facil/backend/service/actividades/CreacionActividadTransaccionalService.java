package dia_facil.backend.service.actividades;

import dia_facil.backend.persistence.entity.*;
import dia_facil.backend.persistence.enums.EstadoPerfil;
import dia_facil.backend.persistence.enums.EstadoActividad;
import dia_facil.backend.persistence.repository.*;
import dia_facil.backend.service.perfiles.RechazoPerfil;
import jakarta.persistence.EntityManager;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class CreacionActividadTransaccionalService {
    private final PerfilUsuarioRepository perfiles;
    private final IconoActividadRepository iconos;
    private final PictogramaRepository pictogramas;
    private final EntityManager em;
    private final ActividadRepository actividades;
    private final RegistroSeguimiento seguimiento;
    public CreacionActividadTransaccionalService(PerfilUsuarioRepository perfiles, IconoActividadRepository iconos,
            PictogramaRepository pictogramas, EntityManager em, ActividadRepository actividades, RegistroSeguimiento seguimiento) {
        this.perfiles = perfiles; this.iconos = iconos; this.pictogramas = pictogramas; this.em = em; this.actividades = actividades; this.seguimiento = seguimiento;
    }
    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
    public ActividadResumen crear(Integer cuidador, Integer perfilId, CrearActividad datos, Map<Integer, PictogramaArasaac> metadata) {
        var perfil = perfiles.bloquear(perfilId, cuidador, EstadoPerfil.ACTIVO)
            .orElseThrow(RechazoPerfil::noEncontrado);
        if (actividades.countByPerfilUsuario_IdPerfilUsuarioAndEstado(perfilId, EstadoActividad.ACTIVA)
                >= LimitesActividad.MAXIMO_ACTIVIDADES_ACTIVAS) throw RechazoActividad.limite();
        var imagenesOriginales = imagenesOriginales(perfilId, datos);
        validarHorario(cuidador, perfilId, null, datos.hora());
        var icono = iconos.findByCodigo(datos.codigoIcono()).orElseThrow(RechazoActividad::icono);
        var locales = resolverLocales(datos, metadata);
        var actividad = Actividad.crear(perfil, datos.nombre(), datos.horaLocal(), icono);
        em.persist(actividad);
        em.persist(VersionActividad.de(actividad));
        var pasos = new ArrayList<PasoActividad>();
        for (int i = 0; i < datos.pasos().size(); i++) {
            var paso = datos.pasos().get(i);
            var entidad = PasoActividad.crear(actividad, i + 1, paso.descripcion(), paso.conservarPictogramaDePaso() == null
                ? locales.get(paso.idArasaac()) : imagenesOriginales.get(paso.conservarPictogramaDePaso()));
            em.persist(entidad);
            pasos.add(entidad);
        }
        em.flush();
        seguimiento.guardar(actividad, pasos);
        return new ActividadResumen(actividad.getIdActividad(), actividad.getNombre(), datos.hora(), icono.getCodigo());
    }

    private Map<Integer, Pictograma> imagenesOriginales(Integer perfilId, CrearActividad datos) {
        var origen = datos.origen();
        if (origen == null) return Map.of();
        var actividad = em.createQuery("""
            select a from Actividad a where a.idActividad=:id and a.perfilUsuario.idPerfilUsuario=:perfil
            and a.estado=:estado
            """, Actividad.class).setParameter("id", origen.idActividad()).setParameter("perfil", perfilId)
            .setParameter("estado", EstadoActividad.ACTIVA).setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
            .getResultList().stream().findFirst().orElseThrow(RechazoActividad::noEncontrada);
        if (actividad.getRevision() != origen.revision())
            throw new RechazoActividad("ACTIVIDAD_MODIFICADA", "La actividad original cambió.", null);
        var imagenes = new HashMap<Integer, Pictograma>();
        for (var paso : datos.pasos()) {
            var id = paso.conservarPictogramaDePaso();
            if (id == null || imagenes.containsKey(id)) continue;
            var imagen = em.createQuery("""
                select imagen from PasoActividad p join p.pictograma imagen where p.idPasoActividad=:id
                and p.actividad=:actividad and p.revision=:revision and p.activo=true
                and imagen.idArasaac is null
                """, Pictograma.class).setParameter("id", id).setParameter("actividad", actividad)
                .setParameter("revision", origen.revision()).getResultList().stream().findFirst()
                .orElseThrow(RechazoActividad::pictograma);
            imagenes.put(id, imagen);
        }
        return imagenes;
    }

    void validarHorario(Integer cuidador, Integer perfil, Integer excluir, String hora) {
        actividades.consultar(perfil, cuidador, EstadoPerfil.ACTIVO, EstadoActividad.ACTIVA).stream()
            .filter(a -> !Objects.equals(a.idActividad(), excluir) && hora.equals(a.hora()))
            .findFirst().ifPresent(a -> { throw RechazoActividad.horario(a.nombre()); });
    }

    Map<Integer, Pictograma> resolverLocales(CrearActividad datos, Map<Integer, PictogramaArasaac> metadata) {
        var ids = datos.pasos().stream().map(CrearActividad.Paso::idArasaac).filter(Objects::nonNull).distinct().sorted().toList();
        var locales = new HashMap<Integer, Pictograma>();
        if (!ids.isEmpty()) pictogramas.findByIdArasaacIn(ids).forEach(p -> locales.put(p.getIdArasaac(), p));
        for (var id : ids) {
            if (locales.containsKey(id)) continue;
            var externo = metadata.get(id);
            if (externo == null || !id.equals(externo.idArasaac())) throw RechazoActividad.pictograma();
            var nuevo = Pictograma.crearArasaac(externo.nombre(), id);
            em.persist(nuevo); locales.put(id, nuevo);
        }
        return locales;
    }
}
