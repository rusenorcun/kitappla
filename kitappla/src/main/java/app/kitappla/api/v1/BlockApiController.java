package app.kitappla.api.v1;

import app.kitappla.domain.ReportKind;
import app.kitappla.domain.UserBlock;
import app.kitappla.security.CurrentUser;
import app.kitappla.service.EngelService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Üye engelleme. Engellenecek üye, şikâyetteki gibi içerik türü ve kimliğiyle belirtilir. */
@RestController
@RequestMapping("/api/v1/blocks")
public class BlockApiController {

    public record BlockDto(Long id, String name, String initials, String createdAt) {
        static BlockDto of(UserBlock e) {
            return new BlockDto(e.getId(), e.getBlocked().getName(), e.getBlocked().getInitials(),
                    e.getCreatedAt().toString());
        }
    }

    public record BlockBody(@NotBlank(message = "Engellenecek üye belirtilmeli.") String kind,
                            @NotNull(message = "Engellenecek üye belirtilmeli.") Long refId) {}

    private final EngelService engeller;

    public BlockApiController(EngelService engeller) {
        this.engeller = engeller;
    }

    @GetMapping
    public List<BlockDto> mine() {
        return engeller.engellediklerim(CurrentUser.require()).stream().map(BlockDto::of).toList();
    }

    @PostMapping
    public ResponseEntity<BlockDto> block(@Valid @RequestBody BlockBody body) {
        UserBlock e = engeller.engelle(CurrentUser.require(), ReportKind.of(body.kind()), body.refId());
        return ResponseEntity.status(HttpStatus.CREATED).body(BlockDto.of(e));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> unblock(@PathVariable Long id) {
        engeller.kaldir(CurrentUser.require(), id);
        return ResponseEntity.noContent().build();
    }
}
