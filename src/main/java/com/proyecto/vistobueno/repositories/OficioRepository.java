package com.proyecto.vistobueno.repositories;

import com.proyecto.vistobueno.entities.Oficio;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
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

    List<Oficio> findByFechaEnvioIsNotNullAndTokenRespuestaCorreoIsNotNullAndNumeroRespuestaIsNull();

    @Modifying
    @Transactional
    @Query("""
            update Oficio o
            set o.sentidoRespuesta = :sentido, o.numeroRespuesta = :numero,
                o.observacionesRespuesta = :observaciones, o.fechaRespuesta = :fecha,
                o.estadoCierre = true, o.fechaCierre = :fecha
            where o.id = :id and o.numeroRespuesta is null and o.sentidoRespuesta is null
                and o.tokenRespuestaCorreo = :token and o.emailDestino = :destinatario
            """)
    int registrarDictamenCorreo(@Param("id") Long id, @Param("token") String token,
                                @Param("destinatario") String destinatario, @Param("sentido") String sentido,
                                @Param("numero") String numero, @Param("observaciones") String observaciones,
                                @Param("fecha") LocalDateTime fecha);

    boolean existsByFolioOficio(String folioOficio);

    Optional<Oficio> findByFolioOficio(String folioOficio);
}