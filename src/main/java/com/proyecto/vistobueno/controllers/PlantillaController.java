package com.proyecto.vistobueno.controllers;

import com.proyecto.vistobueno.entities.Dependencia;
import com.proyecto.vistobueno.entities.Usuario;
import com.proyecto.vistobueno.model.UsuarioSistema;
import com.proyecto.vistobueno.repositories.DependenciaRepository;
import com.proyecto.vistobueno.repositories.UsuarioRepository;
import com.proyecto.vistobueno.repository.UsuarioSistemaRepository;
import com.proyecto.vistobueno.services.BitacoraAuditoriaService;
import com.proyecto.vistobueno.services.ConfiguracionInstitucionalService;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.poi.util.Units;
import org.apache.poi.xwpf.usermodel.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;

@Controller
@RequestMapping("/plantillas")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
public class PlantillaController {

    private static final Logger log = LoggerFactory.getLogger(PlantillaController.class);

    private final DependenciaRepository dependenciaRepository;
    private final com.proyecto.vistobueno.repositories.ContactoCorreoRepository contactoCorreoRepository;
    private final BitacoraAuditoriaService auditoriaService;
    private final UsuarioRepository usuarioRepository;
    private final UsuarioSistemaRepository usuarioSistemaRepository;
    private final ConfiguracionInstitucionalService configService;

    public PlantillaController(DependenciaRepository dependenciaRepository,
                               com.proyecto.vistobueno.repositories.ContactoCorreoRepository contactoCorreoRepository,
                               BitacoraAuditoriaService auditoriaService,
                               UsuarioRepository usuarioRepository,
                               UsuarioSistemaRepository usuarioSistemaRepository,
                               ConfiguracionInstitucionalService configService) {
        this.dependenciaRepository = dependenciaRepository;
        this.contactoCorreoRepository = contactoCorreoRepository;
        this.auditoriaService = auditoriaService;
        this.usuarioRepository = usuarioRepository;
        this.usuarioSistemaRepository = usuarioSistemaRepository;
        this.configService = configService;
    }

    @PostConstruct
    public void asegurarPlantillasBase() {
        try {
            List<Dependencia> lista = dependenciaRepository.findAll();
            for (Dependencia dep : lista) {
                if (dep.getPlantillaHtml() == null || dep.getPlantillaHtml().isBlank()) {
                    dep.setPlantillaHtml(generarPlantillaPredeterminada(dep.getNombre()));
                    dependenciaRepository.save(dep);
                }
            }
        } catch (Exception ignored) {}
    }

    @GetMapping
    public String listar(Model model, Authentication auth) {
        asegurarPlantillasBase();
        model.addAttribute("dependencias", dependenciaRepository.findAll());
        model.addAttribute("nombreDirector", configService.getNombreDirector());
        model.addAttribute("cargoDirector", configService.getCargoDirector());
        model.addAttribute("rutaFirma", configService.getRutaFirma());
        model.addAttribute("firmaActiva", configService.isFirmaActiva());
        model.addAttribute("contactosAgenda", contactoCorreoRepository.findAllByOrderByAliasAsc());
        cargarUsuarioActual(model, auth);
        return "plantillas/lista";
    }

    @GetMapping("/editar/{id}")
    public String editar(@PathVariable("id") Long id, Model model, Authentication auth) {
        Dependencia dep = dependenciaRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Dependencia no encontrada: " + id));
        if (dep.getPlantillaHtml() == null || dep.getPlantillaHtml().isBlank()) {
            dep.setPlantillaHtml(generarPlantillaPredeterminada(dep.getNombre()));
        }
        model.addAttribute("dependencia", dep);
        model.addAttribute("nombreDirector", configService.getNombreDirector());
        model.addAttribute("cargoDirector", configService.getCargoDirector());
        model.addAttribute("rutaFirma", configService.getRutaFirma());
        model.addAttribute("firmaActiva", configService.isFirmaActiva());
        model.addAttribute("contactosAgenda", contactoCorreoRepository.findAllByOrderByAliasAsc());
        cargarUsuarioActual(model, auth);
        return "plantillas/formulario";
    }

