package com.proyecto.vistobueno.services;

import com.proyecto.vistobueno.dto.OficioResumenDTO;
import com.proyecto.vistobueno.entities.Dependencia;
import com.proyecto.vistobueno.entities.Oficio;
import com.proyecto.vistobueno.entities.SolicitudOficio;
import com.proyecto.vistobueno.repositories.DependenciaRepository;
import com.proyecto.vistobueno.repositories.DiaInhabilRepository;
import com.proyecto.vistobueno.repositories.OficioRepository;
import com.proyecto.vistobueno.repositories.SolicitudOficioRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import jakarta.mail.internet.MimeMessage;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Service
public class OficioService {

    private static final Logger log = LoggerFactory.getLogger(OficioService.class);

    @Autowired
    private OficioRepository oficioRepository;

    @Autowired
    private JavaMailSender mailSender;

    @Autowired
    private EnlaceDictamenService enlacesDictamen;

    @Autowired
    private DependenciaRepository dependenciaRepository;

    @Autowired(required = false)
    private EmailMultiAccountService emailMultiAccountService;

    @Autowired
    private RespuestasGmailService respuestasGmailService;

    @Autowired
    private SolicitudOficioRepository solicitudOficioRepository;

    @Autowired(required = false)
    private com.proyecto.vistobueno.repositories.SolicitudRepository solicitudRepository;

    @Autowired(required = false)
    private ConfiguracionInstitucionalService configService;

    @Autowired(required = false)
    private DiaInhabilRepository diaInhabilRepository;

    @Value("${spring.mail.username:padronlicenciastonala@gmail.com}")
    private String correoRemitente = "padronlicenciastonala@gmail.com";

    private static String encabezadoLogosCorreo() {
        return """
                <table role="presentation" width="100%" style="background:#fff;border-bottom:2px solid #c59b27;">
                  <tr>
                    <td align="left" style="padding:10px 16px;">
                      <img src="cid:escudoTonala" alt="Escudo de Tonalá" height="44" style="height:44px;width:auto;display:block;">
                    </td>
                    <td align="right" style="padding:10px 16px;">
                      <img src="cid:logoTonala" alt="Gobierno de Tonalá" height="44" style="height:44px;width:auto;display:block;">
                    </td>
                  </tr>
                </table>
                """;
    }

    private static String enlaceRespuestaPorCorreo(String correo, String folio, String sentido, String referencia) {
        if (correo == null) {
            return "";
        }
        String asunto = "Dictamen " + sentido + " - Oficio [" + folio + "] [Ref:" + referencia + "]";
        String cuerpo = "Sentido del dictamen: " + sentido + "\r\nNúmero de oficio de respuesta: \r\nObservaciones: ";
        return org.springframework.web.util.HtmlUtils.htmlEscape("mailto:" + correo + "?subject="
                + codificarComponenteCorreo(asunto) + "&body=" + codificarComponenteCorreo(cuerpo));
    }

