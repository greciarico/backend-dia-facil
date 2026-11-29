-- DF-14.1. Aplicar una sola vez antes de desplegar el backend, con respaldo.
-- Requiere el esquema vigente con E3, push Android, versiones, seguimiento y fotos.
-- Verificar en un esquema aislado las FK CASCADE de version_actividad,
-- credencial_dispositivo y entrega_push. El borrado conserva sus tablas padre compartidas.
CREATE TABLE credencial_dispositivo_perfil_eliminado (
  token_hash BINARY(32) NOT NULL PRIMARY KEY,
  vence_en DATETIME NOT NULL,
  KEY idx_credencial_perfil_eliminado_vence (vence_en)
) ENGINE=InnoDB;
