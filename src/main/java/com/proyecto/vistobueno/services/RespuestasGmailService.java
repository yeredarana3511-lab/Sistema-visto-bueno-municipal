package com.proyecto.vistobueno.services;

import com.proyecto.vistobueno.dto.OficioResumenDTO;
import com.proyecto.vistobueno.entities.Oficio;
import jakarta.mail.FetchProfile;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.search.AndTerm;
import jakarta.mail.search.FromStringTerm;
import jakarta.mail.search.SubjectTerm;
import jakarta.mail.search.OrTerm;
import jakarta.mail.search.SearchTerm;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class RespuestasGmailService {

    private static final Pattern FOLIO_EN_ASUNTO = Pattern.compile(
            "\\[([^\\[\\]]+)\\]|(?<![\\p{L}\\d-])([\\p{L}\\d]+-\\d{4}-\\d+)(?![\\p{L}\\d-])");
    private static final Pattern DICTAMEN_POR_CORREO = Pattern.compile(
            "(?i)^Dictamen (APROBADO|RECHAZADO) - Oficio \\[([^\\[\\]]+)] \\[Ref:([a-f0-9-]{36})]$");
    private static final ZoneId ZONA_TONALA = ZoneId.of("America/Mexico_City");
    private static final int LIMITE_MENSAJES = 30;
    private static final int LIMITE_TEXTO = 4000;

    private final String cuenta;
    private final String clave;

    public RespuestasGmailService(@Value("${oficios.gmail.respuestas.cuenta:}") String cuenta,
                                 @Value("${oficios.gmail.respuestas.clave:}") String clave,
                                 @Value("${spring.mail.username:}") String cuentaEnvio,
                                 @Value("${spring.mail.password:}") String claveEnvio) {
        boolean usarCuentaDeEnvio = cuenta.isBlank() && clave.isBlank()
                && cuentaEnvio.trim().toLowerCase(Locale.ROOT).endsWith("@gmail.com");
        this.cuenta = (usarCuentaDeEnvio ? cuentaEnvio : cuenta).trim();
        this.clave = (usarCuentaDeEnvio ? claveEnvio : clave).replace(" ", "").trim();
    }

    public boolean estaConfigurado() {
        return !cuenta.isBlank() && !clave.isBlank();
    }

    public String correoParaRespuestas() {
        return estaConfigurado() ? cuenta : null;
    }

    public List<RespuestaCorreo> consultar(List<OficioResumenDTO> oficios) throws MessagingException, IOException {
        return consultar(oficios, false);
    }

    List<RespuestaCorreo> consultarDictamenes(List<OficioResumenDTO> oficios) throws MessagingException, IOException {
        return consultar(oficios, true);
    }

    private List<RespuestaCorreo> consultar(List<OficioResumenDTO> oficios, boolean soloDictamenes)
            throws MessagingException, IOException {
        Map<String, Oficio> porFolio = new HashMap<>();
        Map<String, Map<String, String>> foliosPorRemitente = new HashMap<>();
        for (OficioResumenDTO resumen : oficios) {
            Oficio oficio = resumen.getOficio();
            String folio = oficio.getFolioOficio();
            if (folio == null || oficio.getDependencia() == null) {
                continue;
            }
            porFolio.put(folio, oficio);
            String contacto = oficio.getDependencia().getCorreoContacto();
            for (String remitente : new String[]{contacto, oficio.getEmailDestino()}) {
                if (remitente != null && !remitente.isBlank()) {
                    foliosPorRemitente.computeIfAbsent(normalizar(remitente), correo -> new HashMap<>())
                            .put(normalizar(folio), folio);
                }
            }
        }
        if (!estaConfigurado() || foliosPorRemitente.isEmpty()) {
            return List.of();
        }

        Properties propiedades = new Properties();
        propiedades.setProperty("mail.imaps.connectiontimeout", "5000");
        propiedades.setProperty("mail.imaps.timeout", "5000");
        propiedades.setProperty("mail.imaps.writetimeout", "5000");
        propiedades.setProperty("mail.imaps.ssl.checkserveridentity", "true");
        SearchTerm[] remitentes = foliosPorRemitente.keySet().stream()
                .map(FromStringTerm::new)
                .toArray(SearchTerm[]::new);

        try (Store store = Session.getInstance(propiedades).getStore("imaps")) {
            store.connect("imap.gmail.com", cuenta, clave);
            Folder entrada = store.getFolder("INBOX");
            entrada.open(Folder.READ_ONLY);
            try {
                SearchTerm consulta = new OrTerm(remitentes);
                if (soloDictamenes) {
                    consulta = new AndTerm(consulta, new SubjectTerm("Dictamen "));
                }
                Message[] mensajes = entrada.search(consulta);
                Arrays.sort(mensajes, Comparator.comparingInt(Message::getMessageNumber).reversed());
                FetchProfile encabezados = new FetchProfile();
                encabezados.add(FetchProfile.Item.ENVELOPE);
                List<RespuestaCorreo> respuestas = new ArrayList<>();
                for (int i = 0; i < mensajes.length && respuestas.size() < LIMITE_MENSAJES; i += 50) {
                    Message[] lote = Arrays.copyOfRange(mensajes, i, Math.min(i + 50, mensajes.length));
                    entrada.fetch(lote, encabezados);
                    for (Message mensaje : lote) {
                        RespuestaCorreo respuesta = leerRespuesta(mensaje, foliosPorRemitente);
                        if (respuesta != null && (!soloDictamenes
                                || respuesta.dictamenPara(porFolio.get(respuesta.folio())) != null)) {
                            respuestas.add(respuesta);
                            if (respuestas.size() == LIMITE_MENSAJES) {
                                break;
                            }
                        }
                    }
                }
                return respuestas;
            } finally {
                entrada.close(false);
            }
        }
    }

    private RespuestaCorreo leerRespuesta(Message mensaje, Map<String, Map<String, String>> foliosPorRemitente)
            throws MessagingException, IOException {
        String asunto = mensaje.getSubject();
        if (asunto == null || asunto.startsWith("H. Ayuntamiento de Tonalá - Oficio [") || mensaje.getFrom() == null) {
            return null;
        }
        for (var direccion : mensaje.getFrom()) {
            if (direccion instanceof InternetAddress remitente) {
                Map<String, String> folios = foliosPorRemitente.get(normalizar(remitente.getAddress()));
                if (folios == null) {
                    continue;
                }
                Matcher referencias = FOLIO_EN_ASUNTO.matcher(asunto);
                while (referencias.find()) {
                    String referencia = referencias.group(1) != null ? referencias.group(1) : referencias.group(2);
                    String folio = folios.get(normalizar(referencia));
                    if (folio != null) {
                        var fecha = mensaje.getReceivedDate();
                        LocalDateTime fechaLocal = fecha == null ? null
                                : LocalDateTime.ofInstant(fecha.toInstant(), ZONA_TONALA);
                        return new RespuestaCorreo(folio, remitente.getAddress(), asunto, fechaLocal, leerTexto(mensaje));
                    }
                }
            }
        }
        return null;
    }

    private String leerTexto(Part parte) throws MessagingException, IOException {
        if (Part.ATTACHMENT.equalsIgnoreCase(parte.getDisposition())) {
            return "";
        }
        if (parte.isMimeType("text/plain")) {
            String texto = parte.getContent().toString().strip();
            return texto.length() > LIMITE_TEXTO ? texto.substring(0, LIMITE_TEXTO) + "…" : texto;
        }
        if (parte.isMimeType("multipart/*") && parte.getContent() instanceof Multipart partes) {
            for (int i = 0; i < partes.getCount(); i++) {
                String texto = leerTexto(partes.getBodyPart(i));
                if (!texto.isBlank()) {
                    return texto;
                }
            }
        }
        return "";
    }

    private static String normalizar(String texto) {
        return texto.trim().toLowerCase(Locale.ROOT);
    }

    public record RespuestaCorreo(String folio, String remitente, String asunto, LocalDateTime fecha, String texto) {
        public String asuntoVisible() {
            Matcher datos = DICTAMEN_POR_CORREO.matcher(asunto);
            return datos.matches() ? "Dictamen " + datos.group(1) + " - Oficio [" + datos.group(2) + "]" : asunto;
        }

        String dictamenPara(Oficio oficio) {
            Matcher datos = DICTAMEN_POR_CORREO.matcher(asunto);
            if (!datos.matches() || oficio == null || oficio.getTokenRespuestaCorreo() == null || oficio.getEmailDestino() == null
                    || !normalizar(remitente).equals(normalizar(oficio.getEmailDestino()))
                    || !folio.equals(oficio.getFolioOficio()) || !folio.equals(datos.group(2))
                    || !oficio.getTokenRespuestaCorreo().equals(datos.group(3))) {
                return null;
            }
            return datos.group(1).toUpperCase(Locale.ROOT);
        }
    }
}
