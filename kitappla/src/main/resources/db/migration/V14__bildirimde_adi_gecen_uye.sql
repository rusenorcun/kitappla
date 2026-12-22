-- Bildirim metninde adı geçen üye: ad değişince ve hesap silinince metin bununla bulunup düzeltilir.
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS about_user_id BIGINT;
CREATE INDEX IF NOT EXISTS ix_notif_about ON notifications (about_user_id);
