package app.kitappla.api.v1;

import java.util.Map;
import app.kitappla.api.dto.ApiDtoMapper;
import app.kitappla.api.dto.ChatMessageDto;
import app.kitappla.api.dto.ConversationDto;
import app.kitappla.api.dto.SendMessageBody;
import app.kitappla.domain.Conversation;
import app.kitappla.domain.ConversationKind;
import app.kitappla.domain.Message;
import app.kitappla.domain.User;
import app.kitappla.security.CurrentUser;
import app.kitappla.service.MessageService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/conversations")
public class MessageApiController {

    private final MessageService messageService;
    private final app.kitappla.service.EngelService engeller;
    private final app.kitappla.config.Marka marka;

    public MessageApiController(MessageService messageService, app.kitappla.config.Marka marka,
                                app.kitappla.service.EngelService engeller) {
        this.engeller = engeller;
        this.messageService = messageService;
        this.marka = marka;
    }

    @GetMapping
    public ResponseEntity<List<ConversationDto>> conversations() {
        User me = CurrentUser.require();

        List<Conversation> list = messageService.mine(me);
        Map<Long, Long> okunmamis = messageService.unreadCounts(list, me);
        Map<Long, Long> engellerim = engeller.engellediklerim(me).stream()
                .collect(java.util.stream.Collectors.toMap(e -> e.getBlocked().getId(), app.kitappla.domain.UserBlock::getId));
        List<ConversationDto> dtos = list.stream()
                .map(c -> ApiDtoMapper.toConversationDto(c, me, okunmamis.get(c.getId()),
                        c.isYonetimSohbeti() ? null : engellerim.get(c.other(me).getId()),
                        marka.destekAdi(), marka.destekKisaltma()))
                .toList();

        return ResponseEntity.ok(dtos);
    }

    @GetMapping("/open/{kind}/{refId}")
    public ResponseEntity<ConversationDto> openConversation(@PathVariable String kind, @PathVariable Long refId) {
        User me = CurrentUser.require();

        ConversationKind k = ConversationKind.valueOf(kind.trim().toUpperCase(java.util.Locale.ROOT));
        Conversation c = messageService.open(k, refId, me);
        long unread = messageService.unread(c, me);
        return ResponseEntity.ok(ApiDtoMapper.toConversationDto(c, me, unread,
                engeller.engelim(me, c).map(app.kitappla.domain.UserBlock::getId).orElse(null), marka.destekAdi(), marka.destekKisaltma()));
    }

    @GetMapping("/{id}/messages")
    public ResponseEntity<List<ChatMessageDto>> messages(@PathVariable Long id) {
        User me = CurrentUser.require();

        Conversation c = messageService.require(id, me);
        messageService.markRead(c, me);

        // Şikâyet sohbetinde yöneticinin gerçek adı şikâyet edene gösterilmez (web ile aynı)
        boolean maskele = c.isYonetimSohbeti() && !me.isAdmin();

        List<Message> msgs = messageService.messagesOf(c);
        List<ChatMessageDto> dtos = msgs.stream()
                .map(m -> ApiDtoMapper.toChatMessageDto(m, me, maskele, marka.destekAdi()))
                .toList();
        return ResponseEntity.ok(dtos);
    }

    @PostMapping("/{id}/messages")
    public ResponseEntity<ChatMessageDto> sendMessage(@PathVariable Long id, @Valid @RequestBody SendMessageBody body) {
        User me = CurrentUser.require();

        Message m = messageService.send(id, me, body.body());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiDtoMapper.toChatMessageDto(m, me));
    }
}
