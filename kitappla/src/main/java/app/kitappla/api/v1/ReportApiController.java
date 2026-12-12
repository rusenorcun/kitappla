package app.kitappla.api.v1;

import app.kitappla.api.dto.ApiDtoMapper;
import app.kitappla.api.dto.MyReportDto;
import app.kitappla.api.dto.ReportBody;
import app.kitappla.domain.ConversationKind;
import app.kitappla.domain.ReportKind;
import app.kitappla.domain.ReportReason;
import app.kitappla.domain.User;
import app.kitappla.security.CurrentUser;
import app.kitappla.service.MessageService;
import app.kitappla.service.ReportService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reports")
public class ReportApiController {

    private final ReportService reportService;
    private final MessageService messageService;

    public ReportApiController(ReportService reportService, MessageService messageService) {
        this.reportService = reportService;
        this.messageService = messageService;
    }

    /**
     * Kullanıcının kendi şikâyetleri ve sonuçları.
     * <p>
     * Şikâyet göndermekle iş bitmiyor: kullanıcı durumu görebilmeli ve destek
     * sohbetine buradan girebilmeli. {@code conversationId} yalnızca sohbet
     * daha önce açıldıysa dolu gelir; boşsa istemci /conversations/open ile açar.
     */
    @GetMapping
    public ResponseEntity<java.util.List<MyReportDto>> mine() {
        User me = CurrentUser.require();

        java.util.List<app.kitappla.domain.Report> raporlar = reportService.mine(me);
        java.util.Map<Long, Long> sohbetler = messageService.conversationIds(ConversationKind.REPORT,
                raporlar.stream().map(app.kitappla.domain.Report::getId).toList());
        return ResponseEntity.ok(raporlar.stream()
                .map(r -> ApiDtoMapper.toMyReportDto(r, sohbetler.get(r.getId())))
                .toList());
    }

    @PostMapping("/{kind}/{refId}")
    public ResponseEntity<Void> report(@PathVariable String kind,
                                       @PathVariable Long refId,
                                       @Valid @RequestBody ReportBody body) {
        User me = CurrentUser.require();

        ReportKind reportKind = ReportKind.of(kind);
        if (reportKind == null) {
            throw new IllegalArgumentException("Geçersiz şikâyet türü: " + kind);
        }

        ReportReason reason = ReportReason.of(body.reason());
        if (reason == null) {
            throw new IllegalArgumentException("Geçersiz şikâyet gerekçesi: " + body.reason());
        }

        reportService.create(me, reportKind, refId, reason, body.note());
        return ResponseEntity.noContent().build();
    }
}
