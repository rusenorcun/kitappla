-- Buluşma karşı taraf onaylayınca bağlayıcı olur; onaylı buluşmanın değişikliği istek olarak bekler.
-- meeting_set_by boş olan eski kayıtlar onaylı sayılır (bkz. Meeting#isConfirmed), veri güncellemesi gerekmez.

ALTER TABLE claims ADD COLUMN IF NOT EXISTS meeting_set_by BIGINT;
ALTER TABLE claims ADD COLUMN IF NOT EXISTS meeting_confirmed_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE claims ADD COLUMN IF NOT EXISTS meeting_change_point_id BIGINT REFERENCES pickup_points(id);
ALTER TABLE claims ADD COLUMN IF NOT EXISTS meeting_change_note VARCHAR(300);
ALTER TABLE claims ADD COLUMN IF NOT EXISTS meeting_change_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE claims ADD COLUMN IF NOT EXISTS meeting_change_by BIGINT;
ALTER TABLE claims ADD COLUMN IF NOT EXISTS meeting_change_requested_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE requests ADD COLUMN IF NOT EXISTS meeting_set_by BIGINT;
ALTER TABLE requests ADD COLUMN IF NOT EXISTS meeting_confirmed_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE requests ADD COLUMN IF NOT EXISTS meeting_change_point_id BIGINT REFERENCES pickup_points(id);
ALTER TABLE requests ADD COLUMN IF NOT EXISTS meeting_change_note VARCHAR(300);
ALTER TABLE requests ADD COLUMN IF NOT EXISTS meeting_change_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE requests ADD COLUMN IF NOT EXISTS meeting_change_by BIGINT;
ALTER TABLE requests ADD COLUMN IF NOT EXISTS meeting_change_requested_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE swap_offers ADD COLUMN IF NOT EXISTS meeting_set_by BIGINT;
ALTER TABLE swap_offers ADD COLUMN IF NOT EXISTS meeting_confirmed_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE swap_offers ADD COLUMN IF NOT EXISTS meeting_change_point_id BIGINT REFERENCES pickup_points(id);
ALTER TABLE swap_offers ADD COLUMN IF NOT EXISTS meeting_change_note VARCHAR(300);
ALTER TABLE swap_offers ADD COLUMN IF NOT EXISTS meeting_change_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE swap_offers ADD COLUMN IF NOT EXISTS meeting_change_by BIGINT;
ALTER TABLE swap_offers ADD COLUMN IF NOT EXISTS meeting_change_requested_at TIMESTAMP WITH TIME ZONE;
