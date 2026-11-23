package com.proyecto.vistobueno.repositories;

import com.proyecto.vistobueno.entities.ConfiguracionInstitucional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ConfiguracionInstitucionalRepository extends JpaRepository<ConfiguracionInstitucional, Long> {
    Optional<ConfiguracionInstitucional> findByClave(String clave);
}
