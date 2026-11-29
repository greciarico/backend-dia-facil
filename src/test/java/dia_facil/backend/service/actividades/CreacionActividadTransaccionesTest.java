package dia_facil.backend.service.actividades;

import dia_facil.backend.persistence.entity.*;
import dia_facil.backend.persistence.enums.EstadoPerfil;
import dia_facil.backend.persistence.repository.*;
import jakarta.persistence.EntityManager;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CreacionActividadTransaccionesTest {
    static class Manager extends AbstractPlatformTransactionManager {
        final List<String> events = new ArrayList<>();
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object tx, TransactionDefinition definition) {
            assertEquals(TransactionDefinition.ISOLATION_READ_COMMITTED, definition.getIsolationLevel()); events.add("begin");
        }
        @Override protected void doCommit(DefaultTransactionStatus status) { events.add("commit"); }
        @Override protected void doRollback(DefaultTransactionStatus status) { events.add("rollback"); }
    }
    @Test void falloEnSegundoPasoRevierteLaUnicaTransaccionDeTodaLaDefinicion() {
        var perfiles = mock(PerfilUsuarioRepository.class); var iconos = mock(IconoActividadRepository.class);
        var em = mock(EntityManager.class); var pictos = mock(PictogramaRepository.class); var manager = new Manager();
        when(perfiles.bloquear(12,3,EstadoPerfil.ACTIVO))
            .thenReturn(Optional.of(PerfilUsuario.crear(null,"P",null,"DF-000001")));
        when(iconos.findByCodigo("bread")).thenReturn(Optional.of(IconoActividad.crear("bread","Pan")));
        doAnswer(call -> { if (call.getArgument(0) instanceof PasoActividad paso && paso.getOrden() == 2) throw new IllegalStateException("reserved"); return null; }).when(em).persist(any());
        var proxy = new ProxyFactory(new CreacionActividadTransaccionalService(perfiles,iconos,pictos,em,mock(dia_facil.backend.persistence.repository.ActividadRepository.class), mock(RegistroSeguimiento.class)));
        proxy.setProxyTargetClass(true); proxy.addAdvice(new TransactionInterceptor(manager,new AnnotationTransactionAttributeSource()));
        var service = (CreacionActividadTransaccionalService)proxy.getProxy();
        var entrada = new CrearActividad("A","07:00","bread",List.of(new CrearActividad.Paso("Uno",123),new CrearActividad.Paso("Dos",null))).validado();
        assertThrows(IllegalStateException.class, () -> service.crear(3,12,entrada,Map.of(123,PictogramaArasaac.de(123,"Oficial"))));
        assertEquals(List.of("begin","rollback"),manager.events); verify(em,never()).flush();
        verify(em).persist(isA(Pictograma.class)); verify(em).persist(isA(Actividad.class)); verify(em,times(2)).persist(isA(PasoActividad.class));
    }
    @Test void copiaEnOtraHoraYRechazaMismaHoraORevisionObsoleta() {
        var perfiles = mock(PerfilUsuarioRepository.class);
        var iconos = mock(IconoActividadRepository.class);
        var em = mock(EntityManager.class);
        var seguimiento = mock(RegistroSeguimiento.class);
        var perfil = PerfilUsuario.crear(null, "P", null, "DF-000001");
        var icono = IconoActividad.crear("bread", "Pan");
        var original = Actividad.crear(perfil, "A", java.time.LocalTime.of(7, 0), icono);
        when(perfiles.bloquear(12, 3, EstadoPerfil.ACTIVO)).thenReturn(Optional.of(perfil));
        when(iconos.findByCodigo("bread")).thenReturn(Optional.of(icono));
        @SuppressWarnings("unchecked")
        jakarta.persistence.TypedQuery<Actividad> consulta = mock(jakarta.persistence.TypedQuery.class, RETURNS_SELF);
        when(em.createQuery(contains("a.perfilUsuario.idPerfilUsuario"), eq(Actividad.class))).thenReturn(consulta);
        when(consulta.getResultList()).thenReturn(List.of(original));
        var actividades = mock(ActividadRepository.class);
        when(actividades.consultar(12, 3, EstadoPerfil.ACTIVO, dia_facil.backend.persistence.enums.EstadoActividad.ACTIVA))
            .thenReturn(List.of(new ActividadResumen(9, "A", "07:00", "bread")));
        var servicio = new CreacionActividadTransaccionalService(perfiles, iconos, mock(PictogramaRepository.class),
            em, actividades, seguimiento);
        var legado = Pictograma.crear("Local", "https://example.invalid/picto", "LOCAL");
        @SuppressWarnings("unchecked")
        jakarta.persistence.TypedQuery<Pictograma> imagen = mock(jakarta.persistence.TypedQuery.class, RETURNS_SELF);
        when(em.createQuery(contains("join p.pictograma imagen"), eq(Pictograma.class))).thenReturn(imagen);
        when(imagen.getResultList()).thenReturn(List.of(legado));
        var pasos = List.of(new CrearActividad.Paso("Uno", null, 81), new CrearActividad.Paso("Dos", 123));
        var origen = new CrearActividad.Origen(9, original.getRevision());

        for (var fuente : Arrays.asList(null, origen)) {
            var conflicto = assertThrows(RechazoActividad.class, () -> servicio.crear(3, 12,
                new CrearActividad("A", "07:00", "bread", fuente == null
                    ? List.of(new CrearActividad.Paso("Uno", null)) : pasos, fuente).validado(), Map.of()));
            assertEquals("HORARIO_ACTIVIDAD_OCUPADO", conflicto.codigo());
            assertEquals("A", conflicto.actividadEnConflicto());
        }
        assertDoesNotThrow(() -> servicio.validarHorario(3, 12, 9, "07:00"));
        assertThrows(RechazoActividad.class, () -> servicio.validarHorario(3, 12, 10, "07:00"));
        assertDoesNotThrow(() -> servicio.validarHorario(3, 13, null, "07:00"));
        assertThrows(RechazoActividad.class, () -> servicio.crear(3, 12,
            new CrearActividad("A", "08:00", "bread", pasos, new CrearActividad.Origen(9, original.getRevision() + 1)).validado(), Map.of()));
        var solicitud = new CrearActividad("A", "08:00", "bread", pasos, origen).validado();
        when(consulta.getResultList()).thenReturn(List.of());
        assertEquals("ACTIVIDAD_NO_ENCONTRADA",
            assertThrows(RechazoActividad.class, () -> servicio.crear(3, 12, solicitud, Map.of())).codigo());
        when(consulta.getResultList()).thenReturn(List.of(original));
        when(imagen.getResultList()).thenReturn(List.of());
        assertEquals("PICTOGRAMA_INVALIDO",
            assertThrows(RechazoActividad.class, () -> servicio.crear(3, 12, solicitud, Map.of())).codigo());
        assertEquals("PICTOGRAMA_INVALIDO",
            assertThrows(RechazoActividad.class, () -> new CrearActividad("A", "08:00", "bread", pasos).validado()).codigo());
        verify(em, never()).persist(any());

        var copia = org.mockito.ArgumentCaptor.forClass(Actividad.class);
        doAnswer(call -> {
            org.springframework.test.util.ReflectionTestUtils.setField((Object) call.getArgument(0), "idActividad", 10);
            return null;
        }).when(em).persist(isA(Actividad.class));
        when(imagen.getResultList()).thenReturn(List.of(legado));
        var resultado = servicio.crear(3, 12, solicitud, Map.of(123, PictogramaArasaac.de(123, "Oficial")));
        verify(em).persist(copia.capture());
        assertNotSame(original, copia.getValue());
        assertEquals(10, resultado.idActividad());
        assertEquals(java.time.LocalTime.of(7, 0), original.getHora());
        verify(consulta, atLeastOnce()).setParameter("perfil", 12);
        verify(imagen, atLeastOnce()).setParameter("actividad", original);
        verify(imagen, atLeastOnce()).setParameter("revision", origen.revision());
        verify(imagen, atLeastOnce()).setParameter("id", 81);
        var pasosNuevos = org.mockito.ArgumentCaptor.forClass(PasoActividad.class);
        verify(em, times(2)).persist(pasosNuevos.capture());
        var guardados = pasosNuevos.getAllValues();
        assertEquals(List.of(1, 2), guardados.stream().map(PasoActividad::getOrden).toList());
        assertTrue(guardados.stream().allMatch(p -> p.getActividad() == copia.getValue()));
        assertTrue(guardados.stream().allMatch(p -> p.getIdPasoActividad() == null));
        assertSame(legado, guardados.getFirst().getPictograma());
        assertEquals(123, guardados.getLast().getPictograma().getIdArasaac());
        verify(em, never()).persist(same(legado));
        verify(seguimiento).guardar(copia.getValue(), guardados);
    }
}
