package com.proyecto.vistobueno.controllers;

import com.proyecto.vistobueno.dto.OficioResumenDTO;
import com.proyecto.vistobueno.entities.Oficio;
import com.proyecto.vistobueno.services.OficioService;
import com.proyecto.vistobueno.services.RespuestasGmailService;
import jakarta.annotation.PostConstruct;
import jakarta.mail.MessagingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.IOException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.stream.Collectors;

@Controller
public class OficioController {

    private static final Logger log = LoggerFactory.getLogger(OficioController.class);
    private static final List<String> CODIGOS_DEPENDENCIA = List.of("eco", "ins", "pc");

    @Autowired
    private OficioService oficioService;

    @Autowired
    private RespuestasGmailService respuestasGmailService;

    @Autowired
    private com.proyecto.vistobueno.repository.UsuarioSistemaRepository usuarioSistemaRepository;

    @Autowired
    private com.proyecto.vistobueno.repositories.UsuarioRepository usuarioRepository;

    @Autowired
    private com.proyecto.vistobueno.services.BitacoraAuditoriaService auditoriaService;

    @Autowired(required = false)
    private com.proyecto.vistobueno.services.ConfiguracionInstitucionalService configService;

    /**
     * Inicializa automáticamente las 3 dependencias oficiales al arrancar la aplicación si está vacía.
     */
    @PostConstruct
    public void autoInicializarDependencias() {
        try {
            String resultado = oficioService.inicializarDependencias();
            log.info("Inicialización de dependencias: {}", resultado);
        } catch (Exception e) {
            log.warn("No se pudo auto-inicializar dependencias al inicio: {}", e.getMessage());
        }
    }

    /**
     * Vista principal (MVC): listado de oficios con su semáforo, bandejas y formulario de registro.
     */
    @GetMapping("/oficios")
    public String verOficios(@RequestParam(value = "dependencia", required = false, defaultValue = "todos") String depFiltro,
                            @RequestParam(value = "semaforo", defaultValue = "todos") String semaforo,
                            @RequestParam(value = "folio", required = false) String folioExpandido,
                            Model model, org.springframework.security.core.Authentication auth) {
        if (auth != null && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_SUPER_ADMIN"))) {
            return "redirect:/inicio?denegado=true";
        }
        try {
            oficioService.inicializarDependencias();
        } catch (Exception ignored) {}

        List<OficioResumenDTO> resumenes = oficioService.obtenerResumenOficios();
        String filtroSolicitado = depFiltro.toLowerCase(Locale.ROOT);
        String filtro = CODIGOS_DEPENDENCIA.contains(filtroSolicitado) ? filtroSolicitado : "todos";

        String colorSolicitado = semaforo.toLowerCase(Locale.ROOT);
        String color = List.of("verde", "amarillo", "rojo", "morado").contains(colorSolicitado)
                ? colorSolicitado : "todos";
        List<OficioResumenDTO> porColor = "todos".equals(color) ? resumenes
                : resumenes.stream().filter(o -> color.equalsIgnoreCase(o.getColorSemaforo())).toList();

        long countEco = porColor.stream().filter(o -> "eco".equalsIgnoreCase(o.getCodigoDependencia())).count();
        long countIns = porColor.stream().filter(o -> "ins".equalsIgnoreCase(o.getCodigoDependencia())).count();
        long countPC = porColor.stream().filter(o -> "pc".equalsIgnoreCase(o.getCodigoDependencia())).count();

        model.addAttribute("countEco", countEco);
        model.addAttribute("countIns", countIns);
        model.addAttribute("countPC", countPC);
        model.addAttribute("totalOficios", porColor.size());
        model.addAttribute("semaforoFiltro", color);
        model.addAttribute("depFiltro", filtro);
        model.addAttribute("codigosDependencia", CODIGOS_DEPENDENCIA);

        List<OficioResumenDTO> oficiosAMostrar = "todos".equals(filtro) ? porColor
                : porColor.stream().filter(o -> filtro.equals(o.getCodigoDependencia())).toList();

        model.addAttribute("folioExpandido", folioExpandido);
        model.addAttribute("oficiosPorSolicitud", oficiosAMostrar.stream()
                .collect(Collectors.groupingBy(OficioResumenDTO::getFolioSolicitud, LinkedHashMap::new, Collectors.toList())));
        model.addAttribute("oficiosPorDependencia", porColor.stream()
                .collect(Collectors.groupingBy(OficioResumenDTO::getCodigoDependencia)));

        if (!"todos".equals(filtro) && auth != null && auth.getAuthorities().stream().anyMatch(a ->
                List.of("ROLE_SECRETARIA", "ROLE_CAJERO", "ROLE_SUPERVISOR", "ROLE_DIRECTOR").contains(a.getAuthority()))) {
            model.addAttribute("gmailConfigurado", respuestasGmailService.estaConfigurado());
            try {
                model.addAttribute("respuestasGmail", respuestasGmailService.consultar(oficiosAMostrar));
            } catch (MessagingException | IOException e) {
                log.warn("No se pudo consultar Gmail ({})", e.getClass().getSimpleName());
                model.addAttribute("errorGmail", true);
            }
        }

        if (configService != null) {
            model.addAttribute("nombreDirector", configService.getNombreDirector());
            model.addAttribute("cargoDirector", configService.getCargoDirector());
            model.addAttribute("rutaFirma", configService.getRutaFirma());
            model.addAttribute("firmaActiva", configService.isFirmaActiva());
        }

        if (auth != null) {
            usuarioSistemaRepository.findByNumeroEmpleado(auth.getName())
                    .ifPresent(u -> model.addAttribute("usuarioActual", u));
        }

        return "oficios";
    }

