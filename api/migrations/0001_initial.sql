-- Fechas en milisegundos UTC. Los errores de los disparadores son palabras que el servidor reconoce.

CREATE TABLE product (
  barcode TEXT PRIMARY KEY NOT NULL CHECK (length(barcode) IN (8, 13) AND barcode NOT GLOB '*[^0-9]*'),
  withdrawn_at INTEGER,
  withdrawn_reason TEXT CHECK (trim(withdrawn_reason) <> ''),
  CHECK ((withdrawn_at IS NULL) = (withdrawn_reason IS NULL))
) STRICT;

CREATE TABLE version (
  barcode TEXT NOT NULL REFERENCES product (barcode),
  number INTEGER NOT NULL,
  name TEXT NOT NULL CHECK (trim(name) <> ''),
  brand TEXT NOT NULL,
  text TEXT NOT NULL CHECK (trim(text) <> ''),
  reason TEXT NOT NULL CHECK (reason IN ('FIRST', 'LABEL_CHANGED', 'ERROR_FIXED')),
  reviewer TEXT NOT NULL CHECK (trim(reviewer) <> ''),
  approved_at INTEGER NOT NULL,
  table_version TEXT NOT NULL,
  contains_state TEXT NOT NULL CHECK (contains_state IN ('LISTED', 'NONE_STATED', 'UNCHECKED')),
  traces_state TEXT NOT NULL CHECK (traces_state IN ('LISTED', 'NONE_STATED', 'UNCHECKED')),
  fingerprint TEXT NOT NULL CHECK (length(fingerprint) = 64 AND fingerprint NOT GLOB '*[^0-9a-f]*'),
  PRIMARY KEY (barcode, number),
  CHECK ((number = 1) = (reason = 'FIRST'))
) STRICT, WITHOUT ROWID;

CREATE TABLE version_item (
  barcode TEXT NOT NULL,
  number INTEGER NOT NULL,
  position INTEGER NOT NULL CHECK (position >= 0),
  level INTEGER NOT NULL CHECK (level >= 0),
  text TEXT NOT NULL CHECK (trim(text) <> ''),
  key TEXT NOT NULL,
  name_key TEXT NOT NULL,
  PRIMARY KEY (barcode, number, position),
  FOREIGN KEY (barcode, number) REFERENCES version (barcode, number)
) STRICT, WITHOUT ROWID;

CREATE INDEX version_item_by_name ON version_item (name_key);

CREATE TABLE version_allergen (
  barcode TEXT NOT NULL,
  number INTEGER NOT NULL,
  place TEXT NOT NULL CHECK (place IN ('CONTAINS', 'TRACES')),
  allergen TEXT NOT NULL CHECK (allergen IN ('GLUTEN', 'CRUSTACEANS', 'EGG', 'FISH', 'PEANUT', 'SOY', 'MILK', 'NUTS', 'CELERY',
    'MUSTARD', 'SESAME', 'SULPHITES', 'LUPIN', 'MOLLUSCS')),
  PRIMARY KEY (barcode, number, place, allergen),
  FOREIGN KEY (barcode, number) REFERENCES version (barcode, number)
) STRICT, WITHOUT ROWID;

CREATE TABLE version_photo (
  barcode TEXT NOT NULL,
  number INTEGER NOT NULL,
  position INTEGER NOT NULL CHECK (position BETWEEN 1 AND 4),
  sha256 TEXT NOT NULL CHECK (length(sha256) = 64 AND sha256 NOT GLOB '*[^0-9a-f]*'),
  PRIMARY KEY (barcode, number, position),
  FOREIGN KEY (barcode, number) REFERENCES version (barcode, number)
) STRICT, WITHOUT ROWID;

CREATE TABLE ingredient (
  id TEXT PRIMARY KEY NOT NULL CHECK (trim(id) <> ''),
  kind TEXT NOT NULL CHECK (kind IN ('CATALOG', 'NEW')),
  name TEXT NOT NULL CHECK (trim(name) <> ''),
  -- Separados por comas. En los nuevos no hay, y significa «sin comprobar».
  allergens TEXT NOT NULL DEFAULT '',
  key TEXT UNIQUE CHECK (key <> ''),
  number INTEGER UNIQUE CHECK (number >= 1),
  visible INTEGER NOT NULL DEFAULT 1 CHECK (visible IN (0, 1)),
  CHECK (
    (kind = 'CATALOG' AND key IS NULL AND number IS NULL)
    OR (kind = 'NEW' AND key IS NOT NULL AND number IS NOT NULL AND id = 'digestapi:' || number AND allergens = '')
  )
) STRICT;

CREATE TABLE catalog_name (
  key TEXT NOT NULL CHECK (key <> ''),
  name TEXT NOT NULL,
  ingredient_id TEXT NOT NULL REFERENCES ingredient (id),
  is_primary INTEGER NOT NULL CHECK (is_primary IN (0, 1)),
  PRIMARY KEY (key, ingredient_id, name)
) STRICT, WITHOUT ROWID;