    /**
     * Genera y descarga un documento oficial de Microsoft Word (.docx) con el formato de la plantilla.
     * Permite al Superadministrador editar el oficio en Word de manera visual y segura.
     */
    @GetMapping("/descargar-word/{id}")
    public void descargarPlantillaWord(@PathVariable("id") Long id, HttpServletResponse response) throws IOException {
        Dependencia dep = dependenciaRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Dependencia no encontrada: " + id));

        XWPFDocument doc = new XWPFDocument();

        XWPFTable logos = doc.createTable(1, 2);
        logos.setWidth("100%");
        logos.removeBorders();
        agregarLogoWord(logos.getRow(0).getCell(0), "escudo-tonala.png", ParagraphAlignment.LEFT);
        agregarLogoWord(logos.getRow(0).getCell(1), "logo-tonala.png", ParagraphAlignment.RIGHT);

        // Encabezado institucional Tonalá
        XWPFParagraph pHeader = doc.createParagraph();
        pHeader.setAlignment(ParagraphAlignment.CENTER);
        XWPFRun r1 = pHeader.createRun();
        r1.setBold(true);
        r1.setFontSize(16);
        r1.setColor("822828");
        r1.setText("GOBIERNO MUNICIPAL DE TONALÁ, JALISCO");
        r1.addBreak();

        XWPFRun r2 = pHeader.createRun();
        r2.setBold(true);
        r2.setFontSize(13);
        r2.setColor("212529");
        r2.setText("DIRECCIÓN DE PADRÓN, LICENCIAS Y VISTO BUENO MUNICIPAL");
        r2.addBreak();

        XWPFRun r3 = pHeader.createRun();
        r3.setBold(true);
        r3.setFontSize(12);
        r3.setColor("822828");
        r3.setText("OFICIO DIRIGIDO A: " + dep.getNombre().toUpperCase());
        r3.addBreak();
        r3.addBreak();

        // Metadatos y folios
        XWPFParagraph pMeta = doc.createParagraph();
        pMeta.setAlignment(ParagraphAlignment.RIGHT);
        XWPFRun rMeta = pMeta.createRun();
        rMeta.setFontSize(10);
        rMeta.setText("Fecha de Emisión: {{FECHA}} | Folio Oficial: {{FOLIO_OFICIO}}");
        rMeta.addBreak();
        rMeta.setText("Expediente / Solicitud Vinculada: {{FOLIO_SOLICITUD}}");
        rMeta.addBreak();

        // Destinatario oficial
        XWPFParagraph pDest = doc.createParagraph();
        XWPFRun rDest = pDest.createRun();
        rDest.setBold(true);
        rDest.setFontSize(11);
        rDest.setText("C. TITULAR DE " + dep.getNombre().toUpperCase());
        rDest.addBreak();
        rDest.setText("PRESENTE.");
        rDest.addBreak();

        // Cuerpo del oficio
        XWPFParagraph pBody = doc.createParagraph();
        XWPFRun rBody = pBody.createRun();
        rBody.setFontSize(11);
        rBody.setText("Por medio del presente oficio se solicita a su digno cargo la emisión del dictamen técnico correspondiente al trámite de Visto Bueno Municipal para el siguiente establecimiento comercial:");
        rBody.addBreak();

        // Tabla de datos del establecimiento
        XWPFTable table = doc.createTable(4, 2);
        table.setWidth("100%");
        table.getRow(0).getCell(0).setText("Folio de Solicitud:");
        table.getRow(0).getCell(1).setText("{{FOLIO_SOLICITUD}}");
        table.getRow(1).getCell(0).setText("Razón Social:");
        table.getRow(1).getCell(1).setText("{{RAZON_SOCIAL}}");
        table.getRow(2).getCell(0).setText("Giro Comercial:");
        table.getRow(2).getCell(1).setText("{{GIRO}}");
        table.getRow(3).getCell(0).setText("Domicilio Oficial:");
        table.getRow(3).getCell(1).setText("{{DOMICILIO}}");

        // Párrafo de cierre normativo
        XWPFParagraph pConcl = doc.createParagraph();
        pConcl.setSpacingBefore(200);
        XWPFRun rConcl = pConcl.createRun();
        rConcl.setFontSize(11);
        rConcl.setText("Agradecemos remitir la respuesta formal dentro del cómputo normativo de días hábiles para la emisión del Visto Bueno Municipal de conformidad con los reglamentos vigentes.");
        rConcl.addBreak();
        rConcl.addBreak();

        // Bloque de Firma Oficial del Director
        XWPFParagraph pFirma = doc.createParagraph();
        pFirma.setAlignment(ParagraphAlignment.CENTER);
        XWPFRun rFirma = pFirma.createRun();
        rFirma.setBold(true);
        rFirma.setFontSize(11);
        rFirma.setText("ATENTAMENTE");
        rFirma.addBreak();
        rFirma.setText("[FIRMA DIGITAL OFICIAL]");
        rFirma.addBreak();
        rFirma.setText(configService.getNombreDirector());
        rFirma.addBreak();
        rFirma.setText(configService.getCargoDirector());
        rFirma.addBreak();
        rFirma.setFontSize(9);
        rFirma.setColor("555555");
        rFirma.setText("H. Ayuntamiento Constitucional de Tonalá, Jalisco");

        response.setContentType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        String safeName = dep.getNombre().replaceAll("[^a-zA-Z0-9_]", "_");
        response.setHeader("Content-Disposition", "attachment; filename=\"Plantilla_" + safeName + "_Tonala.docx\"");
        doc.write(response.getOutputStream());
        doc.close();
    }

