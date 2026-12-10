package com.proyecto.vistobueno.services;

import com.proyecto.vistobueno.entities.ConfiguracionInstitucional;
import com.proyecto.vistobueno.repositories.ConfiguracionInstitucionalRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

@Service
public class ConfiguracionInstitucionalService {

    private static final Logger log = LoggerFactory.getLogger(ConfiguracionInstitucionalService.class);

    private final ConfiguracionInstitucionalRepository repository;

    public ConfiguracionInstitucionalService(ConfiguracionInstitucionalRepository repository) {
        this.repository = repository;
    }

    @PostConstruct
    public void inicializar() {
        asegurarValor("director_nombre", "Lic. Roberto Carlos Morales Gómez");
        asegurarValor("director_cargo", "Director de Padrón, Licencias y Visto Bueno Municipal");
        asegurarValor("director_firma_ruta", "/images/firma_director.png");
        asegurarValor("firma_activa", "false");
    }

    private void asegurarValor(String clave, String valorPredeterminado) {
        try {
            if (repository.findByClave(clave).isEmpty()) {
                repository.save(new ConfiguracionInstitucional(clave, valorPredeterminado));
            }
        } catch (Exception e) {
            log.warn("Aviso al asegurar configuración {}: {}", clave, e.getMessage());
        }
    }

    public String getNombreDirector() {
        return repository.findByClave("director_nombre")
                .map(ConfiguracionInstitucional::getValor)
                .orElse("Lic. Roberto Carlos Morales Gómez");
    }

    public String getCargoDirector() {
        return repository.findByClave("director_cargo")
                .map(ConfiguracionInstitucional::getValor)
                .orElse("Director de Padrón, Licencias y Visto Bueno Municipal");
    }

    public String getRutaFirma() {
        return repository.findByClave("director_firma_ruta")
                .map(ConfiguracionInstitucional::getValor)
                .orElse("/images/firma_director.png");
    }

    public boolean isFirmaActiva() {
        return repository.findByClave("firma_activa")
                .map(c -> Boolean.parseBoolean(c.getValor()))
                .orElse(false);
    }

    @Transactional
    public void actualizarDirector(String nombre, String cargo, boolean activa) {
        guardarOActualizar("director_nombre", nombre);
        guardarOActualizar("director_cargo", cargo);
        guardarOActualizar("firma_activa", String.valueOf(activa));
    }

    @Transactional
    public void guardarOActualizar(String clave, String valor) {
        ConfiguracionInstitucional config = repository.findByClave(clave)
                .orElse(new ConfiguracionInstitucional(clave, valor));
        config.setValor(valor);
        repository.save(config);
    }

    /**
     * Guarda la imagen de la firma digital de forma permanente para que quede fija
     * y no requiera ser subida repetidamente.
     */
    public boolean guardarArchivoFirma(MultipartFile archivoFirma) {
        if (archivoFirma == null || archivoFirma.isEmpty()) {
            return false;
        }
        try {
            String destinoSrc = "src/main/resources/static/images/firma_director.png";
            Path pathSrc = Paths.get(destinoSrc);
            Files.createDirectories(pathSrc.getParent());
            Files.copy(archivoFirma.getInputStream(), pathSrc, StandardCopyOption.REPLACE_EXISTING);

            // También copiamos a target si existe para recarga en caliente inmediata
            Path pathTarget = Paths.get("target/classes/static/images/firma_director.png");
            if (Files.exists(pathTarget.getParent())) {
                Files.copy(archivoFirma.getInputStream(), pathTarget, StandardCopyOption.REPLACE_EXISTING);
            }

            guardarOActualizar("director_firma_ruta", "/images/firma_director.png");
            log.info("Firma digital institucional actualizada permanentemente.");
            return true;
        } catch (IOException e) {
            log.error("Error al guardar archivo de firma: {}", e.getMessage(), e);
            return false;
        }
    }
}
