package com.proyecto.vistobueno.controllers;

import com.proyecto.vistobueno.dto.OficioResumenDTO;
import com.proyecto.vistobueno.entities.Oficio;
import com.proyecto.vistobueno.entities.SolicitudOficio;
import com.proyecto.vistobueno.repositories.OficioRepository;
import com.proyecto.vistobueno.repositories.SolicitudOficioRepository;
import com.proyecto.vistobueno.repositories.SolicitudRepository;
import com.proyecto.vistobueno.repository.UsuarioSistemaRepository;
import com.proyecto.vistobueno.services.BitacoraAuditoriaService;
import com.proyecto.vistobueno.services.ConfiguracionInstitucionalService;
import com.proyecto.vistobueno.services.OficioService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Controller
public class BuzonController {

    @Autowired
    private OficioService oficioService;

    @Autowired
    private OficioRepository oficioRepository;

    @Autowired
    private SolicitudOficioRepository solicitudOficioRepository;

    @Autowired(required = false)
    private SolicitudRepository solicitudRepository;

    @Autowired
    private UsuarioSistemaRepository usuarioSistemaRepository;

    @Autowired
    private BitacoraAuditoriaService auditoriaService;

    @Autowired(required = false)
    private ConfiguracionInstitucionalService configService;

    /**
     * Apartado independiente: Buzón de Respuestas Oficiales Recibidas
     * Muestra exclusivamente el registro de respuestas de dependencias
     * con clasificación de si autorizaron o negaron el trámite.
     */
    @GetMapping("/buzon")
    public String verBuzon(@RequestParam(value = "filtro", required = false, defaultValue = "todas") String filtro,
                           Model model,
                           Authentication auth) {
        if (auth != null && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_SUPER_ADMIN"))) {
            return "redirect:/inicio?denegado=true";
        }
        if (auth != null) {
            usuarioSistemaRepository.findByNumeroEmpleado(auth.getName())
                    .ifPresent(u -> model.addAttribute("usuarioActual", u));
        }

        List<OficioResumenDTO> todos = oficioService.obtenerResumenOficios();

        List<OficioResumenDTO> filtrados;
        if ("aprobados".equalsIgnoreCase(filtro) || "autorizados".equalsIgnoreCase(filtro)) {
            filtrados = todos.stream()
                    .filter(dto -> dto.getOficio().getNumeroRespuesta() != null && "APROBADO".equalsIgnoreCase(dto.getOficio().getSentidoRespuesta()))
                    .collect(Collectors.toList());
        } else if ("denegados".equalsIgnoreCase(filtro) || "rechazados".equalsIgnoreCase(filtro)) {
            filtrados = todos.stream()
                    .filter(dto -> dto.getOficio().getNumeroRespuesta() != null && "RECHAZADO".equalsIgnoreCase(dto.getOficio().getSentidoRespuesta()))
                    .collect(Collectors.toList());
        } else if ("pendientes".equalsIgnoreCase(filtro)) {
            filtrados = todos.stream()
                    .filter(dto -> dto.getOficio().getNumeroRespuesta() == null)
                    .collect(Collectors.toList());
        } else {
            // "todas": muestra prioritariamente los que tienen respuesta, seguidos de los pendientes
            filtrados = todos.stream()
                    .sorted((a, b) -> {
                        boolean aTiene = a.getOficio().getNumeroRespuesta() != null;
                        boolean bTiene = b.getOficio().getNumeroRespuesta() != null;
                        return Boolean.compare(bTiene, aTiene);
                    })
                    .collect(Collectors.toList());
        }

        long countAprobados = todos.stream()
                .filter(dto -> dto.getOficio().getNumeroRespuesta() != null && "APROBADO".equalsIgnoreCase(dto.getOficio().getSentidoRespuesta()))
                .count();

        long countDenegados = todos.stream()
                .filter(dto -> dto.getOficio().getNumeroRespuesta() != null && "RECHAZADO".equalsIgnoreCase(dto.getOficio().getSentidoRespuesta()))
                .count();

        long countPendientes = todos.stream()
                .filter(dto -> dto.getOficio().getNumeroRespuesta() == null)
                .count();

        long countConRespuesta = todos.stream()
                .filter(dto -> dto.getOficio().getNumeroRespuesta() != null)
                .count();

        model.addAttribute("oficios", filtrados);
        model.addAttribute("filtroActual", filtro);
        model.addAttribute("countAprobados", countAprobados);
        model.addAttribute("countDenegados", countDenegados);
        model.addAttribute("countPendientes", countPendientes);
        model.addAttribute("countConRespuesta", countConRespuesta);

        if (configService != null) {
            model.addAttribute("nombreDirector", configService.getNombreDirector());
            model.addAttribute("cargoDirector", configService.getCargoDirector());
            model.addAttribute("firmaActiva", configService.isFirmaActiva());
        }

        return "buzon";
    }

