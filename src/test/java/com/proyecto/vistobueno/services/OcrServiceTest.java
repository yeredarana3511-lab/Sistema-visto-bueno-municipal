package com.proyecto.vistobueno.services;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OcrServiceTest {

    private final OcrService service = new OcrService("uploads");

    @Test
    void extraeCamposSinConfundirEtiquetasNiDuplicarCodigoPostal() {
        var datos = service.interpretarDatosMunicipales("""
                Folio de solicitud: R2735   Número de contribuyente: 17789
                Nombre del contribuyente: Ana López
                Razón social: Café Tonalá TIPO TRÁMITE: APERTURA
                Giro principal: Cafetería   Giro anexo: Postres
                Domicilio: Av. Hidalgo 100, C.P. 45400
                Colonia: Centro   Código postal: 45400
                """);

        assertEquals("SOL-R2735", datos.getFolioSolicitud());
        assertEquals("CONT-17789", datos.getFolioContribuyente());
        assertEquals("Ana López", datos.getPropietario());
        assertEquals("Café Tonalá", datos.getRazonSocial());
        assertEquals("Cafetería - Postres", datos.getGiro());
        assertEquals("Av. Hidalgo 100, COL. Centro, C.P. 45400", datos.getDireccion());
        assertTrue(datos.isRequiereEcologia());
        assertTrue(datos.isRequiereReglamentos());
        assertTrue(datos.isRequiereProteccionCivil());
    }

    @Test
    void cortaEtiquetasContiguasAunqueElOcrOmitaLosDosPuntos() {
        var datos = service.interpretarDatosMunicipales("""
                Razón social: Miscelánea Lupita GIRO COMERCIAL Abarrotes
                Giro: Abarrotes CORREO ELECTRÓNICO negocio@example.test
                Domicilio: Calle Juárez 100 TELÉFONO 3333333333
                Nombre:
                Giro comercial Abarrotes
                """);

        assertEquals("Miscelánea Lupita", datos.getRazonSocial());
        assertEquals("Abarrotes", datos.getGiro());
        assertEquals("Calle Juárez 100", datos.getDireccion());
        assertEquals("", datos.getPropietario());
    }

    @Test
    void interpretaLaCabeceraDispersaYLimpiaLosDatosDelTramiteDeLicencia() {
        var datos = service.interpretarDatosMunicipales("""
                PROVISIONAL

                CONTROL

                21958

                FOLIO R3891
                NOMBRE PERSONA DE PRUEBA RFC RFC MAL LEÍDO
                DOMICILIO ALDAMA 17 CURP CLAVE DE PRUEBA
                COLONIA COYULA C.P. 45402 TEL.
                GIRO PRINCIPAL FONDA
                GIROSANEXOS BEBIDAS BAJA GRAD ENV CERRADO
                NOMBRE DEL NEGOCIO FONDA EL RINCON
                """);

        assertEquals("SOL-R3891", datos.getFolioSolicitud());
        assertEquals("CONT-21958", datos.getFolioContribuyente());
        assertEquals("PERSONA DE PRUEBA", datos.getPropietario());
        assertEquals("ALDAMA 17, COL. COYULA, C.P. 45402", datos.getDireccion());
        assertEquals("FONDA - BEBIDAS BAJA GRAD ENV CERRADO", datos.getGiro());
        assertEquals("FONDA EL RINCON", datos.getRazonSocial());
    }

    @Test
    void dejaEnBlancoLosDatosQueNoPuedeIdentificar() {
        var datos = service.interpretarDatosMunicipales("""
                Folio:
                Folio de oficio: ECO-2026-0051
                Contribuyente: Ana López
                Razón social:
                TIPOTRAMITE: APERTURA
                """);

        assertEquals("", datos.getFolioSolicitud());
        assertEquals("", datos.getFolioContribuyente());
        assertEquals("", datos.getRazonSocial());
    }
}
