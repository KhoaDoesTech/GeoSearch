-- The table of GeoSearch. Runs once, when the database is created. Columns that the table does not have are kept in
-- payload. You can also add columns of your own: every column is returned in the payload of the results.
CREATE TABLE places (
    id      text PRIMARY KEY,
    name    text NOT NULL,
    address text,
    lat     numeric(9, 6) NOT NULL CHECK (lat BETWEEN -90 AND 90),
    lng     numeric(9, 6) NOT NULL CHECK (lng BETWEEN -180 AND 180),
    payload jsonb
);