    /**
     * Endpoint oficial para que las dependencias externas (Ecología, Reglamentos, PC)
     * emitan su respuesta formal al hacer clic en los recuadros de APROBADO o DENEGADO en el correo.
     */
    @GetMapping("/buzon/responder")
    public String responderOficioVista(@RequestParam("folio") String folio,
                                       @RequestParam(value = "sentido", defaultValue = "APROBADO") String sentido,
                                       Model model) {
        Optional<Oficio> ofOpt = oficioRepository.findByFolioOficio(folio);
        if (ofOpt.isEmpty()) {
            model.addAttribute("error", "No se encontró el oficio oficial con folio: " + folio);
            return "error";
        }

        Oficio of = ofOpt.get();
        String folioSolicitud = "SOL-TRÁMITE";
        String razonSocial = "Establecimiento Solicitante";

        Optional<SolicitudOficio> vinculoOpt = solicitudOficioRepository.findFirstByOficioIdOrderByFolioSolicitudAsc(of.getId());
        if (vinculoOpt.isPresent() && solicitudRepository != null) {
            folioSolicitud = vinculoOpt.get().getFolioSolicitud();
            Optional<com.proyecto.vistobueno.entities.Solicitud> solOpt = solicitudRepository.findByFolioSolicitud(folioSolicitud);
            if (solOpt.isPresent() && solOpt.get().getEstablecimiento() != null) {
                razonSocial = solOpt.get().getEstablecimiento().getRazonSocial();
            }
        }

        model.addAttribute("oficio", of);
        model.addAttribute("folioSolicitud", folioSolicitud);
        model.addAttribute("razonSocial", razonSocial);
        model.addAttribute("sentidoInicial", sentido != null ? sentido.toUpperCase() : "APROBADO");
        model.addAttribute("fechaHoy", LocalDate.now());

        return "buzon/responder";
    }

    /**
     * Procesa la confirmación y emisión del dictamen oficial de la dependencia externa.
     * Actualiza el estado del oficio en la base de datos y lo remite al Buzón de Padrón y Licencias.
     */
    @PostMapping("/buzon/responder")
    public String procesarRespuestaOficio(@RequestParam("oficioId") Long oficioId,
                                          @RequestParam("sentidoRespuesta") String sentidoRespuesta,
                                          @RequestParam(value = "numeroRespuesta", required = false) String numeroRespuesta,
                                          @RequestParam(value = "observacionesRespuesta", required = false) String observaciones,
                                          jakarta.servlet.http.HttpServletRequest request,
                                          Model model) {

        Oficio of = oficioRepository.findById(oficioId)
                .orElseThrow(() -> new RuntimeException("Oficio no encontrado con ID: " + oficioId));

        String numRespFinal = (numeroRespuesta != null && !numeroRespuesta.trim().isEmpty())
                ? numeroRespuesta.trim()
                : ("RESP-" + of.getDependencia().getPrefijoFolio() + "-" + LocalDate.now().getYear() + "-" + String.format("%04d", of.getId()));

        Oficio actualizado = oficioService.registrarRespuesta(
                of.getId(),
                numRespFinal,
                observaciones,
                true,
                sentidoRespuesta
        );

        auditoriaService.registrar(
                null,
                "BUZON_EXTERNO",
                "RESPUESTA_DEPENDENCIA",
                "Dictamen oficial emitido por " + of.getDependencia().getNombre() + " para oficio " + of.getFolioOficio() + " [" + sentidoRespuesta + "]: " + numRespFinal,
                request.getRemoteAddr()
        );

        String folioSolicitud = "SOL-TRÁMITE";
        String razonSocial = "Establecimiento Solicitante";
        Optional<SolicitudOficio> vinculoOpt = solicitudOficioRepository.findFirstByOficioIdOrderByFolioSolicitudAsc(of.getId());
        if (vinculoOpt.isPresent() && solicitudRepository != null) {
            folioSolicitud = vinculoOpt.get().getFolioSolicitud();
            Optional<com.proyecto.vistobueno.entities.Solicitud> solOpt = solicitudRepository.findByFolioSolicitud(folioSolicitud);
            if (solOpt.isPresent() && solOpt.get().getEstablecimiento() != null) {
                razonSocial = solOpt.get().getEstablecimiento().getRazonSocial();
            }
        }

        model.addAttribute("oficio", actualizado);
        model.addAttribute("folioSolicitud", folioSolicitud);
        model.addAttribute("razonSocial", razonSocial);
        model.addAttribute("sentido", sentidoRespuesta.toUpperCase());

        return "buzon/respuesta_confirmada";
    }
}
