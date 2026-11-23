package com.proyecto.vistobueno.repositories;

import com.proyecto.vistobueno.entities.ContactoCorreo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ContactoCorreoRepository extends JpaRepository<ContactoCorreo, Long> {
    List<ContactoCorreo> findAllByOrderByAliasAsc();
}