CREATE INDEX catalog_name_by_ingredient ON catalog_name (ingredient_id);

CREATE TABLE synonym (
  key TEXT PRIMARY KEY NOT NULL CHECK (key <> ''),
  original_name TEXT NOT NULL CHECK (trim(original_name) <> ''),
  ingredient_id TEXT NOT NULL REFERENCES ingredient (id),
  created_at INTEGER NOT NULL
) STRICT;

CREATE INDEX synonym_by_ingredient ON synonym (ingredient_id);

CREATE TABLE doubt (
  barcode TEXT NOT NULL,
  number INTEGER NOT NULL,
  allergen TEXT NOT NULL,
  synonym_key TEXT NOT NULL REFERENCES synonym (key) ON DELETE CASCADE,
  reviewer TEXT CHECK (trim(reviewer) <> ''),
  checked_at INTEGER,
  PRIMARY KEY (barcode, number, allergen, synonym_key),
  FOREIGN KEY (barcode, number) REFERENCES version (barcode, number),
  CHECK ((reviewer IS NULL) = (checked_at IS NULL))
) STRICT, WITHOUT ROWID;

CREATE INDEX doubt_by_synonym ON doubt (synonym_key);

CREATE TABLE table_state (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  catalog_version TEXT NOT NULL,
  revision INTEGER NOT NULL
) STRICT;

INSERT INTO table_state VALUES (1, '', 0);

CREATE TABLE applied_change (
  change_id TEXT PRIMARY KEY NOT NULL,
  result TEXT NOT NULL,
  applied_at INTEGER NOT NULL
) STRICT;

CREATE TABLE api_key (
  hash TEXT PRIMARY KEY NOT NULL CHECK (length(hash) = 64 AND hash NOT GLOB '*[^0-9a-f]*'),
  type TEXT NOT NULL CHECK (type IN ('CAPTURE', 'READ')),
  label TEXT NOT NULL,
  created_at INTEGER NOT NULL,
  revoked_at INTEGER
) STRICT;

CREATE TRIGGER version_in_order BEFORE INSERT ON version
WHEN NEW.number <> (SELECT coalesce(max(number), 0) + 1 FROM version WHERE barcode = NEW.barcode)
BEGIN SELECT RAISE(ABORT, 'version_gap'); END;

CREATE TRIGGER version_not_withdrawn BEFORE INSERT ON version
WHEN (SELECT withdrawn_at FROM product WHERE barcode = NEW.barcode) IS NOT NULL
BEGIN SELECT RAISE(ABORT, 'withdrawn'); END;

CREATE TRIGGER synonym_to_catalog BEFORE INSERT ON synonym
WHEN NOT EXISTS (SELECT 1 FROM ingredient WHERE id = NEW.ingredient_id AND kind = 'CATALOG')
BEGIN SELECT RAISE(ABORT, 'not_catalog'); END;

CREATE TRIGGER synonym_not_in_catalog BEFORE INSERT ON synonym
WHEN EXISTS (SELECT 1 FROM catalog_name WHERE key = NEW.key)
BEGIN SELECT RAISE(ABORT, 'already_in_catalog'); END;

CREATE TRIGGER product_kept BEFORE DELETE ON product BEGIN SELECT RAISE(ABORT, 'immutable'); END;
CREATE TRIGGER version_kept BEFORE DELETE ON version BEGIN SELECT RAISE(ABORT, 'immutable'); END;
CREATE TRIGGER version_fixed BEFORE UPDATE ON version BEGIN SELECT RAISE(ABORT, 'immutable'); END;
CREATE TRIGGER version_item_kept BEFORE DELETE ON version_item BEGIN SELECT RAISE(ABORT, 'immutable'); END;
CREATE TRIGGER version_item_fixed BEFORE UPDATE ON version_item BEGIN SELECT RAISE(ABORT, 'immutable'); END;
CREATE TRIGGER version_allergen_kept BEFORE DELETE ON version_allergen BEGIN SELECT RAISE(ABORT, 'immutable'); END;
CREATE TRIGGER version_allergen_fixed BEFORE UPDATE ON version_allergen BEGIN SELECT RAISE(ABORT, 'immutable'); END;
CREATE TRIGGER version_photo_kept BEFORE DELETE ON version_photo BEGIN SELECT RAISE(ABORT, 'immutable'); END;
CREATE TRIGGER version_photo_fixed BEFORE UPDATE ON version_photo BEGIN SELECT RAISE(ABORT, 'immutable'); END;
CREATE TRIGGER new_ingredient_kept BEFORE DELETE ON ingredient WHEN OLD.kind = 'NEW'
BEGIN SELECT RAISE(ABORT, 'immutable'); END;