    /**
     * Procesa el formulario para registrar y vincular un nuevo oficio a una solicitud.
     */
    @PostMapping("/oficios/guardar")
    public String guardarOficio(
            @RequestParam("folioSolicitud") String folioSolicitud,
            @RequestParam("dependenciaId") Long dependenciaId,
            @RequestParam("contenidoDoc") String contenidoDoc,
            @RequestParam(value = "emailDestino", required = false) String emailDestino,
            @RequestParam(value = "fechaInicioConteo", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaInicioConteo,
            jakarta.servlet.http.HttpServletRequest request,
            org.springframework.security.core.Authentication auth,
            RedirectAttributes redirectAttributes) {

        try {
            if (folioSolicitud == null || folioSolicitud.trim().isEmpty()) {
                redirectAttributes.addFlashAttribute("mensajeError", "El folio de la solicitud es obligatorio.");
                return "redirect:/oficios";
            }

            LocalDate fechaInicio = (fechaInicioConteo != null) ? fechaInicioConteo : LocalDate.now();
            Oficio nuevo = oficioService.generarYGuardarOficio(
                    folioSolicitud.trim(),
                    dependenciaId,
                    contenidoDoc,
                    emailDestino,
                    fechaInicio
            );

            long dias = oficioService.calcularDiasHabiles(fechaInicio, LocalDate.now());
            String color = oficioService.determinarColorSemaforo(dias);

            com.proyecto.vistobueno.entities.Usuario usuario = (auth != null)
                    ? usuarioRepository.findByNumeroEmpleado(auth.getName()).orElse(null)
                    : null;
            auditoriaService.registrar(
                    usuario,
                    "OFICIOS",
                    "GENERAR",
                    "Oficio generado " + nuevo.getFolioOficio() + " para solicitud " + folioSolicitud + " con semáforo " + color,
                    request.getRemoteAddr()
            );

            redirectAttributes.addFlashAttribute("mensajeExito",
                    "¡Oficio " + nuevo.getFolioOficio() + " generado exitosamente! Semáforo actual: " + color + " (" + dias + " días hábiles).");

        } catch (Exception e) {
            log.error("Error al guardar oficio: {}", e.getMessage(), e);
            redirectAttributes.addFlashAttribute("mensajeError", "Error al crear el oficio: " + e.getMessage());
        }

        return "redirect:/oficios";
    }

    /**
     * Registra la respuesta oficial de la dependencia y opcionalmente cierra el seguimiento.
     */
    @PostMapping("/oficios/registrar-respuesta")
    public String registrarRespuesta(
            @RequestParam("oficioId") Long oficioId,
            @RequestParam("numeroRespuesta") String numeroRespuesta,
            @RequestParam(value = "sentidoRespuesta", defaultValue = "APROBADO") String sentidoRespuesta,
            @RequestParam(value = "observacionesRespuesta", required = false) String observaciones,
            @RequestParam(value = "cerrarOficio", defaultValue = "false") boolean cerrarOficio,
            jakarta.servlet.http.HttpServletRequest request,
            org.springframework.security.core.Authentication auth,
            RedirectAttributes redirectAttributes) {

        // Segregación estricta de funciones: El Superadministrador NO puede registrar respuestas a oficios de dependencias
        if (auth != null && auth.getAuthorities().stream().anyMatch(a ->
                a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_SUPER_ADMIN"))) {
            redirectAttributes.addFlashAttribute("mensajeError",
                    "Acceso Denegado: El Superadministrador sólo realiza tareas de mantenimiento técnico y no tiene facultades para registrar respuestas a los oficios de dependencias.");
            return "redirect:/oficios";
        }

        try {
            Oficio oficio = oficioService.registrarRespuesta(oficioId, numeroRespuesta, observaciones, cerrarOficio, sentidoRespuesta);

            com.proyecto.vistobueno.entities.Usuario usuario = (auth != null)
                    ? usuarioRepository.findByNumeroEmpleado(auth.getName()).orElse(null)
                    : null;
            auditoriaService.registrar(
                    usuario,
                    "OFICIOS",
                    "REGISTRAR_RESPUESTA",
                    "Respuesta registrada para oficio " + oficio.getFolioOficio() + " [" + sentidoRespuesta + "]: " + numeroRespuesta + ". Cierre definitivo: " + cerrarOficio,
                    request.getRemoteAddr()
            );

            redirectAttributes.addFlashAttribute("mensajeExito",
                    "Respuesta registrada correctamente para el oficio " + oficio.getFolioOficio() + " con sentido " + sentidoRespuesta + (cerrarOficio ? " (Seguimiento cerrado)." : "."));
        } catch (Exception e) {
            log.error("Error al registrar respuesta: {}", e.getMessage());
            redirectAttributes.addFlashAttribute("mensajeError", "Error al registrar respuesta: " + e.getMessage());
        }

        return "redirect:/oficios";
    }

    /**
     * Genera y despacha simultáneamente oficios a las 3 dependencias oficiales (Ecología, Reglamentos y Protección Civil).
     */
    @PostMapping("/oficios/despacho-triple")
    public String despacharATresDependencias(
            @RequestParam("folioSolicitud") String folioSolicitud,
            @RequestParam(value = "emailEco", required = false) String emailEco,
            @RequestParam(value = "emailIns", required = false) String emailIns,
            @RequestParam(value = "emailPC", required = false) String emailPC,
            @RequestParam(value = "contenidoDoc", required = false) String contenidoDoc,
            @RequestParam(value = "fechaInicioConteo", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaInicioConteo,
            jakarta.servlet.http.HttpServletRequest request,
            org.springframework.security.core.Authentication auth,
            RedirectAttributes redirectAttributes) {

        try {
            if (folioSolicitud == null || folioSolicitud.trim().isEmpty()) {
                redirectAttributes.addFlashAttribute("mensajeError", "El folio de la solicitud es obligatorio.");
                return "redirect:/oficios";
            }

            LocalDate inicio = (fechaInicioConteo != null) ? fechaInicioConteo : LocalDate.now();
            List<Oficio> generados = oficioService.generarYEnviarATresDependencias(
                    folioSolicitud.trim(), emailEco, emailIns, emailPC, contenidoDoc, inicio);

            com.proyecto.vistobueno.entities.Usuario usuario = (auth != null)
                    ? usuarioRepository.findByNumeroEmpleado(auth.getName()).orElse(null)
                    : null;
            auditoriaService.registrar(
                    usuario,
                    "OFICIOS",
                    "DESPACHO_TRIPLE",
                    "Despacho simultáneo a 3 dependencias para solicitud " + folioSolicitud + " (" + generados.size() + " oficios)",
                    request.getRemoteAddr()
            );

            redirectAttributes.addFlashAttribute("mensajeExito",
                    "¡Se generaron y despacharon exitosamente los 3 oficios oficiales a Ecología, Inspección y Reglamentos, y Protección Civil para el expediente " + folioSolicitud + "!");

        } catch (Exception e) {
            log.error("Error al despachar a las 3 dependencias: {}", e.getMessage(), e);
            redirectAttributes.addFlashAttribute("mensajeError", "Error al despachar oficios: " + e.getMessage());
        }

        return "redirect:/oficios";
    }

    /**
     * Envía un oficio por correo electrónico mediante Gmail y registra la acción.
     */
    @PostMapping("/oficios/enviar-correo")
    public String enviarCorreo(
            @RequestParam("oficioId") Long oficioId,
            @RequestParam(value = "dependenciaEnvio", required = false) String dependenciaEnvio,
            @RequestParam(value = "dependencia", defaultValue = "todos") String dependencia,
            @RequestParam(value = "semaforo", required = false) String semaforo,
            jakarta.servlet.http.HttpServletRequest request,
            org.springframework.security.core.Authentication auth,
            RedirectAttributes redirectAttributes) {

        if (auth == null || auth.getAuthorities().stream().noneMatch(a ->
                "ROLE_SECRETARIA".equals(a.getAuthority()) || "ROLE_CAJERO".equals(a.getAuthority()))) {
            return "redirect:/inicio?denegado=true";
        }
        redirectAttributes.addAttribute("dependencia", dependencia);
        if (semaforo != null && !"todos".equals(semaforo)) {
            redirectAttributes.addAttribute("semaforo", semaforo);
        }

        redirectAttributes.addAttribute("envio", java.util.UUID.randomUUID());
        try {
            var resultado = oficioService.enviarCorreoOficioExistente(oficioId, dependenciaEnvio);
            boolean enviado = resultado.enviado();
            String folio = resultado.folio();
            String depNombre = resultado.dependencia();
            String correoReal = resultado.correo();

            com.proyecto.vistobueno.entities.Usuario usuario = (auth != null)
                    ? usuarioRepository.findByNumeroEmpleado(auth.getName()).orElse(null)
                    : null;
            auditoriaService.registrar(
                    usuario,
                    "OFICIOS",
                    "ENVIAR_GMAIL",
                    "Oficio " + folio + " enviado a " + depNombre + " (" + correoReal + ") vía Gmail. Estado entrega: " + (enviado ? "EXITOSO" : "PENDIENTE"),
                    request.getRemoteAddr()
            );

            if (enviado) {
                redirectAttributes.addFlashAttribute("mensajeExito",
                        "¡Oficio " + folio + " enviado exitosamente por Gmail a " + depNombre + " (" + correoReal + ")!");
            } else {
                redirectAttributes.addFlashAttribute("mensajeError",
                        "No se pudo enviar el oficio " + folio + " a " + correoReal + " por Gmail.");
            }
        } catch (IllegalArgumentException e) {
            redirectAttributes.addFlashAttribute("mensajeError", e.getMessage());
        } catch (Exception e) {
            log.error("Error al enviar correo: {}", e.getMessage());
            redirectAttributes.addFlashAttribute("mensajeError", "Error al procesar envío de correo: " + e.getMessage());
        }

        return "redirect:/oficios";
    }

    /**
     * Endpoint web para invocar la inicialización manual de dependencias desde la interfaz.
     */
    @GetMapping("/inicializar-dependencias")
    public String inicializarDependenciasWeb(RedirectAttributes redirectAttributes) {
        try {
            String mensaje = oficioService.inicializarDependencias();
            redirectAttributes.addFlashAttribute("mensajeExito", mensaje);
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("mensajeError", "Error al inicializar dependencias: " + e.getMessage());
        }
        return "redirect:/oficios";
    }

    // =========================================================================
    // ENDPOINTS REST / API (Compatibilidad y pruebas directas)
    // =========================================================================

    /**
     * Endpoint REST para probar el cálculo de días hábiles y el semáforo.
     */
    @GetMapping("/api/oficios/prueba-semaforo")
    @ResponseBody
    public Map<String, Object> probarSemaforo(
            @RequestParam String fechaInicio,
            @RequestParam String fechaFin) {

        LocalDate inicio = LocalDate.parse(fechaInicio);
        LocalDate fin = LocalDate.parse(fechaFin);

        long dias = oficioService.calcularDiasHabiles(inicio, fin);
        String color = oficioService.determinarColorSemaforo(dias);

        Map<String, Object> respuesta = new HashMap<>();
        respuesta.put("fecha_inicio_ingresada", inicio);
        respuesta.put("fecha_fin_ingresada", fin);
        respuesta.put("dias_habiles_calculados", dias);
        respuesta.put("color_del_semaforo", color);

        return respuesta;
    }

    /**
     * Endpoint REST para probar el envío de correos vía JavaMailSender.
     */
    @GetMapping("/api/oficios/prueba-correo")
    @ResponseBody
    public String probarCorreo(@RequestParam String correoDestino) {
        try {
            oficioService.enviarCorreoOficio(
                    correoDestino,
                    "OFICIO-TEST-001",
                    "Este es un mensaje de prueba para el proyecto de Visto Bueno Municipal."
            );
            return "¡Correo enviado con éxito a " + correoDestino + "!";
        } catch (Exception e) {
            return "Fallo al enviar el correo: " + e.getMessage();
        }
    }

    /**
     * Endpoint REST para insertar las dependencias en la base de datos si está vacía.
     */
    @GetMapping("/api/oficios/inicializar-dependencias")
    @ResponseBody
    public String inicializarDependenciasApi() {
        return oficioService.inicializarDependencias();
    }
}
