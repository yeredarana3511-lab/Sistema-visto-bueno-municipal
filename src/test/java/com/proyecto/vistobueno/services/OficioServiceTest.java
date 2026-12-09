package com.proyecto.vistobueno.services;

import com.proyecto.vistobueno.entities.Dependencia;
import com.proyecto.vistobueno.entities.Oficio;
import com.proyecto.vistobueno.entities.SolicitudOficio;
import com.proyecto.vistobueno.repositories.DependenciaRepository;
import com.proyecto.vistobueno.repositories.OficioRepository;
import com.proyecto.vistobueno.repositories.SolicitudOficioRepository;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OficioServiceTest {

    @Mock
    private OficioRepository oficioRepository;

    @Mock
    private JavaMailSender mailSender;

    @Mock
    private RespuestasGmailService respuestasGmailService;

    @Mock
    private DependenciaRepository dependenciaRepository;

    @Mock
    private SolicitudOficioRepository solicitudOficioRepository;

    @Mock
    private EnlaceDictamenService enlacesDictamen;

    @InjectMocks
    private OficioService oficioService;

    private Dependencia dependenciaEcologia;

    @BeforeEach
    void setUp() {
        dependenciaEcologia = new Dependencia("Ecología", "ecologia@municipio.gob.mx", "ECO");
        dependenciaEcologia.setId(1L);
        dependenciaEcologia.setSecuenciaActual(5);
    }

    @Test
    void elCorreoIncluyeSuEnlaceFirmadoYElEscudoDentroDelFormato() throws Exception {
        var mensaje = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mensaje);
        String enlace = "https://portal.example.test/solicitudes/dictamen-para-imprimir/SOL-PRUEBA?estado=CERRADO&vence=123&firma=prueba";
        when(enlacesDictamen.generar("SOL-PRUEBA", "CERRADO")).thenReturn(enlace);

        assertTrue(oficioService.enviarCorreoDictamen("persona@example.test", "SOL-PRUEBA",
                "Comercio de prueba", "RECHAZADO", "Sin datos personales"));
        verify(mailSender).send(mensaje);
        mensaje.saveChanges();

        var contenido = (jakarta.mail.Multipart) mensaje.getContent();
        assertTrue(mensaje.isMimeType("multipart/related"));
        String html = (String) contenido.getBodyPart(0).getContent();
        assertTrue(html.contains("href=\"" + enlace.replace("&", "&amp;") + "\""));
        assertTrue(html.contains("cid:escudoTonala"));
        jakarta.mail.BodyPart escudo = null;
        for (int i = 1; i < contenido.getCount(); i++) {
            var parte = (jakarta.mail.internet.MimeBodyPart) contenido.getBodyPart(i);
            if ("<escudoTonala>".equals(parte.getContentID())) {
                escudo = parte;
                break;
            }
        }
        assertNotNull(escudo);
        assertTrue(escudo.isMimeType("image/png"));
        assertEquals(jakarta.mail.Part.INLINE, escudo.getDisposition());
    }

    @Test
    void muestraElFolioGuardadoEnElContenidoDeUnOficioExistente() {
        Oficio oficio = new Oficio();
        oficio.setFolioOficio("INS-2026-0002");
        oficio.setContenidoDoc("<strong>Folio Oficial:</strong> {{FOLIO_OFICIO}}");

        assertEquals("<strong>Folio Oficial:</strong> INS-2026-0002", oficio.getContenidoDoc());
    }

    @Test
    void registraRechazoCuandoElCorreoYElEnvioTienenDistintaHoraLocal() throws Exception {
        String folio = "ECO-2026-0042";
        String correo = "ecologia@municipio.gob.mx";
        String referencia = "12345678-1234-1234-1234-123456789abc";
        Oficio oficio = new Oficio();
        oficio.setId(42L);
        oficio.setFolioOficio(folio);
        oficio.setEmailDestino(correo);
        oficio.setTokenRespuestaCorreo(referencia);
        oficio.setFechaEnvio(LocalDateTime.of(2026, 11, 30, 18, 0));

        LocalDateTime recepcionEnTonala = LocalDateTime.of(2026, 11, 30, 12, 1);
        var respuesta = new RespuestasGmailService.RespuestaCorreo(folio, correo,
                "Dictamen RECHAZADO - Oficio [" + folio + "] [Ref:" + referencia + "]",
                recepcionEnTonala, "Sentido del dictamen: RECHAZADO");

        when(respuestasGmailService.estaConfigurado()).thenReturn(true);
        when(oficioRepository.findByFechaEnvioIsNotNullAndTokenRespuestaCorreoIsNotNullAndNumeroRespuestaIsNull())
                .thenReturn(List.of(oficio));
        when(respuestasGmailService.consultarDictamenes(any())).thenReturn(List.of(respuesta));

        oficioService.sincronizarDictamenesGmail();

        verify(oficioRepository).registrarDictamenCorreo(42L, referencia, correo, "RECHAZADO",
                "GMAIL-42", respuesta.texto(), recepcionEnTonala);
    }

    @Test
    @DisplayName("Debe calcular correctamente los días hábiles excluyendo sábados y domingos")
    void testCalcularDiasHabiles() {
        // Lunes 2026-11-09 a Viernes 2026-11-13 (5 días hábiles)
        LocalDate lunes = LocalDate.of(2026, 11, 9);
        LocalDate viernes = LocalDate.of(2026, 11, 13);
        assertEquals(5, oficioService.calcularDiasHabiles(lunes, viernes));

        // Viernes 2026-11-13 a Lunes 2026-11-16 (2 días hábiles: viernes y lunes)
        LocalDate siguienteLunes = LocalDate.of(2026, 11, 16);
        assertEquals(2, oficioService.calcularDiasHabiles(viernes, siguienteLunes));

        // Sábado a Domingo (0 días hábiles)
        LocalDate sabado = LocalDate.of(2026, 11, 14);
        LocalDate domingo = LocalDate.of(2026, 11, 15);
        assertEquals(0, oficioService.calcularDiasHabiles(sabado, domingo));

        // Casos nulos o fechas invertidas
        assertEquals(0, oficioService.calcularDiasHabiles(null, viernes));
        assertEquals(0, oficioService.calcularDiasHabiles(viernes, null));
        assertEquals(0, oficioService.calcularDiasHabiles(viernes, lunes));
    }

    @Test
    @DisplayName("Debe determinar el color correcto del semáforo según las reglas del negocio")
    void testDeterminarColorSemaforo() {
        // Verde (1-20 días)
        assertEquals("VERDE", oficioService.determinarColorSemaforo(1));
        assertEquals("VERDE", oficioService.determinarColorSemaforo(10));
        assertEquals("VERDE", oficioService.determinarColorSemaforo(20));

        // Amarillo (21-29 días)
        assertEquals("AMARILLO", oficioService.determinarColorSemaforo(21));
        assertEquals("AMARILLO", oficioService.determinarColorSemaforo(25));
        assertEquals("AMARILLO", oficioService.determinarColorSemaforo(29));

        // Rojo (30-37 días)
        assertEquals("ROJO", oficioService.determinarColorSemaforo(30));
        assertEquals("ROJO", oficioService.determinarColorSemaforo(35));
        assertEquals("ROJO", oficioService.determinarColorSemaforo(37));

        // Morado (38+ días)
        assertEquals("MORADO", oficioService.determinarColorSemaforo(38));
        assertEquals("MORADO", oficioService.determinarColorSemaforo(60));

        // Menor a 1
        assertEquals("SIN_ESTADO", oficioService.determinarColorSemaforo(0));
    }

    @Test
    @DisplayName("Debe generar y guardar un nuevo Oficio vinculado a una SolicitudOficio")
    void testGenerarYGuardarOficio() throws Exception {
        when(dependenciaRepository.findById(1L)).thenReturn(Optional.of(dependenciaEcologia));
        when(dependenciaRepository.save(any(Dependencia.class))).thenReturn(dependenciaEcologia);
        dependenciaEcologia.setSecuenciaActual(0);
        String serie = "ECO-" + LocalDate.now().getYear() + "-";
        when(oficioRepository.existsByFolioOficio(serie + "0001")).thenReturn(true);

        Session session = Session.getInstance(new Properties());
        MimeMessage mimeMessage = new MimeMessage(session);
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);
        when(respuestasGmailService.correoParaRespuestas()).thenReturn("respuestas@example.test");

        when(oficioRepository.save(any(Oficio.class))).thenAnswer(invocation -> {
            Oficio of = invocation.getArgument(0);
            of.setId(100L);
            return of;
        });

        when(solicitudOficioRepository.save(any(SolicitudOficio.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Oficio resultado = oficioService.generarYGuardarOficio(
                "SOL-2026-999",
                1L,
                "Solicitud de dictamen ambiental",
                "contacto@ciudadano.mx",
                LocalDate.of(2026, 11, 1),
                42L
        );

        assertNotNull(resultado);
        assertEquals(100L, resultado.getId());
        assertEquals(42L, resultado.getUsuarioCreadorId());
        assertEquals(serie + "0002", resultado.getFolioOficio());
        assertEquals("Solicitud de dictamen ambiental", resultado.getContenidoDoc());
        assertFalse(resultado.getEstadoCierre());

        // Verificar que el vínculo intermedio SolicitudOficio se guardó correctamente
        ArgumentCaptor<SolicitudOficio> vinculoCaptor = ArgumentCaptor.forClass(SolicitudOficio.class);
        verify(solicitudOficioRepository).save(vinculoCaptor.capture());
        SolicitudOficio vinculoGuardado = vinculoCaptor.getValue();
        assertEquals("SOL-2026-999", vinculoGuardado.getFolioSolicitud());
        assertEquals(100L, vinculoGuardado.getOficioId());

        // Verificar intento de envío de correo oficial MimeMessage
        verify(mailSender, times(1)).send(any(MimeMessage.class));
        Object cuerpo = mimeMessage.getContent();
        while (cuerpo instanceof jakarta.mail.Multipart multipart) {
            cuerpo = multipart.getBodyPart(0).getContent();
        }
        String html = (String) cuerpo;
        assertTrue(html.contains("mailto:respuestas@example.test?subject=Dictamen%20APROBADO"));
        assertTrue(html.contains("mailto:respuestas@example.test?subject=Dictamen%20RECHAZADO"));
        assertNotNull(resultado.getTokenRespuestaCorreo());
        assertTrue(html.contains("%5B" + serie + "0002%5D%20%5BRef%3A" + resultado.getTokenRespuestaCorreo() + "%5D&amp;body="));
        assertFalse(html.contains("localhost:8080/buzon/responder"));
        assertTrue(html.contains("cid:escudoTonala"));
        assertTrue(html.indexOf("cid:escudoTonala") < html.indexOf("cid:logoTonala"));
    }

    @Test
    void registraDictamenesSoloConLaReferenciaYElRemitenteDelOficio() throws Exception {
        var aprobado = oficioPendiente(1L, "INS-2026-0001");
        var rechazado = oficioPendiente(2L, "INS-2026-0002");
        var fecha = aprobado.getFechaEnvio().plusMinutes(2);
        String remitente = aprobado.getEmailDestino();
        when(oficioRepository.findByFechaEnvioIsNotNullAndTokenRespuestaCorreoIsNotNullAndNumeroRespuestaIsNull())
                .thenReturn(List.of(aprobado, rechazado));
        when(respuestasGmailService.estaConfigurado()).thenReturn(true);
        when(respuestasGmailService.consultarDictamenes(anyList())).thenReturn(List.of(
                respuesta(aprobado, "RECHAZADO", "otro@example.test", aprobado.getTokenRespuestaCorreo(), fecha, ""),
                respuesta(aprobado, "RECHAZADO", remitente, java.util.UUID.randomUUID().toString(), fecha, ""),
                respuesta(aprobado, "APROBADO", remitente, aprobado.getTokenRespuestaCorreo(), fecha,
                        "Número de oficio de respuesta: DICT-15"),
                respuesta(rechazado, "RECHAZADO", remitente, rechazado.getTokenRespuestaCorreo(), fecha, "")));

        oficioService.sincronizarDictamenesGmail();

        verify(oficioRepository).registrarDictamenCorreo(1L, aprobado.getTokenRespuestaCorreo(), remitente,
                "APROBADO", "DICT-15", "Número de oficio de respuesta: DICT-15", fecha);
        verify(oficioRepository).registrarDictamenCorreo(2L, rechazado.getTokenRespuestaCorreo(), remitente,
                "RECHAZADO", "GMAIL-2", "", fecha);
        verifyNoMoreInteractions(oficioRepository);
    }

    private Oficio oficioPendiente(Long id, String folio) {
        var oficio = new Oficio();
        oficio.setId(id);
        oficio.setFolioOficio(folio);
        oficio.setEmailDestino("inspeccion@example.test");
        oficio.setTokenRespuestaCorreo(java.util.UUID.randomUUID().toString());
        oficio.setFechaEnvio(LocalDateTime.of(2026, 11, 28, 9, 0));
        return oficio;
    }

    private RespuestasGmailService.RespuestaCorreo respuesta(Oficio oficio, String sentido, String remitente,
                                                            String token, LocalDateTime fecha, String texto) {
        String asunto = "Dictamen " + sentido + " - Oficio [" + oficio.getFolioOficio() + "] [Ref:" + token + "]";
        return new RespuestasGmailService.RespuestaCorreo(oficio.getFolioOficio(), remitente, asunto, fecha, texto);
    }

    @Test
    void noEnviaUnOficioDeProteccionCivilDesdeInspeccion() {
        var oficio = new Oficio();
        oficio.setDependencia(new Dependencia("Protección Civil y Bomberos", "proteccion@example.test", "PC"));
        when(oficioRepository.findById(2L)).thenReturn(Optional.of(oficio));

        assertThrows(IllegalArgumentException.class, () -> oficioService.enviarCorreoOficioExistente(2L, "ins"));
        verifyNoInteractions(mailSender);
        verify(oficioRepository, never()).save(any());
    }

    @Test
    void enviaAInspeccionAunqueElOficioTengaUnCorreoAnteriorDistinto() throws Exception {
        var oficio = new Oficio();
        oficio.setFolioOficio("INS-2026-0001");
        oficio.setContenidoDoc("Oficio de prueba");
        oficio.setDependencia(new Dependencia("Inspección y Reglamentos", "inspeccion@example.test", "INS"));
        oficio.setEmailDestino("proteccion@example.test");
        when(oficioRepository.findById(1L)).thenReturn(Optional.of(oficio));
        var mensaje = new MimeMessage(Session.getInstance(new Properties()));
        when(mailSender.createMimeMessage()).thenReturn(mensaje);

        var resultado = oficioService.enviarCorreoOficioExistente(1L, "ins");

        assertTrue(resultado.enviado());
        assertEquals("inspeccion@example.test", resultado.correo());
        assertEquals("inspeccion@example.test", mensaje.getAllRecipients()[0].toString());
        verify(mailSender).send(mensaje);
    }

    @Test
    @DisplayName("Debe inicializar las dependencias oficiales cuando la tabla está vacía")
    void testInicializarDependencias() {
        when(dependenciaRepository.findAll()).thenReturn(List.of());

        String mensaje = oficioService.inicializarDependencias();

        assertTrue(mensaje.contains("Dependencias oficiales"));
        verify(dependenciaRepository, atLeast(3)).save(any(Dependencia.class));
    }
}
