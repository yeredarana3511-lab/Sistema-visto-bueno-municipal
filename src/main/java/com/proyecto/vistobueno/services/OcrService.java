package com.proyecto.vistobueno.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.vistobueno.dto.OcrResultDTO;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servicio de Procesamiento OCR Real (Optical Character Recognition)
 * Escanea imágenes cargadas mediante el motor Tesseract y mapea los datos a las celdas de la solicitud.
 */
@Service
public class OcrService {

    private static final Logger log = LoggerFactory.getLogger(OcrService.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Path uploadDir;
    private Path tessDataDir;

    public OcrService(@Value("${app.uploads.dir}") String uploadDir) {
        this.uploadDir = Path.of(uploadDir).toAbsolutePath().normalize().resolve("solicitudes");
        try {
            Files.createDirectories(this.uploadDir);
        } catch (IOException e) {
            log.error("No se pudo crear el directorio de subidas: {}", e.getMessage());
        }
    }

    /**
     * Guarda la imagen original en disco y ejecuta el escaneo OCR real sobre la imagen.
     */
    public OcrResultDTO procesarImagenSolicitud(MultipartFile archivo) throws IOException {
        if (archivo == null || archivo.isEmpty()) {
            throw new IllegalArgumentException("El archivo de solicitud no puede estar vacío.");
        }

        // 1. Guardar archivo original para preservar evidencia física
        String originalFilename = (archivo.getOriginalFilename() != null) ? archivo.getOriginalFilename() : "solicitud.jpg";
        String extension = "";
        int dotIndex = originalFilename.lastIndexOf('.');
        if (dotIndex >= 0) {
            extension = originalFilename.substring(dotIndex);
        }

        String uniqueFileName = "SOL_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 8) + extension;
        Path destino = uploadDir.resolve(uniqueFileName);
        Files.copy(archivo.getInputStream(), destino, StandardCopyOption.REPLACE_EXISTING);

        log.info("Archivo de solicitud guardado en: {}", destino.toAbsolutePath());

        // 2. Extraer texto real de la imagen usando el motor OCR Tesseract
        String textoExtraido = extraerTextoDeImagen(destino.toFile(), 3);

        // 3. Interpretar campos estructurados dinámicamente a partir del texto leído
        OcrResultDTO dto = interpretarDatosMunicipales(textoExtraido);
        if (!textoExtraido.isBlank() && (dto.getFolioSolicitud().isEmpty() || dto.getFolioContribuyente().isEmpty())) {
            // El modo disperso identifica por separado las celdas de la cabecera.
            String textoDisperso = extraerTextoDeImagen(destino.toFile(), 11);
            completarIdentificadores(dto, textoDisperso);
        }
        dto.setNombreArchivo(originalFilename);
        dto.setRutaImagen("/uploads/solicitudes/" + uniqueFileName);
        dto.setTextoExtraido(textoExtraido.isBlank()
                ? "No se pudo extraer texto del documento. Puedes completar los campos manualmente."
                : textoExtraido);

        return dto;
    }

    /**
     * Motor de extracción OCR real que analiza los píxeles de la imagen mediante Tesseract.
     */
    private String extraerTextoDeImagen(File file, int modoSegmentacion) {
        try {
            Tesseract tesseract = new Tesseract();
            tesseract.setDatapath(obtenerDirectorioTessData().toString());
            tesseract.setLanguage("spa");
            tesseract.setOcrEngineMode(1);
            tesseract.setPageSegMode(modoSegmentacion);
            String resultado = tesseract.doOCR(file);
            return resultado != null ? resultado : "";
        } catch (IOException | TesseractException | LinkageError e) {
            log.warn("Tesseract no pudo procesar el documento", e);
            return "";
        }
    }

    private synchronized Path obtenerDirectorioTessData() throws IOException {
        if (tessDataDir == null) {
            Path directorio = Files.createTempDirectory("vistobueno-tessdata-");
            directorio.toFile().deleteOnExit();
            for (String modelo : new String[]{"spa.traineddata", "osd.traineddata"}) {
                Path destino = directorio.resolve(modelo);
                destino.toFile().deleteOnExit();
                try (var contenido = new ClassPathResource("tessdata/" + modelo).getInputStream()) {
                    Files.copy(contenido, destino);
                }
            }
            tessDataDir = directorio;
        }
        return tessDataDir;
    }

    /**
     * Parsea los datos reales extraídos del documento oficial sin información preestablecida fija.
     */
    private static final String ETIQUETA_FOLIO = "FOLIO(?:\\h+(?:DE\\h+)?SOLICITUD)?"
            + "(?!\\h+(?:(?:DEL?|DE\\h+LA)\\h+)?(?:CONTRIBUYENTE|OFICIO|LICENCIA))"
            + "(?:\\h+(?:NO\\.?|N[°º.]|N[ÚU]M(?:ERO)?\\.?))?";
    private static final String ETIQUETA_CONTRIBUYENTE = "(?:(?:N[ÚU]M(?:ERO)?\\.?|NO\\.?|N[°º.]|FOLIO)\\h*(?:(?:DEL?|DE\\h+LA)\\h+)?(?:CONTRIBUYENTE|LICENCIA|CONTROL)|CONTROL|CONTRIBUYENTE|LICENCIA(?:\\h+(?:NO\\.?|N[°º.]))?)";
    private static final String ETIQUETA_PROPIETARIO = "(?:NOMBRE\\h+(?:DEL|DE\\h+LA)\\h+(?:CONTRIBUYENTE|SOLICITANTE|PROPIETARIO)|PROPIETARIO|SOLICITANTE|NOMBRE(?!\\h+(?:COMERCIAL|DEL|DE)))";
    private static final String ETIQUETA_NEGOCIO = "(?:RAZ[ÓO]N\\h*SOCIAL|NOMBRE\\h+(?:(?:DEL|DE)\\h+(?:NEGOCIO|COMERCIO|ESTABLECIMIENTO)|COMERCIAL)|(?:^\\h*)ESTABLECIMIENTO)";
    private static final String ETIQUETA_GIRO = "GIRO(?:\\h+(?:PRINCIPAL|COMERCIAL))?(?!\\h+ANEXO)";
    private static final String ETIQUETA_GIRO_ANEXO = "GIROS?\\h*ANEXOS?";
    private static final String ETIQUETA_DOMICILIO = "(?:DOMICILIO(?:\\h+(?:DEL\\h+ESTABLECIMIENTO|COMERCIAL))?|DIRECCI[ÓO]N)";
    private static final String ETIQUETA_COLONIA = "(?:COLONIA|COL\\.)";
    private static final String ETIQUETA_CP = "(?:C\\.?\\h*P\\.?|C[ÓO]DIGO\\h+POSTAL)";
    private static final String ETIQUETAS = String.join("|", ETIQUETA_FOLIO, ETIQUETA_CONTRIBUYENTE,
            ETIQUETA_NEGOCIO, ETIQUETA_PROPIETARIO, ETIQUETA_GIRO_ANEXO, ETIQUETA_GIRO,
            ETIQUETA_DOMICILIO, ETIQUETA_COLONIA, ETIQUETA_CP, "TIPO\\h*(?:DE\\h*)?TR[ÁA]MITE",
            "FECHA(?:\\h+DE\\h+(?:SOLICITUD|EMISI[ÓO]N))?", "R\\.?F\\.?C\\.?", "CURP",
            "TEL(?:[ÉE]FONO)?\\.?", "CEL\\.?", "CORREO(?:\\h+ELECTR[ÓO]NICO)?", "OBSERVACIONES", "HORARIO",
            "SUPERFICIE", "MUNICIPIO", "ENTIDAD(?:\\h+FEDERATIVA)?", "FIRMA");
    private static final String ETIQUETAS_SIN_SEPARADOR = String.join("|",
            ETIQUETA_NEGOCIO, ETIQUETA_GIRO_ANEXO, "GIRO\\h+(?:PRINCIPAL|COMERCIAL)",
            "DOMICILIO\\h+(?:DEL\\h+ESTABLECIMIENTO|COMERCIAL)", "TIPO\\h*(?:DE\\h*)?TR[ÁA]MITE",
            "C[ÓO]DIGO\\h+POSTAL", "CORREO\\h+ELECTR[ÓO]NICO",
            "R\\.?F\\.?C\\.?(?=\\h|$)", "CURP(?=\\h|$)",
            "TEL(?:[ÉE]FONO)?\\.?(?=\\h|$)", "CEL\\.?(?=\\h|$)",
            "SUPERFICIE(?=\\h|$)", "MANZANA(?=\\h|$)", "POBLACI[ÓO]N(?=\\h|$)");
    private static final Pattern SIGUIENTE_CAMPO = Pattern.compile(
            "(?iu)(?:^|[\\h|;,])(?:" + ETIQUETAS + ")(?:\\h*[:=]|\\h{2,}|\\h*$)|"
                    + "(?:^|[\\h|;,])\\b(?:" + ETIQUETAS_SIN_SEPARADOR + ")(?=\\h|$)");
    private static final Pattern LINEA_CON_ETIQUETA = Pattern.compile(
            "(?iu)^\\h*(?:" + ETIQUETAS + ")(?:\\h*[:=]|\\h+|$)");
    private static final Pattern IDENTIFICADOR = Pattern.compile("(?i)(?=[A-Z0-9/_-]*\\d)[A-Z0-9]+(?:[/_-][A-Z0-9]+)*");
    private static final Pattern CODIGO_POSTAL = Pattern.compile(
            "(?iu)(?<![\\p{L}\\d])" + ETIQUETA_CP + "\\h*[:.]?\\h*(\\d{5})(?!\\d)");

    OcrResultDTO interpretarDatosMunicipales(String texto) {
        OcrResultDTO dto = new OcrResultDTO();
        String documento = texto == null ? "" : texto;

        completarIdentificadores(dto, documento);
        dto.setPropietario(leerCampo(documento, ETIQUETA_PROPIETARIO));
        dto.setRazonSocial(leerCampo(documento, ETIQUETA_NEGOCIO));

        String giro = leerCampo(documento, ETIQUETA_GIRO);
        String anexo = leerCampo(documento, ETIQUETA_GIRO_ANEXO);
        dto.setGiro(anexo.isEmpty() ? giro : giro.isEmpty() ? anexo : giro + " - " + anexo);

        String domicilio = leerCampo(documento, ETIQUETA_DOMICILIO);
        Matcher cpEnDomicilio = CODIGO_POSTAL.matcher(domicilio);
        String cp = cpEnDomicilio.find() ? cpEnDomicilio.group(1) : "";
        domicilio = cpEnDomicilio.replaceAll("").replaceAll("[\\h,;]+$", "");

        String colonia = leerCampo(documento, ETIQUETA_COLONIA);
        Matcher cpEnColonia = CODIGO_POSTAL.matcher(colonia);
        if (cp.isEmpty() && cpEnColonia.find()) {
            cp = cpEnColonia.group(1);
        }
        colonia = cpEnColonia.replaceAll("").replaceAll("[\\h,;]+$", "");
        if (!colonia.isEmpty() && !domicilio.toLowerCase(Locale.ROOT).contains(colonia.toLowerCase(Locale.ROOT))) {
            domicilio += (domicilio.isEmpty() ? "" : ", ") + "COL. " + colonia;
        }
        if (cp.isEmpty()) {
            Matcher codigo = Pattern.compile("^\\d{5}(?!\\d)").matcher(leerCampo(documento, ETIQUETA_CP));
            cp = codigo.find() ? codigo.group() : "";
        }
        if (!cp.isEmpty() && !Pattern.compile("(?<!\\d)" + cp + "(?!\\d)").matcher(domicilio).find()) {
            domicilio += (domicilio.isEmpty() ? "" : ", ") + "C.P. " + cp;
        }
        dto.setDireccion(domicilio);

        dto.setPorcentajeConfiabilidad(calcularConfiabilidadDinamica(documento));
        dto.setRequiereEcologia(true);
        dto.setRequiereReglamentos(true);
        dto.setRequiereProteccionCivil(true);
        return dto;
    }

    private void completarIdentificadores(OcrResultDTO dto, String documento) {
        if (dto.getFolioSolicitud() == null || dto.getFolioSolicitud().isEmpty()) {
            dto.setFolioSolicitud(leerIdentificador(documento, ETIQUETA_FOLIO, "SOL-"));
        }
        if (dto.getFolioContribuyente() == null || dto.getFolioContribuyente().isEmpty()) {
            dto.setFolioContribuyente(leerIdentificador(documento, ETIQUETA_CONTRIBUYENTE, "CONT-"));
        }
    }

    private String leerIdentificador(String documento, String etiqueta, String prefijo) {
        String valor = leerCampo(documento, etiqueta);
        Matcher identificador = IDENTIFICADOR.matcher(valor);
        if (!identificador.lookingAt()) {
            return "";
        }
        String codigo = identificador.group().toUpperCase(Locale.ROOT).replace('/', '-');
        return codigo.startsWith(prefijo) ? codigo : prefijo + codigo;
    }

    private String leerCampo(String documento, String etiqueta) {
        Pattern campo = Pattern.compile(
                "(?ium)(?:^\\h*|[|;]\\h*|\\h{2,}|(?<=[\\h,])(?=(?:" + etiqueta + ")\\h*[:=]))(?:"
                        + etiqueta + ")(?:\\h*[:=]\\h*|\\h+|\\h*$)(?=([^\\r\\n]*))");
        Matcher coincidencias = campo.matcher(documento);
        while (coincidencias.find()) {
            String valor = coincidencias.group(1);
            if (valor.isBlank()) {
                // Algunos formatos imprimen el valor inmediatamente debajo de la etiqueta.
                String resto = documento.substring(coincidencias.end(1));
                if (resto.startsWith("\n") || resto.startsWith("\r")) {
                    String siguienteLinea = resto.stripLeading().split("\\R", 2)[0];
                    if (!LINEA_CON_ETIQUETA.matcher(siguienteLinea).find()) {
                        valor = siguienteLinea;
                    }
                }
            }
            Matcher fin = SIGUIENTE_CAMPO.matcher(valor);
            if (fin.find()) {
                valor = valor.substring(0, fin.start());
            }
            valor = limpiarTextoOcr(valor).replaceAll("[|;,]+$", "").trim();
            if (!valor.isEmpty()) {
                return valor;
            }
        }
        return "";
    }

    private String limpiarTextoOcr(String entrada) {
        if (entrada == null) return "";
        return entrada.replaceAll("[\\r\\n]+", " ")
                      .replaceAll("\\s{2,}", " ")
                      .replaceAll("^[:.\\-_\\s]+", "")
                      .trim();
    }

    private BigDecimal calcularConfiabilidadDinamica(String texto) {
        if (texto == null || texto.trim().isEmpty()) {
            return BigDecimal.valueOf(10.00).setScale(2, RoundingMode.HALF_UP);
        }
        int tokensEncontrados = 0;
        String t = texto.toUpperCase();
        if (t.contains("GOBIERNO") || t.contains("TONALA")) tokensEncontrados++;
        if (t.contains("LICENCIA") || t.contains("SOLICITUD")) tokensEncontrados++;
        if (t.contains("FOLIO") || t.contains("CONTROL")) tokensEncontrados++;
        if (t.contains("CONTRIBUYENTE") || t.contains("NOMBRE")) tokensEncontrados++;
        if (t.contains("DOMICILIO") || t.contains("COLONIA")) tokensEncontrados++;
        if (t.contains("GIRO")) tokensEncontrados++;

        double score = 55.0 + (tokensEncontrados * 7.5);
        score = Math.min(99.0, Math.max(25.0, score));
        return BigDecimal.valueOf(score).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Convierte el DTO a formato JSON para almacenar en la columna datos_ocr_json.
     */
    public String convertirOcrAJson(OcrResultDTO dto) {
        try {
            Map<String, Object> data = new HashMap<>();
            data.put("folioSolicitud", dto.getFolioSolicitud());
            data.put("folioContribuyente", dto.getFolioContribuyente());
            data.put("razonSocial", dto.getRazonSocial());
            data.put("giro", dto.getGiro());
            data.put("direccion", dto.getDireccion());
            data.put("propietario", dto.getPropietario());
            data.put("porcentajeConfiabilidad", dto.getPorcentajeConfiabilidad());
            data.put("nombreArchivo", dto.getNombreArchivo());
            data.put("rutaImagen", dto.getRutaImagen());
            data.put("requiereEcologia", dto.isRequiereEcologia());
            data.put("requiereReglamentos", dto.isRequiereReglamentos());
            data.put("requiereProteccionCivil", dto.isRequiereProteccionCivil());
            return objectMapper.writeValueAsString(data);
        } catch (Exception e) {
            log.error("Error serializando OCR a JSON: {}", e.getMessage());
            return "{}";
        }
    }
}
