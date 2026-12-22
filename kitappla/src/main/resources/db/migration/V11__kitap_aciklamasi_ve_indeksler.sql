-- İlan sahibinin kendi notu (telefon, "kapağı yırtık" gibi) kitabın ortak açıklamasına da yazılıyor ve aynı
-- kitabı ekleyen başka üyelerin ilanında görünüyordu. Not ilanın kendisinde durduğu için ortak kopyası silinir.
UPDATE books SET description = NULL
WHERE description IS NOT NULL
  AND (EXISTS (SELECT 1 FROM donations d WHERE d.book_id = books.id AND d.description = books.description)
    OR EXISTS (SELECT 1 FROM requests r WHERE r.book_id = books.id AND r.description = books.description));

-- Bir takas ilanına bağlı teklifler (ilan kapatma, kabul, moderasyon) tüm tablo taranmadan bulunsun
CREATE INDEX ix_swap_offers_target  ON swap_offers (target_swap_book_id);
CREATE INDEX ix_swap_offers_offered ON swap_offers (offered_swap_book_id);
