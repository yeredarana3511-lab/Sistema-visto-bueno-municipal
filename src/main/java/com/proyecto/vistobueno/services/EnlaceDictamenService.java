package com.proyecto.vistobueno.services;

import com.proyecto.vistobueno.entities.ConfiguracionInstitucional;
import com.proyecto.vistobueno.repositories.ConfiguracionInstitucionalRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

@Service
public class EnlaceDictamenService {

    private static final String CLAVE_CONFIG = "firma_enlaces_dictamen_v1";
    private static final Base64.Encoder CODIFICADOR = Base64.getUrlEncoder().withoutPadding();

    private final ConfiguracionInstitucionalRepository configuracion;
    private final String urlPublica;
    private byte[] clave;

    public EnlaceDictamenService(ConfiguracionInstitucionalRepository configuracion,
                                 @Value("${APP_URL_PUBLICA:http://localhost:8080}") String urlPublica) {
        this.configuracion = configuracion;
        this.urlPublica = urlPublica;
    }

    @PostConstruct
    void cargarClave() {
        var guardada = configuracion.findByClave(CLAVE_CONFIG);
        if (guardada.isEmpty()) {
            byte[] nuevaClave = new byte[32];
            new SecureRandom().nextBytes(nuevaClave);
            try {
                guardada = java.util.Optional.of(configuracion.saveAndFlush(
                        new ConfiguracionInstitucional(CLAVE_CONFIG, CODIFICADOR.encodeToString(nuevaClave))));
            } catch (DataIntegrityViolationException concurrencia) {
                // Otro nodo pudo haber inicializado la clave.
                guardada = configuracion.findByClave(CLAVE_CONFIG);
                if (guardada.isEmpty()) {
                    throw concurrencia;
                }
            }
        }
        clave = Base64.getUrlDecoder().decode(guardada.orElseThrow().getValor());
    }

    public String generar(String folio, String estado) {
        long vence = Instant.now().plus(Duration.ofDays(30)).getEpochSecond();
        return UriComponentsBuilder.fromHttpUrl(urlPublica)
                .pathSegment("solicitudes", "dictamen-para-imprimir", "{folio}")
                .queryParam("estado", estado)
                .queryParam("vence", vence)
                .queryParam("firma", firmar(folio, estado, vence))
                .encode()
                .buildAndExpand(folio)
                .toUriString();
    }

    public boolean esValido(String folio, String estado, long vence, String firma) {
        if (Instant.now().getEpochSecond() >= vence
                || !("EN_PROCESO".equals(estado) || "CERRADO".equals(estado))
                || !firma.matches("[A-Za-z0-9_-]{43}")) {
            return false;
        }
        return MessageDigest.isEqual(firmar(folio, estado, vence).getBytes(StandardCharsets.US_ASCII),
                firma.getBytes(StandardCharsets.US_ASCII));
    }

    private String firmar(String folio, String estado, long vence) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(clave, "HmacSHA256"));
            String datos = vence + "\n" + estado + "\n" + folio;
            return CODIFICADOR.encodeToString(mac.doFinal(datos.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo firmar el enlace del dictamen", e);
        }
    }
}
