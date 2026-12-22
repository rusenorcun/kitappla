package app.kitappla.service;

import app.kitappla.domain.*;
import app.kitappla.repo.BookRequestRepository;
import app.kitappla.repo.ClaimRepository;
import app.kitappla.repo.SwapOfferRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/**
 * Yaklaşan buluşmalar için hatırlatma bildirimi gönderir.
 * <p>
 * Her buluşma yalnızca bir kez hatırlatılır ({@code meeting.remindedAt}).
 * Görev sık çalışır ama yalnızca eşiğe girmiş ve hatırlatılmamış kayıtları
 * sorgular; boş geçen turlar veritabanına neredeyse hiç yük bindirmez.
 */
@Service
public class ReminderService {

    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);

    private final ClaimRepository claims;
    private final BookRequestRepository requests;
    private final SwapOfferRepository offers;
    private final NotificationService notifications;
    private final MeetingService meetings;
    private final Duration onceden;

    public ReminderService(ClaimRepository claims, BookRequestRepository requests,
                           SwapOfferRepository offers, NotificationService notifications,
                           MeetingService meetings,
                           @Value("${kitappla.reminder.hours-before:3}") int saatOnce) {
        this.claims = claims;
        this.requests = requests;
        this.offers = offers;
        this.notifications = notifications;
        this.meetings = meetings;
        this.onceden = Duration.ofHours(saatOnce);
    }

    /** Varsayılan olarak 10 dakikada bir. */
    @Scheduled(fixedDelayString = "${kitappla.reminder.interval-ms:600000}",
               initialDelayString = "${kitappla.reminder.initial-delay-ms:60000}")
    @Transactional   // sendDue() aynı nesneden çağrıldığı için kendi işareti burada etkisiz kalır
    public void hatirlat() {
        int gonderilen = sendDue();
        if (gonderilen > 0) log.info("{} buluşma hatırlatması gönderildi.", gonderilen);
    }

    /** Zamanı gelen hatırlatmaları gönderir; gönderilen bildirim sayısını döndürür. */
    @Transactional
    public int sendDue() {
        Instant simdi = Instant.now();
        Instant esik = simdi.plus(onceden);
        int n = 0;

        for (Claim c : claims.findYaklasanBulusmalar(ClaimStatus.ARRANGED, simdi, esik)) {
            String metin = "\"" + c.getDonation().getBook().getTitle() + "\" buluşman yaklaşıyor: "
                    + ozet(c.getMeeting());
            notifications.notify(c.getStudent(), "bulusma_hatirlatma", metin, "/aldiklarim");
            notifications.notify(c.getDonation().getDonor(), "bulusma_hatirlatma", metin, "/bagislarim");
            c.getMeeting().setRemindedAt(simdi);
            claims.save(c);
            n += 2;
        }

        for (BookRequest r : requests.findYaklasanBulusmalar(RequestStatus.ARRANGED, simdi, esik)) {
            String metin = "\"" + r.getBook().getTitle() + "\" buluşman yaklaşıyor: "
                    + ozet(r.getMeeting());
            notifications.notify(r.getStudent(), "bulusma_hatirlatma", metin, "/isteklerim");
            if (r.getFulfilledBy() != null)
                notifications.notify(r.getFulfilledBy(), "bulusma_hatirlatma", metin, "/karsiladiklarim");
            r.getMeeting().setRemindedAt(simdi);
            requests.save(r);
            n += 2;
        }

        for (SwapOffer o : offers.findYaklasanBulusmalar(OfferStatus.ACCEPTED, simdi, esik)) {
            String metin = "Takas buluşman yaklaşıyor: " + ozet(o.getMeeting());
            notifications.notify(o.getFromUser(), "bulusma_hatirlatma", metin, "/takas/teklifler/" + o.getId());
            notifications.notify(o.getToUser(), "bulusma_hatirlatma", metin, "/takas/teklifler/" + o.getId());
            o.getMeeting().setRemindedAt(simdi);
            offers.save(o);
            n += 2;
        }

        return n;
    }

    private String ozet(Meeting m) {
        return meetings.summary(m) + (m.isConfirmed() ? "" : ". Buluşma henüz onaylanmadı.");
    }
}
