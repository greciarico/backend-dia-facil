package dia_facil.backend.persistence;

import dia_facil.backend.persistence.entity.*;
import dia_facil.backend.persistence.repository.*;
import dia_facil.backend.service.auth.*;
import dia_facil.backend.service.perfiles.*;
import java.security.SecureRandom;
import java.time.*;
import java.util.Locale;
import java.util.UUID;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "DIAFACIL_TEST_MYSQL_URL", matches = ".+")
class EliminarCuentaMySqlTest {
    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void borraCuentaConSesionesGestionadas(int cantidad) throws Exception {
        String url = System.getenv("DIAFACIL_TEST_MYSQL_URL");
        assertTrue(url.matches("jdbc:mysql://[^/]+/diafacil_test_[A-Za-z0-9_]+(?:\\?[^#]*)?"));
        assertFalse(url.toLowerCase(Locale.ROOT).contains("databaseterm="));
        var ds = new DriverManagerDataSource(url, System.getenv("DIAFACIL_TEST_MYSQL_USER"),
            System.getenv("DIAFACIL_TEST_MYSQL_PASSWORD"));
        try (var connection = ds.getConnection()) {
            assertTrue(connection.getCatalog().startsWith("diafacil_test_"));
        }
        var registry = new StandardServiceRegistryBuilder()
            .applySetting("hibernate.connection.datasource", ds)
            .applySetting("hibernate.connection.handling_mode", "DELAYED_ACQUISITION_AND_HOLD")
            .applySetting("hibernate.hbm2ddl.auto", "none").build();
        var sources = new MetadataSources(registry);
        PersistenceModelTest.ENTITIES.forEach(sources::addAnnotatedClass);
        try (var factory = sources.buildMetadata().buildSessionFactory()) {
            var em = SharedEntityManagerCreator.createSharedEntityManager(factory);
            var tm = new JpaTransactionManager(factory);
            tm.setDataSource(ds);
            var tx = new TransactionTemplate(tm);
            tx.setIsolationLevelName("ISOLATION_READ_COMMITTED");
            var sql = new JdbcTemplate(ds);
            var repos = new JpaRepositoryFactory(em);
            var cuidadores = repos.getRepository(CuidadorRepository.class);
            var perfiles = proxy(new EliminarPerfilService(cuidadores, repos.getRepository(PerfilUsuarioRepository.class),
                em, sql, "dev"), tm, EliminarPerfilService.class);
            var claveRegistro = new byte[32];
            claveRegistro[0] = 1;
            var crypto = new CriptografiaAutenticacion(Clock.systemUTC(), new SecureRandom(), new byte[32], claveRegistro);
            var cuentas = proxy(new EliminarCuentaService(cuidadores, perfiles, em, sql, crypto, "dev"),
                tm, EliminarCuentaService.class);

            tx.executeWithoutResult(status -> {
                // Mantiene el esquema de pruebas reutilizable incluso si falla el flush.
                status.setRollbackOnly();
                var cuidador = Cuidador.crear(UUID.randomUUID() + "@example.invalid", "Prueba");
                em.persist(cuidador);
                var foto = UUID.randomUUID().toString();
                var perfil = PerfilUsuario.crear(cuidador, "Persona", null, new GeneradorCodigoPerfil().generar());
                perfil.setFotoReferencia(foto);
                em.persist(perfil);
                var ahora = LocalDateTime.now(ZoneOffset.UTC);
                var ids = new java.util.ArrayList<Long>();
                for (int i = 0; i < cantidad; i++) {
                    var sesion = SesionCuidador.crear(cuidador, ahora, ahora.plusHours(1), ahora.plusHours(2));
                    em.persist(sesion);
                    ids.add(sesion.getIdSesion());
                    em.persist(CredencialSesionCuidador.crear(sesion, 0, hash(), hash(), ahora.plusMinutes(10)));
                }
                em.flush();
                var propietario = cuidador.getIdCuidador();
                var perfilId = perfil.getIdPerfilUsuario();
                var principal = new SesionCuidadorService.Identidad(ids.getFirst(), SesionCuidadorService.CuidadorResumen.de(cuidador));
                em.clear();

                var reto = cuentas.solicitar(principal);
                em.clear();
                String incorrecto = reto.codigo().equals("000000") ? "000001" : "000000";
                assertEquals("CODIGO_INCORRECTO", cuentas.confirmar(principal, reto.desafio(), incorrecto));
                assertEquals(1, sql.queryForObject("select intentos from desafio_eliminacion_cuidador where id_cuidador=?", Integer.class, propietario));
                assertEquals(cantidad, sql.queryForObject("select count(*) from sesion_cuidador where id_cuidador=?", Integer.class, propietario));
                em.clear();

                assertNull(cuentas.confirmar(principal, reto.desafio(), reto.codigo()));
                em.clear();
                assertNull(em.find(Cuidador.class, propietario));
                assertNull(em.find(PerfilUsuario.class, perfilId));
                for (long id : ids) {
                    assertNull(em.find(SesionCuidador.class, id));
                    assertEquals(0, sql.queryForObject("select count(*) from credencial_sesion_cuidador where id_sesion=?", Integer.class, id));
                }
                assertEquals(0, sql.queryForObject("select count(*) from desafio_eliminacion_cuidador where id_cuidador=?", Integer.class, propietario));
                assertEquals(1, sql.queryForObject("select count(*) from foto_perfil_operacion where referencia=? and destino='PERSONAS'", Integer.class, foto));
            });
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }

    private static byte[] hash() {
        return CriptografiaSesion.hash(UUID.randomUUID().toString());
    }

    private static <T> T proxy(T target, JpaTransactionManager tm, Class<T> tipo) {
        var proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(tm, new AnnotationTransactionAttributeSource()));
        return tipo.cast(proxy.getProxy());
    }
}