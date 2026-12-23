-- Eski teklifi olan takas ilanı silinemiyor; sahibi kaldırınca listesinde "Kapalı" diye kalıyordu.
ALTER TABLE swap_books ADD COLUMN IF NOT EXISTS removed_by_owner BOOLEAN NOT NULL DEFAULT FALSE;
