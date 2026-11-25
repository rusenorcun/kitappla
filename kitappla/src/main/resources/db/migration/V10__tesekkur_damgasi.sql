-- Teşekkür notu bir kez gönderilebilir: tekrarlanan gönderim karşı tarafa bildirim yağdırıyordu.
ALTER TABLE claims ADD COLUMN IF NOT EXISTS thanked_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE requests ADD COLUMN IF NOT EXISTS thanked_at TIMESTAMP WITH TIME ZONE;
