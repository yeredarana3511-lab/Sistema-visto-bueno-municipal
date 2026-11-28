package com.proyecto.vistobueno.dto;

import com.proyecto.vistobueno.entities.Dependencia;
import com.proyecto.vistobueno.entities.Oficio;

import java.util.Locale;

public class OficioResumenDTO {

    private Oficio oficio;
    private String folioSolicitud;
    private long diasHabiles;
    private String colorSemaforo;
    private String badgeClass;

    public OficioResumenDTO() {
    }

    public OficioResumenDTO(Oficio oficio, String folioSolicitud, long diasHabiles, String colorSemaforo, String badgeClass) {
        this.oficio = oficio;
        this.folioSolicitud = folioSolicitud;
        this.diasHabiles = diasHabiles;
        this.colorSemaforo = colorSemaforo;
        this.badgeClass = badgeClass;
    }

    public Oficio getOficio() {
        return oficio;
    }

    public void setOficio(Oficio oficio) {
        this.oficio = oficio;
    }

    public String getFolioSolicitud() {
        return folioSolicitud;
    }

    public void setFolioSolicitud(String folioSolicitud) {
        this.folioSolicitud = folioSolicitud;
    }

    public long getDiasHabiles() {
        return diasHabiles;
    }

    public void setDiasHabiles(long diasHabiles) {
        this.diasHabiles = diasHabiles;
    }

    public String getColorSemaforo() {
        return colorSemaforo;
    }

    public void setColorSemaforo(String colorSemaforo) {
        this.colorSemaforo = colorSemaforo;
    }

    public String getBadgeClass() {
        return badgeClass;
    }

    public void setBadgeClass(String badgeClass) {
        this.badgeClass = badgeClass;
    }

    public String getCodigoDependencia() {
        return codigoDependencia(oficio == null ? null : oficio.getDependencia());
    }

    public static String codigoDependencia(Dependencia dependencia) {
        if (dependencia == null) {
            return "otro";
        }
        String nombre = dependencia.getNombre() == null ? "" : dependencia.getNombre().toLowerCase(Locale.ROOT);
        String prefijo = dependencia.getPrefijoFolio() == null ? "" : dependencia.getPrefijoFolio().trim().toLowerCase(Locale.ROOT);
        if (nombre.contains("ecol")) {
            return "eco";
        }
        if (nombre.contains("regla") || nombre.contains("inspec")) {
            return "ins";
        }
        if (nombre.contains("protec") || nombre.contains("bomb")) {
            return "pc";
        }
        return switch (prefijo) {
            case "eco" -> "eco";
            case "ins", "ir" -> "ins";
            case "pc", "pcb" -> "pc";
            default -> "otro";
        };
    }

    public boolean tieneRespuesta() {
        return oficio != null && oficio.getNumeroRespuesta() != null;
    }
}
