package com.proyecto.vistobueno.controllers;

import com.proyecto.vistobueno.entities.Establecimiento;
import com.proyecto.vistobueno.entities.Oficio;
import com.proyecto.vistobueno.entities.Solicitud;
import com.proyecto.vistobueno.repository.UsuarioSistemaRepository;
import com.proyecto.vistobueno.service.UserDetailsServiceImpl;
import com.proyecto.vistobueno.services.OcrService;
import com.proyecto.vistobueno.services.SolicitudService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SolicitudController.class)
@AutoConfigureMockMvc(addFilters = false)
class SolicitudImpresionTest {

    @Autowired
    private MockMvc mvc;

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

        mvc.perform(get("/solicitudes/imprimir/SOL-PRUEBA"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Imprimir Documento")))
                .andExpect(content().string(containsString("ALDAMA 17, COL. COYULA, C.P. 45402")))
                .andExpect(content().string(not(containsString("CURP"))))
                .andExpect(content().string(not(containsString("3333333333"))))
                .andExpect(content().string(containsString("ECO-2026-0001")))
                .andExpect(content().string(containsString("Sin dependencia")));
    }

    @Test
    void devuelve404CuandoElFolioNoExiste() throws Exception {
        mvc.perform(get("/solicitudes/imprimir/INEXISTENTE"))
                .andExpect(status().isNotFound());
    }
}
