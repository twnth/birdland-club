ALTER TABLE albums ADD COLUMN IF NOT EXISTS covers_checked_at timestamptz;

CREATE TABLE IF NOT EXISTS album_cover_options (
  album_id uuid NOT NULL REFERENCES albums(id) ON DELETE CASCADE,
  release_id uuid NOT NULL,
  label varchar(300) NOT NULL,
  cover_url text NOT NULL,
  fetched_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (album_id, release_id)
);

CREATE TABLE IF NOT EXISTS external_albums (
  id uuid PRIMARY KEY,
  source varchar(32) NOT NULL,
  source_id varchar(200) NOT NULL,
  title varchar(300) NOT NULL,
  artist_name varchar(300) NOT NULL,
  release_year int,
  cover_url text,
  fetched_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE(source, source_id)
);

ALTER TABLE topster_items ADD COLUMN IF NOT EXISTS cover_release_id uuid;
ALTER TABLE topster_items ADD COLUMN IF NOT EXISTS external_album_id uuid REFERENCES external_albums(id);
ALTER TABLE topster_items ALTER COLUMN album_id DROP NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS topster_items_album_source_idx
  ON topster_items(topster_id, external_album_id) WHERE external_album_id IS NOT NULL;
