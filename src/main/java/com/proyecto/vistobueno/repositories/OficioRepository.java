package com.proyecto.vistobueno.repositories;

import com.proyecto.vistobueno.entities.Oficio;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OficioRepository extends JpaRepository<Oficio, Long> {
    Optional<Oficio> findByFolioOficio(String folioOficio);
}