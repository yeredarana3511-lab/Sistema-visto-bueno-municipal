package com.proyecto.vistobueno.controllers;

import com.proyecto.vistobueno.dto.OficioResumenDTO;
import com.proyecto.vistobueno.entities.Dependencia;
import com.proyecto.vistobueno.entities.Oficio;
import com.proyecto.vistobueno.repositories.UsuarioRepository;
import com.proyecto.vistobueno.repository.UsuarioSistemaRepository;
import com.proyecto.vistobueno.service.UserDetailsServiceImpl;
import com.proyecto.vistobueno.services.BitacoraAuditoriaService;
import com.proyecto.vistobueno.services.OficioService;
import com.proyecto.vistobueno.services.RespuestasGmailService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OficioController.class)
@AutoConfigureMockMvc(addFilters = false)
class OficioControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockBean
    private OficioService oficioService;
    @MockBean
    private RespuestasGmailService respuestasGmailService;
    @MockBean
    private UsuarioSistemaRepository usuarioSistemaRepository;
    @MockBean
    private UsuarioRepository usuarioRepository;
    @MockBean
    private BitacoraAuditoriaService auditoriaService;
    @MockBean
    private UserDetailsServiceImpl userDetailsService;

    @AfterEach
    void limpiarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void supervisorVeRespuestasDeLaDependenciaSeleccionada() throws Exception {
        var auth = autenticar("ROLE_SUPERVISOR");
        var ecologia = oficio(1L, "Ecología", "ECO");
        var inspeccion = oficio(2L, "Inspección y Reglamentos", "IR");
        ecologia.getOficio().setNumeroRespuesta("RESP-101");
        ecologia.getOficio().setObservacionesRespuesta("Revisión de campo terminada");
        when(oficioService.obtenerResumenOficios()).thenReturn(List.of(ecologia, inspeccion));
        when(respuestasGmailService.estaConfigurado()).thenReturn(true);
        when(respuestasGmailService.consultar(List.of(ecologia))).thenReturn(List.of(
                new RespuestasGmailService.RespuestaCorreo("ECO-2026-0001", "ecologia@example.test",
                        "Re: Oficio [ECO-2026-0001]", LocalDateTime.of(2026, 11, 26, 10, 30), "<script>texto</script>")));

        mvc.perform(get("/oficios").param("dependencia", "eco").principal(auth))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("RESP-101")))
                .andExpect(content().string(containsString("Revisión de campo terminada")))
                .andExpect(content().string(containsString("Re: Oficio [ECO-2026-0001]")))
                .andExpect(content().string(containsString("&lt;script&gt;texto&lt;/script&gt;")))
                .andExpect(content().string(not(containsString("IR-2026-0001"))))
                .andExpect(content().string(not(containsString("Nueva Solicitud (OCR)"))))
                .andExpect(content().string(not(containsString("/oficios/enviar-correo"))));
    }

    @Test
    void combinaColorDelSemaforoConDependencia() throws Exception {
        var auth = autenticar("ROLE_SUPERVISOR");
        var rojoEco = oficio(1L, "Ecología", "ECO");
        rojoEco.setColorSemaforo("ROJO");
        var verdeEco = oficio(2L, "Ecología", "ECO");
        verdeEco.getOficio().setFolioOficio("ECO-2026-0002");
        var rojoIns = oficio(3L, "Inspección y Reglamentos", "IR");
        rojoIns.setColorSemaforo("ROJO");
        when(oficioService.obtenerResumenOficios()).thenReturn(List.of(rojoEco, verdeEco, rojoIns));

        mvc.perform(get("/oficios").param("dependencia", "eco").param("semaforo", "rojo").principal(auth))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("ECO-2026-0001")))
                .andExpect(content().string(not(containsString("ECO-2026-0002"))))
                .andExpect(content().string(not(containsString("IR-2026-0001"))));
    }

    @Test
    void secretariaVeLosTresEnviosIndividuales() throws Exception {
        var auth = autenticar("ROLE_SECRETARIA");
        when(oficioService.obtenerResumenOficios()).thenReturn(List.of(
                oficio(1L, "Ecología", "ECO"), oficio(2L, "Inspección y Reglamentos", "IR")));

        mvc.perform(get("/oficios").principal(auth))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Enviar por Gmail")))
                .andExpect(content().string(containsString("ECO-2026-0001 · SOL-0001")))
                .andExpect(content().string(containsString("IR-2026-0001 · SOL-0001")))
                .andExpect(content().string(containsString("Enviar a Ecología")))
                .andExpect(content().string(containsString("Enviar a Inspección y Reglamentos")))
                .andExpect(content().string(containsString("Enviar a Protección Civil y Bomberos")))
                .andExpect(content().string(containsString("No hay oficios generados")))
                .andExpect(content().string(not(containsString("Despacho a 3 Dependencias"))))
                .andExpect(content().string(not(containsString("Generar Oficio Manual"))));
    }

    @Test
    void supervisorNoPuedeEnviarOficios() throws Exception {
        var auth = autenticar("ROLE_SUPERVISOR");
        mvc.perform(post("/oficios/enviar-correo").param("oficioId", "1").principal(auth))
                .andExpect(redirectedUrl("/inicio?denegado=true"));
        verifyNoInteractions(auditoriaService);
    }

    @Test
    void envioIndividualUsaElContactoDeLaDependenciaDelOficio() throws Exception {
        var auth = autenticar("ROLE_SECRETARIA");
        when(oficioService.enviarCorreoOficioExistente(1L, "ins"))
                .thenReturn(new OficioService.ResultadoEnvio(true, "INS-2026-0001",
                        "Inspección y Reglamentos", "inspeccion@example.test"));

        mvc.perform(post("/oficios/enviar-correo").param("oficioId", "1")
                        .param("dependenciaEnvio", "ins").param("dependencia", "todos").principal(auth))
                .andExpect(redirectedUrlPattern("/oficios?dependencia=todos&envio=*"))
                .andExpect(flash().attribute("mensajeExito", containsString("INS-2026-0001 enviado exitosamente por Gmail a Inspección y Reglamentos")));
        verify(oficioService).enviarCorreoOficioExistente(1L, "ins");
    }

    @Test
    void agrupaLasDependenciasDeUnFolioYAbreSuGrupoAlFiltrar() throws Exception {
        var auth = autenticar("ROLE_SUPERVISOR");
        var ecologia = oficio(1L, "Ecología", "ECO");
        var inspeccion = oficio(2L, "Inspección y Reglamentos", "INS");
        var proteccion = oficio(3L, "Protección Civil y Bomberos", "PC");
        var otraSolicitud = oficio(4L, "Ecología", "ECO");
        otraSolicitud.setFolioSolicitud("SOL-0002");
        otraSolicitud.getOficio().setFolioOficio("ECO-2026-0002");
        inspeccion.getOficio().setNumeroRespuesta("INS-RESP-1");
        inspeccion.getOficio().setSentidoRespuesta("RECHAZADO");
        when(oficioService.obtenerResumenOficios())
                .thenReturn(List.of(ecologia, inspeccion, proteccion, otraSolicitud));

        mvc.perform(get("/oficios").principal(auth))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("aria-label=\"Oficios de SOL-0001\"")))
                .andExpect(content().string(containsString("aria-label=\"Oficios de SOL-0002\"")))
                .andExpect(content().string(containsString("3 oficios")))
                .andExpect(content().string(containsString("dependencia=ins&amp;semaforo=todos&amp;folio=SOL-0001#filtroBandejas")))
                .andExpect(content().string(containsString("Denegado")));

        mvc.perform(get("/oficios").param("dependencia", "ins").param("folio", "SOL-0001").principal(auth))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString(" open=\"open\"")))
                .andExpect(content().string(containsString("INS-2026-0001")))
                .andExpect(content().string(not(containsString("PC-2026-0001"))))
                .andExpect(content().string(not(containsString("SOL-0002"))));
    }

    private UsernamePasswordAuthenticationToken autenticar(String rol) {
        var auth = new UsernamePasswordAuthenticationToken("E01", "prueba", AuthorityUtils.createAuthorityList(rol));
        SecurityContextHolder.getContext().setAuthentication(auth);
        return auth;
    }

    private OficioResumenDTO oficio(long id, String nombre, String prefijo) {
        Oficio oficio = new Oficio();
        oficio.setId(id);
        oficio.setDependencia(new Dependencia(nombre, "dependencia@example.test", prefijo));
        oficio.setFolioOficio(prefijo + "-2026-0001");
        oficio.setContenidoDoc("Contenido del oficio");
        return new OficioResumenDTO(oficio, "SOL-0001", 2, "VERDE", "bg-success");
    }
}
