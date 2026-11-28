package com.proyecto.vistobueno.repositories;

import com.proyecto.vistobueno.entities.Oficio;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OficioRepository extends JpaRepository<Oficio, Long> {
    @Query("""
            select o from Oficio o
            where o.id in (
                select v.oficioId from SolicitudOficio v where v.folioSolicitud = :folioSolicitud
            )
            order by o.folioOficio
            """)
    List<Oficio> findVinculados(@Param("folioSolicitud") String folioSolicitud);

    boolean existsByFolioOficio(String folioOficio);

    Optional<Oficio> findByFolioOficio(String folioOficio);
}