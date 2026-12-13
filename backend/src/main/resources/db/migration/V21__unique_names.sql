-- Reservar todos los valores originales antes de asignar sufijos, incluyendo
-- los nombres que ya terminan en "(2)". El registro más antiguo conserva el valor.
CREATE TEMPORARY TABLE c12_values (
  field_kind TINYINT NOT NULL,
  row_id CHAR(36) NOT NULL,
  business_id CHAR(36) NOT NULL,
  original_value VARCHAR(150) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  replacement VARCHAR(150) NULL,
  PRIMARY KEY (field_kind, row_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO c12_values (field_kind, row_id, business_id, original_value, created_at)
SELECT 1, id, business_id, name, created_at FROM categories
UNION ALL SELECT 2, id, business_id, name, created_at FROM products
UNION ALL SELECT 3, id, business_id, name, created_at FROM discounts
UNION ALL SELECT 4, id, business_id, sku, created_at FROM products WHERE sku IS NOT NULL;

CREATE TEMPORARY TABLE c12_reserved_values (
  field_kind TINYINT NOT NULL,
  business_id CHAR(36) NOT NULL,
  reserved_value VARCHAR(150) NOT NULL,
  PRIMARY KEY (field_kind, business_id, reserved_value)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO c12_reserved_values
SELECT DISTINCT field_kind, business_id, original_value FROM c12_values;

DELIMITER $$
CREATE PROCEDURE c12_rename_duplicate_values()
BEGIN
  DECLARE done BOOLEAN DEFAULT FALSE;
  DECLARE kind TINYINT;
  DECLARE entry_id CHAR(36);
  DECLARE tenant_id CHAR(36);
  DECLARE original VARCHAR(150) CHARACTER SET utf8mb4;
  DECLARE candidate VARCHAR(150) CHARACTER SET utf8mb4;
  DECLARE suffix VARCHAR(24);
  DECLARE next_number INT;
  DECLARE max_length INT;
  DECLARE duplicates CURSOR FOR
    SELECT field_kind, row_id, business_id, original_value, duplicate_number
    FROM (
      SELECT field_kind, row_id, business_id, original_value,
        ROW_NUMBER() OVER (
          PARTITION BY field_kind, business_id, original_value ORDER BY created_at, row_id
        ) AS duplicate_number
      FROM c12_values
    ) ranked
    WHERE duplicate_number > 1
    ORDER BY field_kind, business_id, original_value, duplicate_number;
  DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = TRUE;

  OPEN duplicates;
  rename_rows: LOOP
    FETCH duplicates INTO kind, entry_id, tenant_id, original, next_number;
    IF done THEN LEAVE rename_rows; END IF;
    SET max_length = IF(kind = 4, 50, 150);
    reserve_value: LOOP
      SET suffix = CONCAT(' (', next_number, ')');
      SET candidate = CONCAT(LEFT(original, max_length - CHAR_LENGTH(suffix)), suffix);
      INSERT IGNORE INTO c12_reserved_values VALUES (kind, tenant_id, candidate);
      IF ROW_COUNT() = 1 THEN LEAVE reserve_value; END IF;
      SET next_number = next_number + 1;
    END LOOP;
    UPDATE c12_values SET replacement = candidate WHERE field_kind = kind AND row_id = entry_id;
  END LOOP;
  CLOSE duplicates;
END$$
DELIMITER ;

CALL c12_rename_duplicate_values();
DROP PROCEDURE c12_rename_duplicate_values;

UPDATE categories c JOIN c12_values v ON v.field_kind = 1 AND v.row_id = c.id COLLATE utf8mb4_0900_ai_ci
  SET c.name = v.replacement WHERE v.replacement IS NOT NULL;
UPDATE products p JOIN c12_values v ON v.field_kind = 2 AND v.row_id = p.id COLLATE utf8mb4_0900_ai_ci
  SET p.name = v.replacement WHERE v.replacement IS NOT NULL;
UPDATE discounts d JOIN c12_values v ON v.field_kind = 3 AND v.row_id = d.id COLLATE utf8mb4_0900_ai_ci
  SET d.name = v.replacement WHERE v.replacement IS NOT NULL;
UPDATE products p JOIN c12_values v ON v.field_kind = 4 AND v.row_id = p.id COLLATE utf8mb4_0900_ai_ci
  SET p.sku = v.replacement WHERE v.replacement IS NOT NULL;

DROP TEMPORARY TABLE c12_reserved_values, c12_values;

ALTER TABLE categories
  MODIFY name VARCHAR(150) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  ADD CONSTRAINT uq_categories_business_name UNIQUE (business_id, name);
ALTER TABLE products
  MODIFY name VARCHAR(150) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  MODIFY sku VARCHAR(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL,
  ADD CONSTRAINT uq_products_business_name UNIQUE (business_id, name),
  ADD CONSTRAINT uq_products_business_sku UNIQUE (business_id, sku);
ALTER TABLE discounts
  MODIFY name VARCHAR(150) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  ADD CONSTRAINT uq_discounts_business_name UNIQUE (business_id, name);
