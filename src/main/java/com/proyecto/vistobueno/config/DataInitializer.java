package com.proyecto.vistobueno.config;

import com.proyecto.vistobueno.model.Rol;
import com.proyecto.vistobueno.model.UsuarioSistema;
import com.proyecto.vistobueno.repository.RolRepository;
import com.proyecto.vistobueno.repository.UsuarioSistemaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/**
 * Inicializador automático de datos para garantizar portabilidad inmediata
 * al clonar y ejecutar el proyecto en cualquier entorno o base de datos limpia.
 */
@Component
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final RolRepository rolRepository;
    private final UsuarioSistemaRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;

    @org.springframework.beans.factory.annotation.Value("${APP_ADMIN_PASSWORD:}")
    private String adminPassword;
    @org.springframework.beans.factory.annotation.Value("${APP_ASISTENTE_PASSWORD:}")
    private String asistentePassword;
    @org.springframework.beans.factory.annotation.Value("${APP_SUPERVISOR_PASSWORD:}")
    private String supervisorPassword;

    public DataInitializer(RolRepository rolRepository,
                           UsuarioSistemaRepository usuarioRepository,
                           PasswordEncoder passwordEncoder) {
        this.rolRepository = rolRepository;
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        inicializarRolesPorDefecto();
        inicializarUsuariosPorDefecto();
        actualizarNombreAsistente();
    }

    private void actualizarNombreAsistente() {
        String nombre = "Asistente administrativo";
        List<Rol> roles = rolRepository.findAll();
        if (roles.stream().noneMatch(rol -> nombre.equalsIgnoreCase(rol.getNombre()))) {
            roles.stream().filter(rol -> "SECRETARIA".equalsIgnoreCase(rol.getClave()))
                    .findFirst().ifPresent(rol -> {
                        rol.setNombre(nombre);
                        rolRepository.save(rol);
                    });
        }
        usuarioRepository.findByNumeroEmpleado("SEC01")
                .filter(usuario -> "Secretaría".equals(usuario.getNombre()) && "de Recepción".equals(usuario.getApellidos()))
                .ifPresent(usuario -> {
                    usuario.setNombre(nombre);
                    usuarioRepository.save(usuario);
                });
    }

    private void inicializarRolesPorDefecto() {
        if (rolRepository.count() == 0) {
            log.info("Base de datos limpia detectada: Inicializando roles institucionales por defecto...");

            Rol adminRol = new Rol();
            adminRol.setClave("SUPER_ADMIN");
            adminRol.setNombre("Super Administrador");
            adminRol.setPermisos(Arrays.asList("USUARIOS:GESTIONAR", "ROLES:GESTIONAR", "SISTEMA:MANTENIMIENTO", "SEGUIMIENTO:CONSULTAR"));

            Rol secRol = new Rol();
            secRol.setClave("SECRETARIA");
            secRol.setNombre("Asistente administrativo");
            secRol.setPermisos(Arrays.asList("SOLICITUDES:CONSULTAR", "SOLICITUDES:CREAR", "SOLICITUDES:EDITAR", "SOLICITUDES:CONFIRMAR_OCR", "SOLICITUDES:ENVIAR", "SEGUIMIENTO:CONSULTAR"));

            Rol supRol = new Rol();
            supRol.setClave("SUPERVISOR");
            supRol.setNombre("Supervisor");
            supRol.setPermisos(Arrays.asList("SOLICITUDES:CONSULTAR", "VISTO_BUENO:APROBAR_RECHAZAR", "OFICIOS:CONSULTAR", "OFICIOS:GENERAR", "SEGUIMIENTO:CONSULTAR"));

            rolRepository.saveAll(List.of(adminRol, secRol, supRol));
            log.info("Roles institucionales creados: SUPER_ADMIN, SECRETARIA, SUPERVISOR.");
        }
    }

    private void inicializarUsuariosPorDefecto() {
        if (usuarioRepository.count() == 0) {
            if (List.of(adminPassword, asistentePassword, supervisorPassword).stream()
                    .anyMatch(password -> password.length() < 12)) {
                throw new IllegalStateException("La base de datos está vacía. Configura APP_ADMIN_PASSWORD, "
                        + "APP_ASISTENTE_PASSWORD y APP_SUPERVISOR_PASSWORD con al menos 12 caracteres cada una.");
            }

            Rol adminRol = rolRepository.findAll().stream().filter(r -> "SUPER_ADMIN".equalsIgnoreCase(r.getClave())).findFirst().orElse(null);
            Rol secRol = rolRepository.findAll().stream().filter(r -> "SECRETARIA".equalsIgnoreCase(r.getClave())).findFirst().orElse(null);
            Rol supRol = rolRepository.findAll().stream().filter(r -> "SUPERVISOR".equalsIgnoreCase(r.getClave())).findFirst().orElse(null);

            if (adminRol != null && secRol != null && supRol != null) {
                UsuarioSistema admin = new UsuarioSistema();
                admin.setNumeroEmpleado("ADMIN01");
                admin.setNombre("Administrador");
                admin.setApellidos("del Sistema");
                admin.setCorreo("admin@municipio.gob.mx");
                admin.setPassword(passwordEncoder.encode(adminPassword));
                admin.setRol(adminRol);
                admin.setActivo(true);

                UsuarioSistema sec = new UsuarioSistema();
                sec.setNumeroEmpleado("SEC01");
                sec.setNombre("Asistente administrativo");
                sec.setApellidos("de Recepción");
                sec.setCorreo("secretaria@municipio.gob.mx");
                sec.setPassword(passwordEncoder.encode(asistentePassword));
                sec.setRol(secRol);
                sec.setActivo(true);

                UsuarioSistema sup = new UsuarioSistema();
                sup.setNumeroEmpleado("SUP01");
                sup.setNombre("Supervisor");
                sup.setApellidos("de Dictámenes");
                sup.setCorreo("supervisor@municipio.gob.mx");
                sup.setPassword(passwordEncoder.encode(supervisorPassword));
                sup.setRol(supRol);
                sup.setActivo(true);

                usuarioRepository.saveAll(List.of(admin, sec, sup));
                log.info("Usuarios iniciales creados: ADMIN01, SEC01 y SUP01.");
            }
        }
    }
}