    /**
     * Procesa un archivo Word (.docx) subido por el Superadministrador y lo convierte automáticamente
     * en el formato oficial de la dependencia sin riesgo de borrar o alterar código HTML manualmente.
     */
    @PostMapping("/subir-word")
    public String subirPlantillaWord(@RequestParam("dependenciaId") Long id,
                                     @RequestParam("archivoWord") MultipartFile archivoWord,
                                     HttpServletRequest request,
                                     Authentication auth,
                                     RedirectAttributes redirectAttributes) {
        try {
            if (archivoWord == null || archivoWord.isEmpty()) {
                redirectAttributes.addFlashAttribute("mensajeError", "Debe seleccionar un archivo Word (.docx) válido.");
                return "redirect:/plantillas/editar/" + id;
            }

            Dependencia dep = dependenciaRepository.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Dependencia no encontrada: " + id));

            XWPFDocument doc = new XWPFDocument(archivoWord.getInputStream());
            StringBuilder sb = new StringBuilder();
            sb.append("<div style=\"font-family: 'Segoe UI', Arial, sans-serif; max-width: 700px; margin: 0 auto; border: 2px solid #822828; border-radius: 6px; overflow: hidden; background: #ffffff;\">\n");
            sb.append("  <div style=\"background-color: #822828; color: #ffffff; padding: 18px 24px; text-align: center; border-bottom: 3px solid #c59b27;\">\n");
            sb.append("    <h3 style=\"color: #ffffff; margin: 0; font-size: 1.3rem; letter-spacing: 1px;\">GOBIERNO MUNICIPAL DE TONALÁ, JALISCO</h3>\n");
            sb.append("    <h4 style=\"margin: 6px 0; color: #ffffff; font-weight: 600;\">").append(dep.getNombre().toUpperCase()).append("</h4>\n");
            sb.append("    <p style=\"margin: 0; font-size: 0.82rem; color: #f8fafc;\">COORDINACIÓN DE PADRÓN, LICENCIAS Y VISTO BUENO MUNICIPAL</p>\n");
            sb.append("  </div>\n");
            sb.append("  <div style=\"padding: 24px; color: #212529; line-height: 1.6;\">\n");

            for (XWPFParagraph p : doc.getParagraphs()) {
                String text = p.getText().trim();
                if (!text.isEmpty()) {
                    sb.append("    <p style=\"margin-bottom: 12px;\">").append(text).append("</p>\n");
                }
            }

            for (XWPFTable t : doc.getTables()) {
                sb.append("    <table style=\"width: 100%; border-collapse: collapse; margin: 15px 0; font-size: 14px;\">\n");
                for (XWPFTableRow r : t.getRows()) {
                    sb.append("      <tr>\n");
                    for (XWPFTableCell c : r.getTableCells()) {
                        sb.append("        <td style=\"padding: 8px 12px; border: 1px solid #dee2e6;\">").append(c.getText()).append("</td>\n");
                    }
                    sb.append("      </tr>\n");
                }
                sb.append("    </table>\n");
            }

            sb.append("    <div style=\"text-align: center; margin-top: 25px;\">\n");
            sb.append("      <p style=\"margin: 0;\"><strong>ATENTAMENTE</strong><br>").append(configService.getNombreDirector()).append("<br>").append(configService.getCargoDirector()).append("<br>H. Ayuntamiento Constitucional de Tonalá, Jalisco</p>\n");
            sb.append("    </div>\n");
            sb.append("  </div>\n");
            sb.append("  <div style=\"background-color: #212529; color: #ffffff; padding: 10px; text-align: center; font-size: 11px;\">\n");
            sb.append("    H. Ayuntamiento Constitucional de Tonalá, Jalisco &bull; Sistema de Visto Bueno Municipal\n");
            sb.append("  </div>\n");
            sb.append("</div>");

            doc.close();

            dep.setPlantillaHtml(sb.toString());
            dependenciaRepository.save(dep);

            Usuario usuario = (auth != null)
                    ? usuarioRepository.findByNumeroEmpleado(auth.getName()).orElse(null)
                    : null;
            auditoriaService.registrar(
                    usuario,
                    "PLANTILLAS",
                    "IMPORTAR_WORD",
                    "Plantilla Word importada para la dependencia: " + dep.getNombre(),
                    request.getRemoteAddr()
            );

            redirectAttributes.addFlashAttribute("mensajeExito",
                    "¡Plantilla Word importada y aplicada exitosamente para " + dep.getNombre() + "! Se preservó la estructura sin riesgo de errores de código.");
        } catch (Exception e) {
            log.error("Error al procesar plantilla Word: {}", e.getMessage(), e);
            redirectAttributes.addFlashAttribute("mensajeError", "Error al procesar archivo Word: " + e.getMessage());
        }
        return "redirect:/plantillas/editar/" + id;
    }

