package app.kitappla.api.v1;

import org.springframework.data.domain.Page;
import java.util.Map;
import app.kitappla.api.dto.*;
import app.kitappla.api.error.ApiException;
import app.kitappla.config.Features;
import app.kitappla.domain.Book;
import app.kitappla.domain.BookRequest;
import app.kitappla.domain.ConversationKind;
import app.kitappla.domain.DonationSource;
import app.kitappla.domain.User;
import app.kitappla.security.CurrentUser;
import app.kitappla.service.BookService;
import app.kitappla.service.MeetingRequest;
import app.kitappla.service.MessageService;
import app.kitappla.service.RequestService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class RequestApiController {

    private final RequestService requestService;
    private final BookService bookService;
    private final MessageService messageService;

    private final Features features;

    public RequestApiController(RequestService requestService,
                                BookService bookService,
                                MessageService messageService,
                                Features features) {
        this.features = features;
        this.requestService = requestService;
        this.bookService = bookService;
        this.messageService = messageService;
    }

    /** İstekleri DTO'ya çevirir; sohbet kimlikleri istek başına değil, tek sorguda okunur. */
    private List<RequestDto> toDtos(List<BookRequest> list, User me) {
        Map<Long, Long> sohbetler = messageService.conversationIds(ConversationKind.REQUEST,
                list.stream().map(BookRequest::getId).toList());
        return list.stream().map(r -> ApiDtoMapper.toRequestDto(r, me, sohbetler.get(r.getId()))).toList();
    }

    /** Herkese açık liste: karşılayanın kimliği ve sohbet numarası yalnızca kaydın taraflarına gider. */
    private List<RequestDto> toPublicDtos(List<BookRequest> list, User me) {
        List<RequestDto> dtos = toDtos(list, me);
        return java.util.stream.IntStream.range(0, list.size()).mapToObj(i -> {
            BookRequest r = list.get(i);
            boolean taraf = me != null && (me.getId().equals(r.getStudent().getId())
                    || r.getFulfilledBy() != null && me.getId().equals(r.getFulfilledBy().getId()));
            RequestDto d = dtos.get(i);
            return taraf ? d : new RequestDto(d.id(), d.book(), d.requesterName(), d.requesterInitials(), d.description(),
                    d.source(), d.status(), null, null, d.meeting(), null, d.createdAt(), d.thanked(), d.mine());
        }).toList();
    }

    @GetMapping("/requests/open")
    public ResponseEntity<List<RequestDto>> openRequests(@RequestParam(required = false) String q,
                                                         @RequestParam(required = false) Integer page,
                                                         @RequestParam(required = false, defaultValue = "24") int size) {
        Page<BookRequest> sayfa = requestService.openRequests(q, CurrentUser.get(), Sayfalama.of(page, size));
        return ResponseEntity.ok()
                .header(Sayfalama.TOPLAM_BASLIGI, String.valueOf(sayfa.getTotalElements()))
                .body(toPublicDtos(sayfa.getContent(), CurrentUser.get()));
    }

    @GetMapping("/my/requests")
    public ResponseEntity<List<RequestDto>> myRequests() {
        User me = CurrentUser.require();

        List<BookRequest> list = requestService.myRequests(me);
        List<RequestDto> dtos = toDtos(list, me);
        return ResponseEntity.ok(dtos);
    }

    @GetMapping("/my/fulfilled")
    public ResponseEntity<List<RequestDto>> fulfilledByMe() {
        User me = CurrentUser.require();

        List<BookRequest> list = requestService.fulfilledByMe(me);
        List<RequestDto> dtos = toDtos(list, me);
        return ResponseEntity.ok(dtos);
    }

    @PostMapping("/requests")
    public ResponseEntity<IdStatusDto> createRequest(@Valid @RequestBody CreateRequestBody body) {
        User me = CurrentUser.require();

        Book book = bookService.findOrCreate(
                body.title(),
                body.author(),
                body.purchaseLink(),
                body.coverUrl(),
                null,   // açıklama yalnızca bu ilana aittir, kitabın ortak kaydına yazılmaz
                me.getId()
        );

        BookRequest request = requestService.create(me, book, body.description());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new IdStatusDto(request.getId(), request.getStatus().name()));
    }

    @PostMapping("/requests/{id}/fulfill")
    public ResponseEntity<IdStatusDto> fulfillRequest(@PathVariable Long id, @RequestBody(required = false) FulfillBody body) {
        User me = CurrentUser.require();

        DonationSource source = ApiException.enumValue(DonationSource.class, body != null ? body.source() : null, "source",
                features.isPurchase() ? DonationSource.PURCHASE : DonationSource.OWN);

        BookRequest request = requestService.fulfill(id, me, source);
        return ResponseEntity.ok(new IdStatusDto(request.getId(), request.getStatus().name()));
    }

    @PostMapping("/requests/{id}/cancel-fulfillment")
    public ResponseEntity<Void> cancelFulfillment(@PathVariable Long id) {
        User me = CurrentUser.require();
        requestService.cancelFulfillment(id, me);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/requests/{id}/ship")
    public ResponseEntity<Void> shipRequest(@PathVariable Long id) {
        User me = CurrentUser.require();
        requestService.ship(id, me);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/requests/{id}/meeting")
    public ResponseEntity<Void> arrangeMeeting(@PathVariable Long id, @Valid @RequestBody ArrangeMeetingBody body) {
        User me = CurrentUser.require();

        Instant at = Instant.parse(body.at());
        MeetingRequest req = new MeetingRequest(body.pointId(), body.note(), at);
        requestService.arrange(id, me, req);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/requests/{id}/meeting/confirm")
    public ResponseEntity<Void> confirmMeeting(@PathVariable Long id, @Valid @RequestBody MeetingDecisionBody body) {
        requestService.confirmMeeting(id, CurrentUser.require(), body.token());
        return ResponseEntity.noContent().build();
    }

    /** Bekleyen değişiklik isteğini reddeder; isteği gönderen çağırırsa geri çeker. */
    @PostMapping("/requests/{id}/meeting/dismiss-change")
    public ResponseEntity<Void> dismissMeetingChange(@PathVariable Long id, @Valid @RequestBody MeetingDecisionBody body) {
        requestService.dismissMeetingChange(id, CurrentUser.require(), body.token());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/requests/{id}/no-show")
    public ResponseEntity<Void> noShow(@PathVariable Long id) {
        User me = CurrentUser.require();
        requestService.noShow(id, me);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/requests/{id}/deliver")
    public ResponseEntity<Void> deliverRequest(@PathVariable Long id) {
        User me = CurrentUser.require();
        requestService.deliver(id, me);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/requests/{id}/thank")
    public ResponseEntity<Void> thankRequest(@PathVariable Long id, @RequestBody(required = false) ThankBody body) {
        User me = CurrentUser.require();
        String message = body != null ? body.message() : null;
        requestService.thank(id, me, message);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/requests/{id}")
    public ResponseEntity<Void> deleteRequest(@PathVariable Long id) {
        User me = CurrentUser.require();
        requestService.delete(id, me);
        return ResponseEntity.noContent().build();
    }
}
