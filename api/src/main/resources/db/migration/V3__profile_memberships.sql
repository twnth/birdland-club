ALTER TABLE guest_profiles ADD COLUMN recovery_hash varchar(64) UNIQUE;
ALTER TABLE participants ADD COLUMN profile_id uuid REFERENCES guest_profiles(id);
CREATE INDEX participants_profile_idx ON participants(profile_id);
CREATE UNIQUE INDEX participants_room_profile_idx ON participants(room_id,profile_id) WHERE profile_id IS NOT NULL;
CREATE TABLE profile_sessions (
  token_hash varchar(64) PRIMARY KEY,
  profile_id uuid NOT NULL REFERENCES guest_profiles(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX profile_sessions_profile_idx ON profile_sessions(profile_id);