    @PostMapping("/guardar")
    public String guardar(@ModelAttribute Dependencia dependencia,
                          HttpServletRequest request,
                          Authentication auth,
                          RedirectAttributes redirectAttributes) {
        try {
            Dependencia existente = dependenciaRepository.findById(dependencia.getId())
                    .orElseThrow(() -> new IllegalArgumentException("Dependencia no encontrada"));

            existente.setNombre(dependencia.getNombre());
            existente.setCorreoContacto(dependencia.getCorreoContacto());
            existente.setPrefijoFolio(dependencia.getPrefijoFolio());
            existente.setPlantillaHtml(dependencia.getPlantillaHtml());

            dependenciaRepository.save(existente);

            Usuario usuario = null;
            if (auth != null) {
                usuario = usuarioRepository.findByNumeroEmpleado(auth.getName()).orElse(null);
            }

            auditoriaService.registrar(
                    usuario,
                    "PLANTILLAS",
                    "ACTUALIZAR",
                    "Plantilla oficial actualizada para la dependencia: " + existente.getNombre(),
                    request.getRemoteAddr()
            );

            redirectAttributes.addFlashAttribute("mensajeExito",
                    "Plantilla oficial de " + existente.getNombre() + " guardada exitosamente.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("mensajeError", "Error al guardar plantilla: " + e.getMessage());
        }
        return "redirect:/plantillas";
    }

    private void agregarLogoWord(XWPFTableCell celda, String archivo, ParagraphAlignment alineacion) throws IOException {
        var recurso = new org.springframework.core.io.ClassPathResource("static/images/" + archivo);
        try (var entrada = recurso.getInputStream()) {
            byte[] bytes = entrada.readAllBytes();
            var imagen = ImageIO.read(new ByteArrayInputStream(bytes));
            double escala = 36.0 / Math.max(imagen.getWidth(), imagen.getHeight());
            XWPFParagraph parrafo = celda.getParagraphs().get(0);
            parrafo.setAlignment(alineacion);
            parrafo.createRun().addPicture(new ByteArrayInputStream(bytes), Document.PICTURE_TYPE_PNG, archivo,
                    Units.toEMU(imagen.getWidth() * escala), Units.toEMU(imagen.getHeight() * escala));
        } catch (org.apache.poi.openxml4j.exceptions.InvalidFormatException e) {
            throw new IOException("No se pudo insertar el logotipo " + archivo, e);
        }
    }

    private String generarPlantillaPredeterminada(String nombreDependencia) {
        return "<div style=\"font-family: 'Segoe UI', Arial, sans-serif; max-width: 700px; margin: 0 auto; border: 2px solid #822828; border-radius: 6px; overflow: hidden; background: #ffffff;\">\n" +
                "  <div style=\"background-color: #822828; color: #ffffff; padding: 18px 24px; text-align: center; border-bottom: 3px solid #c59b27;\">\n" +
                "    <h3 style=\"color: #ffffff; margin: 0; font-size: 1.3rem; letter-spacing: 1px;\">GOBIERNO MUNICIPAL DE TONALÁ, JALISCO</h3>\n" +
                "    <h4 style=\"margin: 6px 0; color: #ffffff; font-weight: 600;\">" + nombreDependencia.toUpperCase() + "</h4>\n" +
                "    <p style=\"margin: 0; font-size: 0.82rem; color: #f8fafc;\">COORDINACIÓN DE PADRÓN, LICENCIAS Y VISTO BUENO MUNICIPAL</p>\n" +
                "  </div>\n" +
                "  <div style=\"padding: 24px; color: #212529; line-height: 1.6;\">\n" +
                "    <p style=\"text-align: right; font-size: 0.9rem; margin-bottom: 20px;\"><strong>Fecha:</strong> {{FECHA}} | <strong>Folio Oficial:</strong> {{FOLIO_OFICIO}}</p>\n" +
                "    <p><strong>C. TITULAR DE " + nombreDependencia.toUpperCase() + "</strong><br>PRESENTE.</p>\n" +
                "    <p>Por medio del presente oficio se solicita a su digno cargo la emisión del dictamen técnico correspondiente a la solicitud oficial <strong>{{FOLIO_SOLICITUD}}</strong> para el siguiente establecimiento comercial:</p>\n" +
                "    <table style=\"width: 100%; border-collapse: collapse; margin: 15px 0; font-size: 14px;\">\n" +
                "      <tr style=\"background: #f8f9fa;\"><td style=\"padding: 8px 12px; border: 1px solid #dee2e6; width: 32%;\"><strong>Razón Social:</strong></td><td style=\"padding: 8px 12px; border: 1px solid #dee2e6;\">{{RAZON_SOCIAL}}</td></tr>\n" +
                "      <tr><td style=\"padding: 8px 12px; border: 1px solid #dee2e6;\"><strong>Giro Comercial:</strong></td><td style=\"padding: 8px 12px; border: 1px solid #dee2e6;\">{{GIRO}}</td></tr>\n" +
                "      <tr style=\"background: #f8f9fa;\"><td style=\"padding: 8px 12px; border: 1px solid #dee2e6;\"><strong>Domicilio:</strong></td><td style=\"padding: 8px 12px; border: 1px solid #dee2e6;\">{{DOMICILIO}}</td></tr>\n" +
                "    </table>\n" +
                "    <p>Agradecemos remitir la respuesta formal dentro del cómputo de días hábiles normativos para la emisión del Visto Bueno Municipal.</p>\n" +
                "    <br>\n" +
                "    <div style=\"text-align: center; margin-top: 25px;\">\n" +
                "      <p style=\"margin: 0;\"><strong>ATENTAMENTE</strong><br>" + configService.getNombreDirector() + "<br>" + configService.getCargoDirector() + "<br>H. Ayuntamiento Constitucional de Tonalá, Jalisco</p>\n" +
                "    </div>\n" +
                "    <div style=\"background-color: #f8f9fa; border-left: 4px solid #c59b27; padding: 10px; margin-top: 25px; font-size: 11px; color: #6c757d;\">\n" +
                "      <strong>Aviso Institucional:</strong> Documento oficial emitido bajo los lineamientos del Gobierno de Tonalá.\n" +
                "    </div>\n" +
                "  </div>\n" +
                "  <div style=\"background-color: #212529; color: #ffffff; padding: 10px; text-align: center; font-size: 11px;\">\n" +
                "    H. Ayuntamiento Constitucional de Tonalá, Jalisco &bull; Sistema de Visto Bueno Municipal\n" +
                "  </div>\n" +
                "</div>";
    }

    private void cargarUsuarioActual(Model model, Authentication auth) {
        if (auth != null) {
            usuarioSistemaRepository.findByNumeroEmpleado(auth.getName())
                    .ifPresent(u -> model.addAttribute("usuarioActual", u));
        }
    }
}
