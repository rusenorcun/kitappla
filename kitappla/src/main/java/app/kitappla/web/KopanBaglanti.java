package app.kitappla.web;

import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.util.DisconnectedClientHelper;

import java.io.IOException;
import java.util.Arrays;

/**
 * İstemcinin bağlantıyı kapatmasından (sayfa değişti, sekme kapandı, uygulama arka plana geçti) doğan hataları tanır.
 * <p>
 * Canlı akışta (SSE) her sayfa geçişi böyle bir kopuş üretir. Hata sayılırsa her biri tam yığın iziyle ERROR olarak
 * günlüğe yazılır ve gerçek hatalar arada kaybolur. {@code GlobalExceptionHandler} kopuşları bununla ayıklar; ayrı bir
 * {@code @ControllerAdvice} olarak aynı öncelikteki genel işleyicinin ardında kalıyor, hiç çağrılmıyordu.
 */
public final class KopanBaglanti {

    /** Kopuşu DEBUG düzeyinde kaydeder. */
    private static final DisconnectedClientHelper ISTEMCI = new DisconnectedClientHelper(KopanBaglanti.class.getName());

    private KopanBaglanti() {}

    public static boolean mi(Exception ex) {
        return ex instanceof AsyncRequestNotUsableException
                || ISTEMCI.checkAndLogClientDisconnectedException(ex)
                || yanitYazilamadi(ex);
    }

    /**
     * Spring kopuşu İngilizce hata metninden tanır; metin işletim sisteminin dilindedir (Türkçe Windows'ta
     * "Kurulan bir bağlantı ... iptal edildi"). Yanıtı istemciye yazarken Tomcat'in soketinde çıkan hata da kopuştur.
     */
    private static boolean yanitYazilamadi(Exception ex) {
        return ex instanceof IOException && Arrays.stream(ex.getStackTrace())
                .anyMatch(k -> k.getClassName().startsWith("org.apache.tomcat.util.net.") && k.getMethodName().equals("doWrite"));
    }
}
