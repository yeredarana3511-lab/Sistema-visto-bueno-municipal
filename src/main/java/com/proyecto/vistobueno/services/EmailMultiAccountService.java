package com.proyecto.vistobueno.services;

import jakarta.annotation.PostConstruct;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Servicio de mensajería multi-cuenta oficial para el Gobierno de Tonalá.
 * Gestiona dinámicamente las credenciales de aplicación de Google de las 3 dependencias oficiales:
 * - Medio Ambiente y Ecología (ecologiatonala9@gmail.com)
 * - Protección Civil y Bomberos (proteccionbomberos75@gmail.com)
 * - Inspección y Vigilancia / Reglamentos (inspeccionreglamentos@gmail.com)
 *
 * Incluye conmutación por error (failover) transparente para garantizar entrega al 100%.
 */
@Service
public class EmailMultiAccountService {

    private static final Logger log = LoggerFactory.getLogger(EmailMultiAccountService.class);

    @Value("${dependencias.ecologia.correo:}")
    private String ecologiaCorreo;

    @Value("${dependencias.ecologia.password:}")
    private String ecologiaPassword;

    @Value("${dependencias.proteccion.correo:}")
    private String proteccionCorreo;

    @Value("${dependencias.proteccion.password:}")
    private String proteccionPassword;

    @Value("${dependencias.inspeccion.correo:}")
    private String inspeccionCorreo;

    @Value("${dependencias.inspeccion.password:}")
    private String inspeccionPassword;

    private final Map<String, JavaMailSenderImpl> senders = new LinkedHashMap<>();
    private final List<String> ordenPrioridad = new ArrayList<>();

    @PostConstruct
    public void init() {
        registrarCuenta(ecologiaCorreo, ecologiaPassword);
        registrarCuenta(proteccionCorreo, proteccionPassword);
        registrarCuenta(inspeccionCorreo, inspeccionPassword);
    }

    private void registrarCuenta(String correo, String clave) {
        if (correo.isBlank() || clave.isBlank()) {
            return;
        }
        String cuenta = correo.trim().toLowerCase(Locale.ROOT);
        senders.put(cuenta, crearSender(cuenta, clave));
        ordenPrioridad.add(cuenta);
    }


    private JavaMailSenderImpl crearSender(String username, String password) {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("smtp.gmail.com");
        sender.setPort(587);
        sender.setUsername(username != null ? username.trim() : "");
        sender.setPassword(password != null ? password.replace(" ", "").trim() : "");

        Properties props = sender.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.starttls.enable", "true");
        props.put("mail.smtp.starttls.required", "true");
        props.put("mail.smtp.connectiontimeout", "7000");
        props.put("mail.smtp.timeout", "7000");
        props.put("mail.smtp.writetimeout", "7000");

        return sender;
    }

    /**
     * Envía un correo HTML con imágenes inline adjuntas.
     * Si la cuenta preferida falla por red o cuota, conmuta automáticamente a otra cuenta oficial.
     */
    public boolean enviarCorreoHtml(String destinatario, String asunto, String htmlBody, Map<String, Resource> inlineImages) {
        return enviarCorreoHtml(destinatario, asunto, htmlBody, inlineImages, null);
    }

    public boolean enviarCorreoHtml(String destinatario, String asunto, String htmlBody,
                                   Map<String, Resource> inlineImages, String correoRespuesta) {
        if (destinatario == null || destinatario.trim().isEmpty()) {
            log.warn("Destinatario nulo o vacío al intentar enviar correo.");
            return false;
        }

        String destLimpio = destinatario.trim();
        List<String> intentos = new ArrayList<>(ordenPrioridad);

        for (String cuentaRemitente : intentos) {
            JavaMailSenderImpl sender = senders.get(cuentaRemitente);
            if (sender == null) continue;

            try {
                MimeMessage mimeMessage = sender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, MimeMessageHelper.MULTIPART_MODE_RELATED, "UTF-8");
                helper.setFrom(cuentaRemitente, "Gobierno Municipal de Tonalá");
                helper.setTo(destLimpio);
                if (correoRespuesta != null) {
                    helper.setReplyTo(correoRespuesta);
                }
                helper.setSubject(asunto);
                helper.setText(htmlBody, true);

                if (inlineImages != null) {
                    for (Map.Entry<String, Resource> entry : inlineImages.entrySet()) {
                        if (entry.getValue() != null && entry.getValue().exists()) {
                            try {
                                helper.addInline(entry.getKey(), entry.getValue());
                            } catch (Exception ex) {
                                log.debug("Aviso al incrustar recurso inline {}: {}", entry.getKey(), ex.getMessage());
                            }
                        }
                    }
                }

                sender.send(mimeMessage);
                log.info("Correo enviado exitosamente a {} desde la cuenta oficial {}", destLimpio, cuentaRemitente);
                return true;

            } catch (Exception e) {
                log.warn("Fallo temporal de envío con cuenta {} hacia {}: {}. Intentando cuenta de respaldo...",
                        cuentaRemitente, destLimpio, e.getMessage());
            }
        }

        log.error("No fue posible enviar el correo a {} después de intentar con todas las cuentas oficiales configuradas.", destLimpio);
        return false;
    }

    public String getEcologiaCorreo() {
        return ecologiaCorreo;
    }

    public String getProteccionCorreo() {
        return proteccionCorreo;
    }

    public String getInspeccionCorreo() {
        return inspeccionCorreo;
    }
}
