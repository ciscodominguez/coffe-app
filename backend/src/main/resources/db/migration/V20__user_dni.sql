-- C11: DNI del personal, único dentro de cada café.
--
-- Va NULL para no romper a los usuarios que ya existen: lo completan desde
-- "Equipo". El alta de personal nuevo lo exige (CreateUserRequest).
-- MySQL permite varios NULL en un UNIQUE, así que los que todavía no lo
-- cargaron no chocan entre sí.
ALTER TABLE users ADD COLUMN dni VARCHAR(8) NULL;

ALTER TABLE users ADD CONSTRAINT uq_users_business_dni UNIQUE (business_id, dni);
