package dia_facil.backend.service.auth;

@FunctionalInterface
public interface EnvioCodigoAcceso {
    void enviar(String email, String codigo);
    default void enviarEliminacion(String email, String codigo) { enviar(email, codigo); }
}
