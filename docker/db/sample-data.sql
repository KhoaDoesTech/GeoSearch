-- Sample places for development only.
\copy places (id, name, address, lat, lng) FROM '/sample/places.csv' WITH (FORMAT csv, HEADER)
