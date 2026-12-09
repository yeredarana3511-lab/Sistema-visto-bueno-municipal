package com.proyecto.vistobueno.controllers;

import com.proyecto.vistobueno.config.SecurityConfig;
import com.proyecto.vistobueno.entities.ConfiguracionInstitucional;
import com.proyecto.vistobueno.entities.Establecimiento;
import com.proyecto.vistobueno.entities.Oficio;
import com.proyecto.vistobueno.entities.Solicitud;
import com.proyecto.vistobueno.repository.UsuarioSistemaRepository;
import com.proyecto.vistobueno.service.UserDetailsServiceImpl;
import com.proyecto.vistobueno.repositories.ConfiguracionInstitucionalRepository;
import com.proyecto.vistobueno.services.EnlaceDictamenService;
import com.proyecto.vistobueno.services.OcrService;
import com.proyecto.vistobueno.services.SolicitudService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import java.net.URI;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SolicitudController.class)
@Import({SecurityConfig.class, EnlaceDictamenService.class, SolicitudImpresionTest.ConfiguracionPrueba.class})
class SolicitudImpresionTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private EnlaceDictamenService enlacesDictamen;

    @TestConfiguration
    static class ConfiguracionPrueba {
        @Bean
        ConfiguracionInstitucionalRepository configuracionInstitucionalRepository() {
            var repositorio = org.mockito.Mockito.mock(ConfiguracionInstitucionalRepository.class);
            String clave = Base64.getUrlEncoder().encodeToString(new byte[32]);
            when(repositorio.findByClave("firma_enlaces_dictamen_v1"))
                    .thenReturn(Optional.of(new ConfiguracionInstitucional("firma_enlaces_dictamen_v1", clave)));
            return repositorio;
        }
    }

    @MockBean
    private SolicitudService solicitudService;
    @MockBean
    private OcrService ocrService;
    @MockBean
    private UsuarioSistemaRepository usuarioRepository;
    @MockBean
    private UserDetailsServiceImpl userDetailsService;

    @Test
    void imprimeUnaSolicitudConSusOficios() throws Exception {
        Solicitud solicitud = new Solicitud();
        solicitud.setFolioSolicitud("SOL-PRUEBA");
        var establecimiento = new Establecimiento();
        // JPA carga el domicilio heredado directamente en el campo.
        org.springframework.test.util.ReflectionTestUtils.setField(establecimiento, "direccion",
                "ALDAMA 17 CURP AAAA000000AAAAAA00, COL. COYULA C.P. 45402 TEL. 3333333333");
        solicitud.setEstablecimiento(establecimiento);
        Oficio oficio = new Oficio();
        oficio.setFolioOficio("ECO-2026-0001");
        when(solicitudService.buscarPorFolio("SOL-PRUEBA")).thenReturn(Optional.of(solicitud));
        when(solicitudService.listarOficiosVinculados("SOL-PRUEBA")).thenReturn(List.of(oficio));

        mvc.perform(get("/solicitudes/imprimir/SOL-PRUEBA").session(sesionAutenticada()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Imprimir Documento")))
                .andExpect(content().string(containsString("ALDAMA 17, COL. COYULA, C.P. 45402")))
                .andExpect(content().string(not(containsString("CURP"))))
                .andExpect(content().string(not(containsString("3333333333"))))
                .andExpect(content().string(containsString("ECO-2026-0001")))
                .andExpect(content().string(containsString("Sin dependencia")));
    }

    @Test
    void pideInicioDeSesionParaImprimirYConsultarAdjuntos() throws Exception {
        mvc.perform(get("/solicitudes/imprimir/SOL-PRUEBA"))
                .andExpect(redirectedUrl("http://localhost/login"));
        mvc.perform(get("/uploads/solicitudes/prueba.png"))
                .andExpect(redirectedUrl("http://localhost/login"));
    }

    @Test
    void enlaceDelCorreoAbreSoloSuDictamenSinSesion() throws Exception {
        Solicitud solicitud = new Solicitud();
        solicitud.setFolioSolicitud("SOL-PRUEBA");
        solicitud.setEstado("CERRADO");
        when(solicitudService.buscarPorFolio("SOL-PRUEBA")).thenReturn(Optional.of(solicitud));
        when(solicitudService.listarOficiosVinculados("SOL-PRUEBA")).thenReturn(List.of());

        String enlace = enlacesDictamen.generar("SOL-PRUEBA", "CERRADO");
        mvc.perform(get(URI.create(enlace)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Referrer-Policy", "no-referrer"))
                .andExpect(content().string(containsString("Imprimir Documento")))
                .andExpect(content().string(containsString("NO FAVORABLE / RECHAZADO")))
                .andExpect(content().string(not(containsString("Volver al Sistema"))));

        mvc.perform(get(URI.create(enlace.replace("SOL-PRUEBA", "SOL-OTRO"))))
                .andExpect(status().isNotFound());
        mvc.perform(get(URI.create(enlace.replaceFirst("vence=\\d+", "vence=1"))))
                .andExpect(status().isNotFound());

        solicitud.setEstado("EN_PROCESO");
        mvc.perform(get(URI.create(enlace))).andExpect(status().isNotFound());
        mvc.perform(get(URI.create(enlacesDictamen.generar("SOL-PRUEBA", "EN_PROCESO"))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("APROBADO / FAVORABLE")));
    }

    private MockHttpSession sesionAutenticada() {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "SEC-PRUEBA", null, AuthorityUtils.createAuthorityList("ROLE_SECRETARIA")));
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        return session;
    }

    @Test
    void devuelve404CuandoElFolioNoExiste() throws Exception {
        mvc.perform(get("/solicitudes/imprimir/INEXISTENTE").session(sesionAutenticada()))
                .andExpect(status().isNotFound());
    }
}
