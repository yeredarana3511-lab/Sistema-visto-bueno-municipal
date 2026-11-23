package com.proyecto.vistobueno.entities;

import jakarta.persistence.*;

@Entity
@Table(name = "configuracion_institucional")
public class ConfiguracionInstitucional {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String clave;

    @Lob
    @Column(nullable = false, columnDefinition = "TEXT")
    private String valor;

    public ConfiguracionInstitucional() {
    }

    public ConfiguracionInstitucional(String clave, String valor) {
        this.clave = clave;
        this.valor = valor;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getClave() {
        return clave;
    }

    public void setClave(String clave) {
        this.clave = clave;
    }

    public String getValor() {
        return valor;
    }

    public void setValor(String valor) {
        this.valor = valor;
    }
}
