CREATE TABLE albums (
  id uuid PRIMARY KEY,
  musicbrainz_id uuid NOT NULL UNIQUE,
  title varchar(300) NOT NULL,
  artist_name varchar(300) NOT NULL,
  release_year int,
  cover_url text,
  cover_checked_at timestamptz,
  fetched_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE album_search_cache (
  query varchar(160) PRIMARY KEY,
  album_ids jsonb NOT NULL,
  fetched_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE topsters (
  id uuid PRIMARY KEY,
  profile_id uuid NOT NULL UNIQUE REFERENCES guest_profiles(id) ON DELETE CASCADE,
  title varchar(100) NOT NULL DEFAULT '나의 탑스터',
  grid_size int NOT NULL DEFAULT 3 CHECK (grid_size IN (3,4,5)),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE topster_items (
  topster_id uuid NOT NULL REFERENCES topsters(id) ON DELETE CASCADE,
  album_id uuid NOT NULL REFERENCES albums(id),
  position int NOT NULL CHECK (position BETWEEN 0 AND 24),
  PRIMARY KEY (topster_id, position),
  UNIQUE (topster_id, album_id)
);
