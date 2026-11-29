-- DF-15. Apply after DF-14 before deploying the backend.
CREATE TABLE desafio_eliminacion_cuidador (
 id_cuidador INT PRIMARY KEY,
 id_sesion BIGINT NOT NULL,
 desafio CHAR(36) NOT NULL,
 codigo_hash CHAR(64) NOT NULL,
 enviado_en DATETIME NOT NULL,
 vence_en DATETIME NOT NULL,
 intentos TINYINT UNSIGNED NOT NULL DEFAULT 0,
 FOREIGN KEY (id_cuidador) REFERENCES cuidador(id_cuidador) ON DELETE CASCADE
) ENGINE=InnoDB;