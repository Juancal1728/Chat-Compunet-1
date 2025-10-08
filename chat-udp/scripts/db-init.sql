CREATE TABLE IF NOT EXISTS chat_groups (
  id SERIAL PRIMARY KEY,
  name TEXT UNIQUE NOT NULL
);
CREATE TABLE IF NOT EXISTS chat_group_members (
  group_id INT NOT NULL REFERENCES chat_groups(id) ON DELETE CASCADE,
  username TEXT NOT NULL,
  PRIMARY KEY (group_id, username)
);
CREATE TABLE IF NOT EXISTS chat_messages (
  id BIGSERIAL PRIMARY KEY,
  chat_id TEXT NOT NULL,
  type TEXT NOT NULL,
  from_user TEXT NOT NULL,
  ts BIGINT NOT NULL,
  content TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_chat_messages_chat_ts ON chat_messages (chat_id, ts);