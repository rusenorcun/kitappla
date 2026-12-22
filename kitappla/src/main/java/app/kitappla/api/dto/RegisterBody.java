package app.kitappla.api.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Kayıt isteği. Rol/yetki alanı bilerek yok; şifre kuralı {@code PasswordPolicy} ile serviste denetlenir. */
public record RegisterBody(
        @NotBlank(message = "Ad zorunludur.") @Size(max = 120, message = "Ad en fazla 120 karakter olabilir.") String name,
        @NotBlank(message = "E-posta adresi zorunludur.")
        @Email(message = "Geçerli bir e-posta adresi girin.")
        @Size(max = 254, message = "E-posta adresi çok uzun.") String email,
        @NotBlank(message = "Şifre zorunludur.") @Size(max = 128, message = "Şifre çok uzun.") String password,
        @Size(max = 200, message = "Okul adı çok uzun.") String school,
        @Size(max = 40, message = "Okul seviyesi geçersiz.") String level,
        @Size(max = 40, message = "Telefon en fazla 40 karakter olabilir.") String phone,
        @Size(max = 500, message = "Adres en fazla 500 karakter olabilir.") String address,
        @jakarta.validation.constraints.AssertTrue(message = KOSUL_ONAYI)
        @jakarta.validation.constraints.NotNull(message = KOSUL_ONAYI) Boolean acceptedTerms
) {
    public static final String KOSUL_ONAYI =
            "Üye olmak için 18 yaşından büyük olmalı, Kullanım Koşulları'nı ve Topluluk Kuralları'nı kabul etmelisin.";
}
