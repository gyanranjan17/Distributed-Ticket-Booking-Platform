ALTER TABLE event ADD COLUMN creator_id BIGINT;
ALTER TABLE shows ADD COLUMN creator_id BIGINT;
CREATE INDEX idx_event_creator ON event(creator_id);
CREATE INDEX idx_show_creator ON shows(creator_id);
