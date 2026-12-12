package app.kitappla.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Profil güncelleme. Rol/yetki/e-posta alanı bilerek yok. */
public record ProfileUpdateBody(
        @NotBlank(message = "Ad boş olamaz.") @Size(max = 120, message = "Ad en fazla 120 karakter olabilir.") String name,
        @Size(max = 500, message = "Adres en fazla 500 karakter olabilir.") String address,
        @Size(max = 40, message = "Telefon en fazla 40 karakter olabilir.") String phone,
        @Size(max = 200, message = "Okul adı çok uzun.") String school
) {}
