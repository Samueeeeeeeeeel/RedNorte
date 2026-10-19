package cl.duoc.rednorte.paciente.service;

import cl.duoc.rednorte.auth_service.model.Rol;
import cl.duoc.rednorte.auth_service.repository.UsuarioRepository;
import cl.duoc.rednorte.datos_clinicos.model.DatosClinicos;
import cl.duoc.rednorte.paciente.dto.PacienteResponseDTO;
import cl.duoc.rednorte.paciente.model.Paciente;
import cl.duoc.rednorte.paciente.repository.PacienteRepository;

import cl.duoc.rednorte.producer.AuditLogProducer;
import cl.duoc.rednorte.producer.dto.AuditLogDTO;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

// Servicio principal para la gestión de pacientes
@Service
@Transactional(readOnly = true)
public class PacienteService {

    @Autowired
    private PacienteRepository pacienteRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private AuditLogProducer auditLogProducer;

    // Retorna todos los pacientes (Solo para Admin y Médico)
    public List<PacienteResponseDTO> listarTodos() {
        return pacienteRepository.findAll()
                .stream()
                .map(this::toDTO)
                .collect(Collectors.toList());
    }

    public PacienteResponseDTO buscarPorRut(String rut) {
        Paciente paciente = getPacienteEntityByRut(rut);
        return toDTO(paciente);
    }

    // Actualiza los datos clínicos específicos de un paciente
    @Transactional
    public PacienteResponseDTO actualizarDatosClinicos(
            String rut,
            String prevision,
            String email,
            String sexoBiologico,
            DatosClinicos datosClinicosSensibles) {

        Paciente paciente = getPacienteEntityByRut(rut);

        if (prevision != null && !prevision.isBlank()) {
            paciente.setPrevision(prevision);
        }
        if (email != null && !email.isBlank()) {
            paciente.getUsuario().setEmail(email);
            usuarioRepository.save(paciente.getUsuario()); // Actualizamos el usuario
        }
        if (sexoBiologico != null && !sexoBiologico.isBlank()) {
            paciente.setSexoBiologico(sexoBiologico);
        }
        if (datosClinicosSensibles != null) {
            paciente.setDatosClinicosSensibles(datosClinicosSensibles);
        }

        return toDTO(pacienteRepository.save(paciente));
    }

    // Rectifica el nombre de un paciente (Exclusivo Administrador con auditoría AMQP)
    @Transactional
    public PacienteResponseDTO rectificarIdentidad(String rut, String nuevoNombre, String motivo, String usuarioEjecutor) {
        Paciente paciente = getPacienteEntityByRut(rut);
        String nombreAnterior = paciente.getUsuario().getNombre();

        paciente.getUsuario().setNombre(nuevoNombre.trim());
        usuarioRepository.save(paciente.getUsuario());

        // Emitir evento asíncrono a RabbitMQ para bitácora de auditoría
        try {
            auditLogProducer.registrarAuditoria(new AuditLogDTO(
                    "GESTION_PACIENTES",
                    "RECTIFICACION_IDENTIDAD",
                    rut,
                    usuarioEjecutor != null ? usuarioEjecutor : "Administrador",
                    String.format("Rectificación de nombre de '%s' a '%s'. Motivo legal/médico: %s", 
                                  nombreAnterior, nuevoNombre.trim(), motivo.trim()),
                    LocalDateTime.now()
            ));
        } catch (Exception e) {
            // Log de contingencia si RabbitMQ estuviese temporalmente inaccesible
            System.err.println("⚠️ Fallo no bloqueante emitiendo auditoría RabbitMQ: " + e.getMessage());
        }

        return toDTO(paciente);
    }

    // Bloquea el acceso del paciente al sistema
    @Transactional
    public String desactivarPaciente(String rut) {
        Paciente paciente = getPacienteEntityByRut(rut);

        paciente.getUsuario().setEstado(false);
        usuarioRepository.save(paciente.getUsuario());

        return "Cuenta del paciente con RUT " + rut + " desactivada exitosamente";
    }

    // Restaura el acceso de un paciente desactivado
    @Transactional
    public String activarPaciente(String rut) {
        Paciente paciente = getPacienteEntityByRut(rut);

        paciente.getUsuario().setEstado(true);
        usuarioRepository.save(paciente.getUsuario());

        return "Cuenta del paciente con RUT " + rut + " activada exitosamente";
    }

    // Busca internamente la entidad Paciente usando el RUT
    private Paciente getPacienteEntityByRut(String rut) {
        Long idUsuario = usuarioRepository.findByRut(rut)
                .orElseThrow(() -> new RuntimeException("Usuario no encontrado con RUT: " + rut))
                .getIdUsuario();

        return pacienteRepository.findByUsuario_IdUsuario(idUsuario)
                .orElseThrow(() -> new RuntimeException(
                        "No se encontró ficha de paciente para el usuario con RUT: " + rut));
    }

    // Convierte la entidad a DTO omitiendo datos sensibles como la contraseña
    private PacienteResponseDTO toDTO(Paciente paciente) {
        return new PacienteResponseDTO(
                paciente.getIdPaciente(),
                paciente.getPrevision(),
                paciente.getSexoBiologico(),
                paciente.getDatosClinicosSensibles(),
                paciente.getUsuario().getIdUsuario(),
                paciente.getUsuario().getRut(),
                paciente.getUsuario().getNombre(),
                paciente.getUsuario().getEmail(),
                paciente.getUsuario().getEstado(),
                paciente.getUsuario().getRoles().stream()
                        .map(Rol::getNombreRol)
                        .collect(Collectors.toSet())
        );
    }
}
