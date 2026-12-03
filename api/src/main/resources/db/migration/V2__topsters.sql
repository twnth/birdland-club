CREATE TABLE guest_profiles (
  id uuid PRIMARY KEY,
  token_hash varchar(64) NOT NULL UNIQUE,
  title varchar(100) NOT NULL DEFAULT '나의 탑스터',
  grid_size int NOT NULL DEFAULT 3 CHECK (grid_size IN (3,4,5)),
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE topster_entries (
  profile_id uuid NOT NULL REFERENCES guest_profiles(id) ON DELETE CASCADE,
  position int NOT NULL CHECK (position BETWEEN 0 AND 24),
  track_title varchar(160) NOT NULL,
  artist_name varchar(160) NOT NULL,
  official_url text,
  cover_url text,
  PRIMARY KEY (profile_id, position)
);
