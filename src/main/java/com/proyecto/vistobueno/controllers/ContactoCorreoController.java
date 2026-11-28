package com.proyecto.vistobueno.controllers;

import com.proyecto.vistobueno.entities.ContactoCorreo;
import com.proyecto.vistobueno.repositories.ContactoCorreoRepository;
import com.proyecto.vistobueno.services.ConfiguracionInstitucionalService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;
import java.util.Map;

@Controller
public class ContactoCorreoController {

    private static final List<String> INSTITUCIONES = List.of("Ecología", "Inspección y Reglamentos",
            "Protección Civil y Bomberos", "Padrón y Licencias");

    private final ContactoCorreoRepository contactoCorreoRepository;
    private final ConfiguracionInstitucionalService configService;

    public ContactoCorreoController(ContactoCorreoRepository contactoCorreoRepository,
                                    ConfiguracionInstitucionalService configService) {
        this.contactoCorreoRepository = contactoCorreoRepository;
        this.configService = configService;
    }

    /**
     * Vista de administración técnica de agenda de correos oficiales (Exclusivo Superadministrador)
     */
    @GetMapping("/agenda-correos")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
    public String verAgendaCorreos(org.springframework.ui.Model model, org.springframework.security.core.Authentication auth) {
        model.addAttribute("contactos", contactoCorreoRepository.findAllByOrderByAliasAsc());
        return "agenda_correos";
    }

    /**
     * Guarda una nueva dirección en la agenda desde el formulario web
     */
    @PostMapping("/agenda-correos/guardar")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
    public String guardarContactoWeb(@RequestParam("alias") String alias,
                                     @RequestParam("correo") String correo,
                                     @RequestParam(value = "institucion", required = false) String institucion,
                                     RedirectAttributes redirectAttributes) {
        if (alias == null || alias.isBlank() || correo == null || correo.isBlank()) {
            redirectAttributes.addFlashAttribute("mensajeError", "El alias y correo son obligatorios.");
            return "redirect:/agenda-correos";
        }
        if (institucion == null || !INSTITUCIONES.contains(institucion.trim())) {
            redirectAttributes.addFlashAttribute("mensajeError", "Selecciona una dependencia válida.");
            return "redirect:/agenda-correos";
        }
        ContactoCorreo contacto = new ContactoCorreo(alias.trim(), correo.trim(), institucion.trim());
        contactoCorreoRepository.save(contacto);
        redirectAttributes.addFlashAttribute("mensajeExito", "Dirección oficial '" + alias + "' registrada exitosamente en la agenda.");
        return "redirect:/agenda-correos";
    }

    /**
     * Elimina una dirección de la agenda desde el formulario web
     */
    @PostMapping("/agenda-correos/eliminar/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
    public String eliminarContactoWeb(@PathVariable("id") Long id, RedirectAttributes redirectAttributes) {
        try {
            contactoCorreoRepository.deleteById(id);
            redirectAttributes.addFlashAttribute("mensajeExito", "Dirección eliminada correctamente de la agenda.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("mensajeError", "Error al eliminar dirección: " + e.getMessage());
        }
        return "redirect:/agenda-correos";
    }

    /**
     * Endpoint API para consultar todas las direcciones de correo fijas guardadas
     */
    @GetMapping("/api/contactos-correo")
    @ResponseBody
    public List<ContactoCorreo> listarContactos() {
        return contactoCorreoRepository.findAllByOrderByAliasAsc();
    }

    /**
     * Endpoint API para guardar una nueva dirección de correo fija (Exclusivo Administrador)
     */
    @PostMapping("/api/contactos-correo/guardar")
    @ResponseBody
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> guardarContacto(@RequestParam("alias") String alias,
                                             @RequestParam("correo") String correo,
                                             @RequestParam(value = "institucion", required = false) String institucion) {
        if (alias == null || alias.isBlank() || correo == null || correo.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Alias y Correo son obligatorios"));
        }
        if (institucion == null || !INSTITUCIONES.contains(institucion.trim())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Selecciona una dependencia válida."));
        }
        ContactoCorreo contacto = new ContactoCorreo(alias.trim(), correo.trim(), institucion.trim());
        contactoCorreoRepository.save(contacto);
        return ResponseEntity.ok(contacto);
    }

    /**
     * Endpoint API para eliminar una dirección fija guardada (Exclusivo Administrador)
     */
    @PostMapping("/api/contactos-correo/eliminar/{id}")
    @ResponseBody
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
    public ResponseEntity<?> eliminarContacto(@PathVariable("id") Long id) {
        try {
            contactoCorreoRepository.deleteById(id);
            return ResponseEntity.ok(Map.of("mensaje", "Contacto eliminado exitosamente"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Error al eliminar: " + e.getMessage()));
        }
    }

    /**
     * Endpoint para que el Superadministrador actualice la firma digital y datos del Director
     */
    @PostMapping("/configuracion-firma/guardar")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
    public String guardarConfiguracionFirma(
            @RequestParam("nombreDirector") String nombreDirector,
            @RequestParam("cargoDirector") String cargoDirector,
            @RequestParam(value = "firmaActiva", defaultValue = "false") boolean firmaActiva,
            @RequestParam(value = "archivoFirma", required = false) MultipartFile archivoFirma,
            RedirectAttributes redirectAttributes) {

        try {
            configService.actualizarDirector(nombreDirector, cargoDirector, firmaActiva);
            if (archivoFirma != null && !archivoFirma.isEmpty()) {
                boolean guardado = configService.guardarArchivoFirma(archivoFirma);
                if (guardado) {
                    redirectAttributes.addFlashAttribute("mensajeExito",
                            "¡Firma digital y datos del Director actualizados permanentemente con éxito!");
                    return "redirect:/plantillas";
                }
            }
            redirectAttributes.addFlashAttribute("mensajeExito",
                    "Datos oficiales del Director de Padrón y Licencias actualizados correctamente.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("mensajeError", "Error al actualizar firma digital: " + e.getMessage());
        }
        return "redirect:/plantillas";
    }
}