    private static String codificarComponenteCorreo(String texto) {
        return java.net.URLEncoder.encode(texto, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
    }

    // --- MÉTODOS DE LÓGICA DE NEGOCIO ---

    /**
     * Calcula los días hábiles transcurridos entre dos fechas (omite sábados, domingos y días inhábiles oficiales).
     */
    public long calcularDiasHabiles(LocalDate fechaInicio, LocalDate fechaFin) {
        if (fechaInicio == null || fechaFin == null || fechaInicio.isAfter(fechaFin)) {
            return 0;
        }

        long diasHabiles = 0;
        LocalDate fechaIterador = fechaInicio;

        while (!fechaIterador.isAfter(fechaFin)) {
            DayOfWeek dia = fechaIterador.getDayOfWeek();
            boolean esFinDeSemana = (dia == DayOfWeek.SATURDAY || dia == DayOfWeek.SUNDAY);
            boolean esDiaInhabilRegistrado = (diaInhabilRepository != null && diaInhabilRepository.existsById(fechaIterador));

            if (!esFinDeSemana && !esDiaInhabilRegistrado) {
                diasHabiles++;
            }
            fechaIterador = fechaIterador.plusDays(1);
        }

        return diasHabiles;
    }

    /**
     * Determina el color del semáforo basado en los días hábiles transcurridos:
     * - Verde: 1-20 días
     * - Amarillo: 21-29 días
     * - Rojo: 30-37 días
     * - Morado: 38+ días
     */
    public String determinarColorSemaforo(long diasHabiles) {
        if (diasHabiles >= 1 && diasHabiles <= 20) {
            return "VERDE";
        } else if (diasHabiles >= 21 && diasHabiles <= 29) {
            return "AMARILLO";
        } else if (diasHabiles >= 30 && diasHabiles <= 37) {
            return "ROJO";
        } else if (diasHabiles >= 38) {
            return "MORADO";
        } else {
            return "SIN_ESTADO";
        }
    }

    /**
     * Retorna la clase CSS correspondiente para el color de semáforo.
     */
    public String obtenerClaseCssSemaforo(String color) {
        if (color == null) return "bg-secondary text-white";
        return switch (color.toUpperCase()) {
            case "VERDE" -> "bg-success text-white";
            case "AMARILLO" -> "bg-warning text-dark";
            case "ROJO" -> "bg-danger text-white";
            case "MORADO" -> "semaforo-morado text-white";
            default -> "bg-secondary text-white";
        };
    }

    /**
     * Envía un correo electrónico profesional con formato institucional del Gobierno de Tonalá
     * (Integración Gmail / JavaMailSender en formato HTML).
     */
    public boolean enviarCorreoOficio(String destinatario, String folioOficio, String contenidoDocumento) {
        return enviarCorreoOficio(destinatario, folioOficio, contenidoDocumento, null);
    }

    private boolean enviarCorreoOficio(String destinatario, String folioOficio, String contenidoDocumento, String referencia) {
        if (destinatario == null || destinatario.trim().isEmpty()) {
            return false;
        }
        try {
            // Buscar datos complementarios del oficio y solicitud vinculada
            String folioSolicitudTexto = "SOL-TRÁMITE";
            String razonSocialTexto = "Establecimiento Solicitante";
            String nombreDepTexto = "Dependencia Municipal";

            try {
                Optional<Oficio> ofOpt = oficioRepository.findByFolioOficio(folioOficio);
                if (ofOpt.isPresent()) {
                    Oficio of = ofOpt.get();
                    if (of.getDependencia() != null) {
                        nombreDepTexto = of.getDependencia().getNombre();
                    }
                    Optional<SolicitudOficio> vinculoOpt = solicitudOficioRepository.findFirstByOficioIdOrderByFolioSolicitudAsc(of.getId());
                    if (vinculoOpt.isPresent() && solicitudRepository != null) {
                        folioSolicitudTexto = vinculoOpt.get().getFolioSolicitud();
                        Optional<com.proyecto.vistobueno.entities.Solicitud> solOpt = solicitudRepository.findByFolioSolicitud(folioSolicitudTexto);
                        if (solOpt.isPresent() && solOpt.get().getEstablecimiento() != null) {
                            razonSocialTexto = solOpt.get().getEstablecimiento().getRazonSocial();
                        }
                    }
                }
            } catch (Exception ignored) {}

            String asunto = "H. Ayuntamiento de Tonalá - Oficio [" + folioOficio + "] para Solicitud [" + folioSolicitudTexto + "]";
            String dirNombre = (configService != null) ? configService.getNombreDirector() : "Lic. Roberto Carlos Morales Gómez";
            String dirCargo = (configService != null) ? configService.getCargoDirector() : "Director de Padrón, Licencias y Visto Bueno Municipal";

            String correoRespuesta = respuestasGmailService.correoParaRespuestas();
            String urlAprobar = enlaceRespuestaPorCorreo(correoRespuesta, folioOficio, "APROBADO", referencia);
            String urlDenegar = enlaceRespuestaPorCorreo(correoRespuesta, folioOficio, "RECHAZADO", referencia);

            String seccionDictamen = correoRespuesta == null || referencia == null
                    ? "<p>Para emitir su dictamen, responda a este correo conservando el folio en el asunto. "
                        + "Indique APROBADO o RECHAZADO y adjunte su oficio de respuesta si corresponde.</p>"
                    : "<div style=\"background-color: #f8fafc; border: 2px solid #822828; border-radius: 8px; padding: 22px 18px; margin: 24px 0; text-align: center;\">"
                    + "<h3 style=\"color: #822828; margin: 0 0 6px 0; font-size: 16px; font-weight: bold; letter-spacing: 0.5px;\">🏛️ EMISIÓN DE DICTAMEN OFICIAL DE LA DEPENDENCIA</h3>"
                    + "<p style=\"font-size: 13px; color: #495057; margin: 0 0 16px 0;\">Elija el sentido del dictamen para preparar un correo de respuesta. Revise los datos y envíelo a Padrón y Licencias:</p>"
                    + "<table style=\"width: 100%; border-collapse: separate; border-spacing: 14px 0; margin: 0 auto;\">"
                    + "<tr>"
                    + "<td style=\"width: 50%; vertical-align: top; text-align: center;\">"
                    + "<a href=\"" + urlAprobar + "\" style=\"display: block; background-color: #ffffff; border: 3px solid #198754; border-radius: 8px; padding: 16px 10px; text-decoration: none; color: #198754; box-shadow: 0 3px 6px rgba(25,135,84,0.12);\">"
                    + "<div style=\"font-size: 28px; line-height: 1; margin-bottom: 6px; color: #198754;\">☑</div>"
                    + "<div style=\"font-size: 15px; font-weight: bold; color: #198754; text-transform: uppercase;\">APROBAR</div>"
                    + "<div style=\"font-size: 12px; font-weight: 600; color: #198754; margin-top: 3px;\">DICTAMEN FAVORABLE</div>"
                    + "<div style=\"font-size: 11px; color: #6c757d; margin-top: 5px; font-weight: normal;\">Redactar respuesta favorable</div>"
                    + "</a>"
                    + "</td>"
                    + "<td style=\"width: 50%; vertical-align: top; text-align: center;\">"
                    + "<a href=\"" + urlDenegar + "\" style=\"display: block; background-color: #ffffff; border: 3px solid #dc3545; border-radius: 8px; padding: 16px 10px; text-decoration: none; color: #dc3545; box-shadow: 0 3px 6px rgba(220,53,69,0.12);\">"
                    + "<div style=\"font-size: 28px; line-height: 1; margin-bottom: 6px; color: #dc3545;\">☒</div>"
                    + "<div style=\"font-size: 15px; font-weight: bold; color: #dc3545; text-transform: uppercase;\">RECHAZAR</div>"
                    + "<div style=\"font-size: 12px; font-weight: 600; color: #dc3545; margin-top: 3px;\">DICTAMEN NO FAVORABLE</div>"
                    + "<div style=\"font-size: 11px; color: #6c757d; margin-top: 5px; font-weight: normal;\">Redactar respuesta no favorable</div>"
                    + "</a>"
                    + "</td>"
                    + "</tr>"
                    + "</table>"
                    + "<div style=\"margin-top: 14px; font-size: 11px; color: #6c757d;\">Conserve el asunto completo al enviar el borrador para que el sistema vincule su dictamen. Puede añadir el número de oficio y sus observaciones. Si el borrador no abre, use Responder en Gmail para que el equipo revise su respuesta.</div>"
                    + "</div>";

            String htmlBody = "<div style=\"font-family: 'Segoe UI', Arial, sans-serif; max-width: 680px; margin: 0 auto; border: 2px solid #822828; border-radius: 6px; overflow: hidden; background: #ffffff;\">"
                    + encabezadoLogosCorreo()
                    + "<div style=\"background-color: #822828; color: #ffffff; padding: 16px 24px; text-align: center;\">"
                    + "<h2 style=\"margin: 0; font-size: 20px; letter-spacing: 1px;\">GOBIERNO DE TONALÁ, JALISCO</h2>"
                    + "<p style=\"margin: 4px 0 0; font-size: 13px; color: #f8fafc;\">COORDINACIÓN DE PADRÓN, LICENCIAS Y VISTO BUENO MUNICIPAL</p>"
                    + "</div>"
                    + "<div style=\"padding: 24px; color: #212529; line-height: 1.6;\">"
                    + "<div style=\"background: #f8f9fa; border-left: 4px solid #822828; padding: 12px 16px; margin-bottom: 18px;\">"
                    + "<table style=\"width: 100%; border-collapse: collapse; font-size: 13px;\">"
                    + "<tr><td style=\"width: 44%; padding: 3px 0; color: #555;\"><strong>FOLIO DE OFICIO OFICIAL:</strong></td><td style=\"padding: 3px 0; font-weight: bold; color: #822828; font-size: 15px;\">" + folioOficio + "</td></tr>"
                    + "<tr><td style=\"padding: 3px 0; color: #555;\"><strong>EXPEDIENTE / SOLICITUD:</strong></td><td style=\"padding: 3px 0; font-weight: bold; color: #212529;\">" + folioSolicitudTexto + "</td></tr>"
                    + "<tr><td style=\"padding: 3px 0; color: #555;\"><strong>DEPENDENCIA DESTINATARIA:</strong></td><td style=\"padding: 3px 0; color: #212529;\">" + nombreDepTexto + "</td></tr>"
                    + "<tr><td style=\"padding: 3px 0; color: #555;\"><strong>ESTABLECIMIENTO SOLICITANTE:</strong></td><td style=\"padding: 3px 0; color: #212529;\">" + razonSocialTexto + "</td></tr>"
                    + "</table>"
                    + "</div>"
                    + "<div style=\"background: #ffffff; border: 1px solid #dee2e6; border-radius: 4px; padding: 16px; margin: 15px 0;\">"
                    + contenidoDocumento
                    + "</div>"
                    + seccionDictamen
                    + "<div style=\"text-align: center; margin-top: 30px; border-top: 1px dashed #dee2e6; padding-top: 18px;\">"
                    + "<p style=\"margin: 0 0 4px; font-weight: bold; font-size: 12px; color: #495057;\">ATENTAMENTE</p>"
                    + "<img src=\"cid:firmaDirector\" alt=\"Firma Digital Oficial\" style=\"max-height: 70px; width: auto; margin: 4px 0;\" />"
                    + "<p style=\"margin: 4px 0 0; font-weight: bold; color: #212529; font-size: 13px;\">" + dirNombre + "</p>"
                    + "<p style=\"margin: 2px 0 0; font-size: 11px; color: #6c757d;\">" + dirCargo + "</p>"
                    + "<p style=\"margin: 2px 0 0; font-size: 10px; color: #822828; font-weight: 600;\">H. AYUNTAMIENTO CONSTITUCIONAL DE TONALÁ, JALISCO</p>"
                    + "</div>"
                    + "<div style=\"background-color: #f8f9fa; border-left: 4px solid #c59b27; padding: 10px; margin-top: 20px; font-size: 11px; color: #6c757d;\">"
                    + "<strong>Aviso Legal Institucional:</strong> Documento oficial emitido a través del Sistema de Visto Bueno Municipal del H. Ayuntamiento Constitucional de Tonalá, Jalisco. La confirmación de aceptación en el servidor de correo Gmail no garantiza la entrega ni la lectura final por parte del destinatario."
                    + "</div>"
                    + "</div>"
                    + "<div style=\"background-color: #212529; color: #ffffff; padding: 12px; text-align: center; font-size: 11px;\">"
                    + "H. Ayuntamiento Constitucional de Tonalá, Jalisco &bull; Calle Hidalgo #21, Tonalá Centro &bull; Tel. (33) 3586 6000"
                    + "</div>"
                    + "</div>";

            // Preparar recursos de imágenes inline
            Map<String, org.springframework.core.io.Resource> inlineMap = new HashMap<>();
            org.springframework.core.io.ClassPathResource logoRes = new org.springframework.core.io.ClassPathResource("static/images/logo-tonala.png");
            if (logoRes.exists()) inlineMap.put("logoTonala", logoRes);
            var escudoRes = new org.springframework.core.io.ClassPathResource("static/images/escudo-tonala.png");
            if (escudoRes.exists()) inlineMap.put("escudoTonala", escudoRes);
            org.springframework.core.io.ClassPathResource firmaRes = new org.springframework.core.io.ClassPathResource("static/images/firma_director.png");
            if (firmaRes.exists() && (configService == null || configService.isFirmaActiva())) {
                inlineMap.put("firmaDirector", firmaRes);
            }

            // 1. Intentar envío con el servicio Multi-Cuenta (utiliza las credenciales de aplicación de Google)
            if (emailMultiAccountService != null) {
                boolean enviado = emailMultiAccountService.enviarCorreoHtml(destinatario, asunto, htmlBody, inlineMap, correoRespuesta);
                if (enviado) {
                    log.info("Oficio {} enviado exitosamente a través de EmailMultiAccountService a {}", folioOficio, destinatario);
                    return true;
                }
            }

            // 2. Fallback estándar si emailMultiAccountService no estuviera disponible
            if (mailSender != null) {
                MimeMessage mimeMessage = mailSender.createMimeMessage();
                if (mimeMessage != null) {
                    MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, MimeMessageHelper.MULTIPART_MODE_RELATED, "UTF-8");
                    helper.setTo(destinatario);
                    if (correoRespuesta != null) {
                        helper.setReplyTo(correoRespuesta);
                    }
                    helper.setSubject(asunto);
                    String remitenteFinal = (correoRemitente != null && !correoRemitente.isBlank()) ? correoRemitente : "padronlicenciastonala@gmail.com";
                    helper.setFrom(remitenteFinal, "Gobierno de Tonalá - Visto Bueno");
                    helper.setText(htmlBody, true);
                    if (inlineMap.containsKey("escudoTonala")) helper.addInline("escudoTonala", inlineMap.get("escudoTonala"));
                    if (inlineMap.containsKey("logoTonala")) helper.addInline("logoTonala", inlineMap.get("logoTonala"));
                    if (inlineMap.containsKey("firmaDirector")) helper.addInline("firmaDirector", inlineMap.get("firmaDirector"));

                    mailSender.send(mimeMessage);
                    log.info("Oficio {} enviado exitosamente vía mailSender a: {}", folioOficio, destinatario);
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            log.warn("Aviso SMTP al enviar oficio a {}: {}. Verifique credenciales de Gmail en application.properties.", destinatario, e.getMessage());
            return false;
        }
    }

    /**
     * Envía la resolución oficial del dictamen (Aprobado o Rechazado) por correo electrónico.
     */
    public boolean enviarCorreoDictamen(String destinatario, String folioSolicitud, String razonSocial, String decision, String observaciones) {
        if (destinatario == null || destinatario.trim().isEmpty()) {
            return false;
        }
        try {
            String estado = "APROBADO".equalsIgnoreCase(decision) ? "EN_PROCESO" : "CERRADO";
            String enlace = enlacesDictamen.generar(folioSolicitud, estado);
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            if (mimeMessage != null) {
                MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, MimeMessageHelper.MULTIPART_MODE_RELATED, "UTF-8");
                helper.setTo(destinatario.trim());
                helper.setSubject("H. Ayuntamiento de Tonalá - Dictamen Oficial de Visto Bueno: " + folioSolicitud);
                helper.setFrom(correoRemitente, "Gobierno de Tonalá - Dictamen Oficial");

                String colorBadge = "APROBADO".equalsIgnoreCase(decision) ? "#198754" : "#dc3545";
                String decisionTexto = "APROBADO".equalsIgnoreCase(decision) ? "DICTAMEN FAVORABLE / APROBADO" : "DICTAMEN NO FAVORABLE / RECHAZADO";

                String dirNombre = (configService != null) ? configService.getNombreDirector() : "Lic. Roberto Carlos Morales Gómez";
                String dirCargo = (configService != null) ? configService.getCargoDirector() : "Director de Padrón, Licencias y Visto Bueno Municipal";

                String htmlBody = "<div style=\"font-family: 'Segoe UI', Arial, sans-serif; max-width: 680px; margin: 0 auto; border: 2px solid #822828; border-radius: 6px; overflow: hidden; background: #ffffff;\">"
                        + encabezadoLogosCorreo()
                        + "<div style=\"background-color: #822828; color: #ffffff; padding: 16px 24px; text-align: center;\">"
                        + "<h2 style=\"margin: 0; font-size: 20px; letter-spacing: 1px;\">GOBIERNO DE TONALÁ, JALISCO</h2>"
                        + "<p style=\"margin: 4px 0 0; font-size: 13px; color: #f8fafc;\">DIRECCIÓN DE PADRÓN, LICENCIAS Y VISTO BUENO MUNICIPAL</p>"
                        + "</div>"
                        + "<div style=\"padding: 24px; color: #212529; line-height: 1.6;\">"
                        + "<h3 style=\"color: #822828; margin-top: 0; border-bottom: 2px solid #e9ecef; padding-bottom: 8px;\">NOTIFICACIÓN OFICIAL DE RESOLUCIÓN</h3>"
                        + "<p>Por medio del presente, se hace de su conocimiento el resultado del análisis y evaluación técnica emitido por la Coordinación de Supervisión del H. Ayuntamiento de Tonalá:</p>"
                        + "<table style=\"width: 100%; border-collapse: collapse; margin: 15px 0; font-size: 14px;\">"
                        + "<tr style=\"background: #f8f9fa;\"><td style=\"padding: 8px 12px; font-weight: bold; width: 38%;\">Folio de Solicitud:</td><td style=\"padding: 8px 12px;\"><strong style=\"color: #822828; font-size: 15px;\">" + folioSolicitud + "</strong></td></tr>"
                        + "<tr><td style=\"padding: 8px 12px; font-weight: bold;\">Establecimiento:</td><td style=\"padding: 8px 12px;\">" + (razonSocial != null ? razonSocial : "Establecimiento Solicitante") + "</td></tr>"
                        + "<tr style=\"background: #f8f9fa;\"><td style=\"padding: 8px 12px; font-weight: bold;\">Sentido del Dictamen:</td><td style=\"padding: 8px 12px;\"><span style=\"display: inline-block; padding: 4px 12px; border-radius: 4px; font-weight: bold; color: #ffffff; background-color: " + colorBadge + ";\">" + decisionTexto + "</span></td></tr>"
                        + "<tr><td style=\"padding: 8px 12px; font-weight: bold;\">Observaciones Oficiales:</td><td style=\"padding: 8px 12px;\">" + (observaciones != null && !observaciones.isBlank() ? observaciones : "Sin observaciones adicionales.") + "</td></tr>"
                        + "<tr style=\"background: #f8f9fa;\"><td style=\"padding: 8px 12px; font-weight: bold;\">Fecha de Emisión:</td><td style=\"padding: 8px 12px;\">" + LocalDate.now() + "</td></tr>"
                        + "</table>"
                        + "<div style=\"text-align: center; margin: 25px 0 15px; background: #fff8e1; border: 1px solid #ffe082; padding: 15px; border-radius: 6px;\">"
                        + "<p style=\"margin: 0 0 10px; font-weight: bold; color: #822828; font-size: 13px;\">ACUSE OFICIAL DISPONIBLE PARA IMPRESIÓN</p>"
                        + "<a href=\"" + org.springframework.web.util.HtmlUtils.htmlEscape(enlace) + "\" style=\"background-color: #822828; color: #ffffff; padding: 12px 24px; text-decoration: none; border-radius: 4px; font-weight: bold; font-size: 14px; display: inline-block; box-shadow: 0 2px 4px rgba(0,0,0,0.15);\">"
                        + "🖨️ IMPRIMIR FORMATO OFICIAL DEL FOLIO"
                        + "</a>"
                        + "<div style=\"font-size: 11px; color: #6c757d; margin-top: 8px;\">El enlace permite abrir e imprimir este dictamen durante 30 días y no requiere iniciar sesión.</div>"
                        + "</div>"
                        + "<div style=\"text-align: center; margin-top: 30px; border-top: 1px dashed #dee2e6; padding-top: 18px;\">"
                        + "<p style=\"margin: 0 0 4px; font-weight: bold; font-size: 12px; color: #495057;\">ATENTAMENTE</p>"
                        + "<img src=\"cid:firmaDirector\" alt=\"Firma Digital Oficial\" style=\"max-height: 70px; width: auto; margin: 4px 0;\" />"
                        + "<p style=\"margin: 4px 0 0; font-weight: bold; color: #212529; font-size: 13px;\">" + dirNombre + "</p>"
                        + "<p style=\"margin: 2px 0 0; font-size: 11px; color: #6c757d;\">" + dirCargo + "</p>"
                        + "<p style=\"margin: 2px 0 0; font-size: 10px; color: #822828; font-weight: 600;\">H. AYUNTAMIENTO CONSTITUCIONAL DE TONALÁ, JALISCO</p>"
                        + "</div>"
                        + "<div style=\"background-color: #f8f9fa; border-left: 4px solid #c59b27; padding: 10px; margin-top: 20px; font-size: 11px; color: #6c757d;\">"
                        + "<strong>Aviso Legal Institucional:</strong> Notificación generada de conformidad con el Reglamento de Comercio y Servicios del Municipio de Tonalá, Jalisco. La confirmación de aceptación en el servidor de correo Gmail no garantiza la entrega ni la lectura final por parte del destinatario."
                        + "</div>"
                        + "</div>"
                        + "<div style=\"background-color: #212529; color: #ffffff; padding: 12px; text-align: center; font-size: 11px;\">"
                        + "H. Ayuntamiento Constitucional de Tonalá, Jalisco &bull; Calle Hidalgo #21, Tonalá Centro &bull; Tel. (33) 3586 6000"
                        + "</div>"
                        + "</div>";

                helper.setText(htmlBody, true);

                // Adjuntar imagen inline del logotipo oficial
                org.springframework.core.io.ClassPathResource logoRes = new org.springframework.core.io.ClassPathResource("static/images/logo-tonala.png");
                if (logoRes.exists()) {
                    try {
                        helper.addInline("logoTonala", logoRes, "image/png");
                    } catch (Exception ex) {
                        log.debug("Aviso al adjuntar logo inline: {}", ex.getMessage());
                    }
                }

                var escudoRes = new org.springframework.core.io.ClassPathResource("static/images/escudo-tonala.png");
                if (escudoRes.exists()) helper.addInline("escudoTonala", escudoRes, "image/png");

                // Adjuntar imagen inline de la firma digital oficial
                org.springframework.core.io.ClassPathResource firmaRes = new org.springframework.core.io.ClassPathResource("static/images/firma_director.png");
                if (firmaRes.exists() && (configService == null || configService.isFirmaActiva())) {
                    try {
                        helper.addInline("firmaDirector", firmaRes, "image/png");
                    } catch (Exception ex) {
                        log.debug("Aviso al adjuntar firma inline: {}", ex.getMessage());
                    }
                }

                // Preparar recursos de imágenes inline
                Map<String, org.springframework.core.io.Resource> inlineMap = new HashMap<>();
                if (logoRes.exists()) inlineMap.put("logoTonala", logoRes);
                if (escudoRes.exists()) inlineMap.put("escudoTonala", escudoRes);
                if (firmaRes.exists() && (configService == null || configService.isFirmaActiva())) {
                    inlineMap.put("firmaDirector", firmaRes);
                }

                // Intentar envío con EmailMultiAccountService
                if (emailMultiAccountService != null) {
                    boolean enviado = emailMultiAccountService.enviarCorreoHtml(destinatario.trim(), helper.getMimeMessage().getSubject(), htmlBody, inlineMap);
                    if (enviado) {
                        log.info("Dictamen de la solicitud {} enviado exitosamente a través de EmailMultiAccountService a: {}", folioSolicitud, destinatario);
                        return true;
                    }
                }

                mailSender.send(mimeMessage);
                log.info("Dictamen de la solicitud {} enviado exitosamente a: {}", folioSolicitud, destinatario);
                return true;
            } else {
                SimpleMailMessage mensaje = new SimpleMailMessage();
                mensaje.setTo(destinatario.trim());
                mensaje.setSubject("Dictamen Oficial de Visto Bueno: " + folioSolicitud);
                mensaje.setText("Folio: " + folioSolicitud + "\nResolución: " + decision + "\nObservaciones: " + observaciones
                        + "\n\nImprimir dictamen (disponible durante 30 días): " + enlace);
                mensaje.setFrom(correoRemitente);
                mailSender.send(mensaje);
                return true;
            }
        } catch (Exception e) {
            log.warn("Aviso SMTP al enviar dictamen a {}: {}. Verifique credenciales de Gmail en application.properties.", destinatario, e.getMessage());
            return false;
        }
    }

    /**
     * Genera un nuevo oficio en la base de datos y lo vincula a una solicitud.
     */
    @Transactional
    public Oficio generarYGuardarOficio(String folioSolicitud, Long dependenciaId, String contenido) {
        return generarYGuardarOficio(folioSolicitud, dependenciaId, contenido, null, LocalDate.now());
    }

    /**
     * Sobrecarga completa para guardar oficio con email de destino y fecha de conteo personalizada.
     */
    @Transactional
    public Oficio generarYGuardarOficio(String folioSolicitud, Long dependenciaId, String contenido,
                                       String emailDestino, LocalDate fechaInicioConteo) {
        Long usuarioCreadorId = solicitudRepository == null ? null
                : solicitudRepository.findByFolioSolicitud(folioSolicitud)
                        .map(com.proyecto.vistobueno.entities.Solicitud::getUsuarioCapturaId).orElse(null);
        return generarYGuardarOficio(folioSolicitud, dependenciaId, contenido, emailDestino, fechaInicioConteo, usuarioCreadorId);
    }

    @Transactional
    public Oficio generarYGuardarOficio(String folioSolicitud, Long dependenciaId, String contenido,
                                       String emailDestino, LocalDate fechaInicioConteo, Long usuarioCreadorId) {
        // 1. Buscar la dependencia a la que va dirigida
        Dependencia dependencia = dependenciaRepository.findById(dependenciaId)
                .orElseThrow(() -> new RuntimeException("Dependencia no encontrada con ID: " + dependenciaId));

        // 2. Incrementar secuencia y generar folio
        String folioGenerado = reservarFolioOficio(dependencia);

        // 3. Crear el objeto Oficio con los datos iniciales
        Oficio nuevoOficio = new Oficio();
        nuevoOficio.setFolioOficio(folioGenerado);
        nuevoOficio.setDependencia(dependencia);
        nuevoOficio.setContenidoDoc(contenido);
        nuevoOficio.setFechaGeneracion(LocalDateTime.now());
        nuevoOficio.setFechaInicioConteo(fechaInicioConteo != null ? fechaInicioConteo : LocalDate.now());
        nuevoOficio.setEstadoCierre(false);
        nuevoOficio.setEmailDestino(emailDestino);

        nuevoOficio.setUsuarioCreadorId(usuarioCreadorId);

        // Guardamos el oficio en la base de datos
        nuevoOficio = oficioRepository.save(nuevoOficio);

        // 4. Crear el vínculo en la tabla intermedia solicitud_oficio
        SolicitudOficio vinculo = new SolicitudOficio(folioSolicitud, nuevoOficio.getId());
        solicitudOficioRepository.save(vinculo);
        solicitudOficioRepository.flush();

        log.info("Oficio {} guardado y vinculado con Solicitud {}", folioGenerado, folioSolicitud);

        // 5. Enviar correo de notificación si se especificó destinatario
        if (emailDestino != null && !emailDestino.isBlank()
                && enviarOficioConReferencia(nuevoOficio, emailDestino.trim())) {
            nuevoOficio.setFechaEnvio(LocalDateTime.now());
            nuevoOficio = oficioRepository.save(nuevoOficio);
        }

        return nuevoOficio;
    }

    /**
     * Permite agrupar múltiples solicitudes compatibles en un solo oficio dirigido a una dependencia.
     */
    @Transactional
    public Oficio generarYGuardarOficioAgrupado(List<String> foliosSolicitudes, Long dependenciaId, String contenido,
                                               String emailDestino, LocalDate fechaInicioConteo) {
        Dependencia dependencia = dependenciaRepository.findById(dependenciaId)
                .orElseThrow(() -> new RuntimeException("Dependencia no encontrada con ID: " + dependenciaId));

        String folioGenerado = reservarFolioOficio(dependencia);

        Oficio nuevoOficio = new Oficio();
        nuevoOficio.setFolioOficio(folioGenerado);
        nuevoOficio.setDependencia(dependencia);
        nuevoOficio.setContenidoDoc(contenido);
        nuevoOficio.setFechaGeneracion(LocalDateTime.now());
        nuevoOficio.setFechaInicioConteo(fechaInicioConteo != null ? fechaInicioConteo : LocalDate.now());
        nuevoOficio.setEstadoCierre(false);
        nuevoOficio.setEmailDestino(emailDestino);

        nuevoOficio = oficioRepository.save(nuevoOficio);

        for (String folio : foliosSolicitudes) {
            if (folio != null && !folio.isBlank()) {
                solicitudOficioRepository.save(new SolicitudOficio(folio.trim(), nuevoOficio.getId()));
            }
        }

        if (emailDestino != null && !emailDestino.isBlank()
                && enviarOficioConReferencia(nuevoOficio, emailDestino.trim())) {
            nuevoOficio.setFechaEnvio(LocalDateTime.now());
            nuevoOficio = oficioRepository.save(nuevoOficio);
        }

        return nuevoOficio;
    }

    /**
     * Registra la respuesta formal recibida de una dependencia (con sentido del dictamen) y opcionalmente cierra el oficio.
     */
    @Transactional
    public Oficio registrarRespuesta(Long oficioId, String numeroRespuesta, String observaciones, boolean cerrarOficio, String sentidoRespuesta) {
        Oficio oficio = oficioRepository.findById(oficioId)
                .orElseThrow(() -> new RuntimeException("Oficio no encontrado con ID: " + oficioId));

        oficio.setNumeroRespuesta(numeroRespuesta);
        oficio.setObservacionesRespuesta(observaciones);
        oficio.setFechaRespuesta(LocalDateTime.now());
        oficio.setSentidoRespuesta((sentidoRespuesta != null && !sentidoRespuesta.isBlank()) ? sentidoRespuesta.toUpperCase() : "APROBADO");

        if (cerrarOficio) {
            oficio.setEstadoCierre(true);
            oficio.setFechaCierre(LocalDateTime.now());
        }

        return oficioRepository.save(oficio);
    }

    @Transactional
    public Oficio registrarRespuesta(Long oficioId, String numeroRespuesta, String observaciones, boolean cerrarOficio) {
        return registrarRespuesta(oficioId, numeroRespuesta, observaciones, cerrarOficio, "APROBADO");
    }

    /**
     * Genera y despacha simultáneamente oficios a las 3 dependencias oficiales:
     * 1. Ecología
     * 2. Inspección y Reglamentos
     * 3. Protección Civil y Bomberos
     */
    @Transactional
    public List<Oficio> generarYEnviarATresDependencias(String folioSolicitud,
                                                       String emailEco,
                                                       String emailIns,
                                                       String emailPC,
                                                       String contenidoPersonalizado,
                                                       LocalDate fechaInicio) {
        List<Oficio> generated = new ArrayList<>();
        List<Dependencia> dependencias = dependenciaRepository.findAll();
        LocalDate inicio = (fechaInicio != null) ? fechaInicio : LocalDate.now();

        for (Dependencia dep : dependencias) {
            String emailDestino = null;
            String nombreLower = dep.getNombre().toLowerCase();
            if (nombreLower.contains("ecol")) {
                emailDestino = (emailEco != null && !emailEco.isBlank()) ? emailEco.trim() : dep.getCorreoContacto();
            } else if (nombreLower.contains("regla") || nombreLower.contains("inspec")) {
                emailDestino = (emailIns != null && !emailIns.isBlank()) ? emailIns.trim() : dep.getCorreoContacto();
            } else if (nombreLower.contains("protec") || nombreLower.contains("bomb")) {
                emailDestino = (emailPC != null && !emailPC.isBlank()) ? emailPC.trim() : dep.getCorreoContacto();
            } else {
                emailDestino = dep.getCorreoContacto();
            }

            String contenidoFinal = (contenidoPersonalizado != null && !contenidoPersonalizado.isBlank())
                    ? contenidoPersonalizado
                    : (dep.getPlantillaHtml() != null && !dep.getPlantillaHtml().isBlank()
                        ? dep.getPlantillaHtml()
                        : "Por medio del presente oficio se solicita la emisión del Dictamen correspondiente para la emisión del Visto Bueno Municipal.");

            Oficio of = generarYGuardarOficio(folioSolicitud, dep.getId(), contenidoFinal, emailDestino, inicio);
            generated.add(of);
        }

        return generated;
    }

    /**
     * Reenvía un oficio existente por correo electrónico (Gmail) y actualiza el registro.
     */
    @Transactional
    public ResultadoEnvio enviarCorreoOficioExistente(Long oficioId, String dependenciaEsperada) {
        Oficio oficio = oficioRepository.findById(oficioId)
                .orElseThrow(() -> new IllegalArgumentException("El oficio seleccionado ya no está disponible."));
        Dependencia dependencia = oficio.getDependencia();
        if (dependencia == null || !OficioResumenDTO.codigoDependencia(dependencia).equals(dependenciaEsperada)) {
            throw new IllegalArgumentException("El oficio seleccionado no corresponde a esa dependencia. Elige el oficio en la bandeja correcta.");
        }

        String correo = dependencia.getCorreoContacto();
        if (correo == null || correo.isBlank()) {
            throw new IllegalArgumentException("Configura el correo oficial de " + dependencia.getNombre() + " antes de enviar.");
        }
        correo = correo.trim();
        boolean enviado = enviarOficioConReferencia(oficio, correo);
        if (enviado) {
            oficio.setEmailDestino(correo);
            oficio.setFechaEnvio(LocalDateTime.now());
            oficioRepository.save(oficio);
        }
        return new ResultadoEnvio(enviado, oficio.getFolioOficio(), dependencia.getNombre(), correo);
    }

    public record ResultadoEnvio(boolean enviado, String folio, String dependencia, String correo) {}

    private boolean enviarOficioConReferencia(Oficio oficio, String correo) {
        String referencia = oficio.getTokenRespuestaCorreo();
        if (referencia == null || !correo.equalsIgnoreCase(oficio.getEmailDestino())) {
            referencia = java.util.UUID.randomUUID().toString();
        }
        if (!enviarCorreoOficio(correo, oficio.getFolioOficio(), oficio.getContenidoDoc(), referencia)) {
            return false;
        }
        oficio.setTokenRespuestaCorreo(referencia);
        return true;
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void sincronizarDictamenesGmail() {
        if (!respuestasGmailService.estaConfigurado()) {
            return;
        }
        List<Oficio> pendientes = oficioRepository.findByFechaEnvioIsNotNullAndTokenRespuestaCorreoIsNotNullAndNumeroRespuestaIsNull();
        if (pendientes.isEmpty()) {
            return;
        }
        Map<String, Oficio> porFolio = new HashMap<>();
        List<OficioResumenDTO> resumenes = new ArrayList<>();
        for (Oficio oficio : pendientes) {
            porFolio.put(oficio.getFolioOficio(), oficio);
            OficioResumenDTO resumen = new OficioResumenDTO();
            resumen.setOficio(oficio);
            resumenes.add(resumen);
        }
        try {
            for (var respuesta : respuestasGmailService.consultarDictamenes(resumenes)) {
                Oficio oficio = porFolio.get(respuesta.folio());
                String sentido = respuesta.dictamenPara(oficio);
                // El folio, la referencia y el remitente identifican la respuesta aunque el oficio se haya reenviado.
                if (sentido == null || respuesta.fecha() == null) {
                    continue;
                }
                var numero = java.util.regex.Pattern.compile("(?im)^N[uú]mero de oficio de respuesta:[\\h]*([^\\r\\n]{1,100})$")
                        .matcher(respuesta.texto());
                String numeroRespuesta = numero.find() && !numero.group(1).isBlank()
                        ? numero.group(1).strip() : "GMAIL-" + oficio.getId();
                oficioRepository.registrarDictamenCorreo(oficio.getId(), oficio.getTokenRespuestaCorreo(),
                        oficio.getEmailDestino(), sentido, numeroRespuesta, respuesta.texto(), respuesta.fecha());
            }
        } catch (jakarta.mail.MessagingException | java.io.IOException e) {
            log.warn("No se pudo sincronizar el buzón de dictámenes de Gmail ({})", e.getClass().getSimpleName());
        }
    }

    /**
     * Inicializa y sincroniza las dependencias oficiales del Ayuntamiento de Tonalá con sus correos oficiales:
     * - Ecología (ecologiatonala9@gmail.com)
     * - Inspección y Reglamentos (inspeccionreglamentos@gmail.com)
     * - Protección Civil y Bomberos (proteccionbomberos75@gmail.com)
     * - Padrón y Licencias (padronlicenciastonala@gmail.com)
     */
    @Transactional
    public String inicializarDependencias() {
        // Asegurar que las dependencias clave cuenten con sus correos oficiales institucionales
        actualizarOSalvarDependencia("Ecología", "ecologiatonala9@gmail.com", "ECO");
        actualizarOSalvarDependencia("Inspección y Reglamentos", "inspeccionreglamentos@gmail.com", "INS");
        actualizarOSalvarDependencia("Protección Civil y Bomberos", "proteccionbomberos75@gmail.com", "PC");
        actualizarOSalvarDependencia("Padrón y Licencias", "padronlicenciastonala@gmail.com", "PL");

        log.info("Dependencias oficiales sincronizadas con sus correos de contacto institucionales.");
        return "Dependencias oficiales configuradas con parámetros oficiales.";
    }

    private String reservarFolioOficio(Dependencia dependencia) {
        String prefijo = dependencia.getPrefijoFolio();
        if (prefijo == null || prefijo.isBlank()) {
            prefijo = "OF";
        }
        String serie = prefijo + "-" + LocalDate.now().getYear() + "-";
        int secuencia = dependencia.getSecuenciaActual() == null ? 0 : dependencia.getSecuenciaActual();
        String folio;
        do {
            folio = serie + String.format(Locale.ROOT, "%04d", ++secuencia);
        } while (oficioRepository.existsByFolioOficio(folio));

        dependencia.setSecuenciaActual(secuencia);
        dependenciaRepository.save(dependencia);
        return folio;
    }

    private void actualizarOSalvarDependencia(String nombre, String correoOficial, String prefijo) {
        List<Dependencia> todas = dependenciaRepository.findAll();
        Dependencia existente = todas.stream()
                .filter(d -> d.getNombre().equalsIgnoreCase(nombre) || d.getPrefijoFolio().equalsIgnoreCase(prefijo))
                .findFirst().orElse(null);

        if (existente != null) {
            if (existente.getCorreoContacto() == null || existente.getCorreoContacto().isBlank()) {
                existente.setCorreoContacto(correoOficial);
                dependenciaRepository.save(existente);
            }
        } else {
            Dependencia nueva = new Dependencia(nombre, correoOficial, prefijo);
            dependenciaRepository.save(nueva);
        }
    }

    /**
     * Retorna todas las dependencias disponibles.
     */
    public List<Dependencia> listarDependencias() {
        return dependenciaRepository.findAll();
    }

    public List<Oficio> listarVinculados(String folioSolicitud) {
        return oficioRepository.findVinculados(folioSolicitud);
    }

    /**
     * Retorna lista de resumen con DTO que incluye días hábiles transcurridos y semáforo.
     */
    public List<OficioResumenDTO> obtenerResumenOficios() {
        List<Oficio> oficios = oficioRepository.findAll();
        List<OficioResumenDTO> resumenes = new ArrayList<>();

        for (Oficio of : oficios) {
            String folioSolicitud = solicitudOficioRepository.findFirstByOficioIdOrderByFolioSolicitudAsc(of.getId())
                    .map(SolicitudOficio::getFolioSolicitud)
                    .orElse("N/A");

            LocalDate fechaFin = (of.getEstadoCierre() != null && of.getEstadoCierre() && of.getFechaCierre() != null)
                    ? of.getFechaCierre().toLocalDate()
                    : LocalDate.now();

            long dias = 0;
            if (of.getFechaInicioConteo() != null) {
                dias = calcularDiasHabiles(of.getFechaInicioConteo(), fechaFin);
            }

            String color = determinarColorSemaforo(dias);
            String badgeClass = obtenerClaseCssSemaforo(color);

            resumenes.add(new OficioResumenDTO(of, folioSolicitud, dias, color, badgeClass));
        }

        return resumenes;
    }
}
