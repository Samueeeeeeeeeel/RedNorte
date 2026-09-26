package cl.duoc.rednorte.triage.service;

import cl.duoc.rednorte.auth_service.model.Usuario;
import cl.duoc.rednorte.auth_service.repository.UsuarioRepository;
import cl.duoc.rednorte.paciente.model.Paciente;
import cl.duoc.rednorte.paciente.repository.PacienteRepository;
import cl.duoc.rednorte.triage.dto.AtencionTriageDTO;
import cl.duoc.rednorte.triage.dto.IngresoTriageDTO;
import cl.duoc.rednorte.triage.dto.ListaEsperaResponseDTO;
import cl.duoc.rednorte.triage.dto.ReporteEstadisticasDTO;
import cl.duoc.rednorte.triage.dto.TicketTriageMensajeDTO;
import cl.duoc.rednorte.triage.model.ListaEspera;
import cl.duoc.rednorte.triage.repository.ListaEsperaRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class TriageService {

    @Autowired
    private ListaEsperaRepository listaEsperaRepository;

    @Autowired
    private PacienteRepository pacienteRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private cl.duoc.rednorte.service.FirebaseEventPublisher firebaseEventPublisher;

    @Autowired
    private TriageProducerService triageProducerService;

    @Transactional
    public ListaEsperaResponseDTO ingresarPaciente(IngresoTriageDTO dto) {
        Usuario usuario = usuarioRepository.findByRut(dto.getRutPaciente().trim())
                .orElseThrow(() -> new RuntimeException("Paciente con RUT " + dto.getRutPaciente() + " no encontrado"));

        if (!Boolean.TRUE.equals(usuario.getEstado())) {
            throw new RuntimeException("El paciente se encuentra bloqueado o inactivo en el sistema.");
        }

        Paciente paciente = pacienteRepository.findByUsuario_IdUsuario(usuario.getIdUsuario())
                .orElseThrow(() -> new RuntimeException("Ficha de paciente no encontrada para el RUT indicado"));

        String urgenciaNormalizada = dto.getNivelUrgencia() != null ? dto.getNivelUrgencia().toUpperCase().trim() : "MEDIA";
        if (!List.of("ALTA", "MEDIA", "BAJA").contains(urgenciaNormalizada)) {
            urgenciaNormalizada = "MEDIA";
        }

        String escala = dto.getEscalaTriage() != null && !dto.getEscalaTriage().isBlank()
                ? dto.getEscalaTriage().trim().toUpperCase()
                : ("ALTA".equalsIgnoreCase(urgenciaNormalizada) ? "C2" : "C3");

        ListaEspera item = ListaEspera.builder()
                .paciente(paciente)
                .especialidad(dto.getEspecialidad() != null ? dto.getEspecialidad().trim() : "Medicina General")
                .nivelUrgencia(urgenciaNormalizada)
                .escalaTriage(escala)
                .presionArterial(dto.getPresionArterial() != null ? dto.getPresionArterial().trim() : null)
                .frecuenciaCardiaca(dto.getFrecuenciaCardiaca())
                .temperatura(dto.getTemperatura())
                .saturacionOxigeno(dto.getSaturacionOxigeno())
                .enfermeraResponsable(dto.getEnfermeraResponsable() != null ? dto.getEnfermeraResponsable().trim() : null)
                .estado("PENDIENTE")
                .motivoConsulta(dto.getMotivoConsulta())
                .medicoTratante(dto.getMedicoTratante() != null && !dto.getMedicoTratante().isBlank() ? dto.getMedicoTratante().trim() : null)
                .fechaIngreso(LocalDateTime.now())
                .build();

        ListaEspera guardado = listaEsperaRepository.save(item);

        // ── Publicar en RabbitMQ (Cola de Fila Virtual con Prioridad) ──
        TicketTriageMensajeDTO ticketRabbit = TicketTriageMensajeDTO.builder()
                .idListaEspera(guardado.getIdListaEspera())
                .idPaciente(paciente.getIdPaciente())
                .rutPaciente(usuario.getRut())
                .nombrePaciente(usuario.getNombre())
                .especialidad(guardado.getEspecialidad())
                .escalaTriage(guardado.getEscalaTriage())
                .nivelUrgencia(guardado.getNivelUrgencia())
                .presionArterial(guardado.getPresionArterial())
                .frecuenciaCardiaca(guardado.getFrecuenciaCardiaca())
                .temperatura(guardado.getTemperatura())
                .saturacionOxigeno(guardado.getSaturacionOxigeno())
                .motivoConsulta(guardado.getMotivoConsulta())
                .enfermeraResponsable(guardado.getEnfermeraResponsable())
                .medicoTratante(guardado.getMedicoTratante())
                .fechaIngreso(guardado.getFechaIngreso())
                .build();

        triageProducerService.publicarTicketTriage(ticketRabbit);

        try {
            firebaseEventPublisher.publishTriageUpdate();
        } catch (Exception ignored) {}

        return mapToResponseDTO(guardado);
    }

    public List<ListaEsperaResponseDTO> listarActivosPriorizados() {
        return listaEsperaRepository.findActivosOrdenadosPorPrioridad()
                .stream()
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    // Solo PENDIENTE — para la enfermera: pacientes ingresados por admisión aún sin evaluar
    public List<ListaEsperaResponseDTO> listarPendientesParaEnfermera() {
        return listaEsperaRepository.findPendientesParaEnfermera()
                .stream()
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    // EN_EVALUACION + EN_ATENCION — para el médico: lista de espera asignada
    public List<ListaEsperaResponseDTO> listarListaEsperaParaMedico() {
        return listaEsperaRepository.findListaEsperaParaMedico()
                .stream()
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    public List<ListaEsperaResponseDTO> listarTodos() {
        return listaEsperaRepository.findAllByOrderByFechaIngresoDesc()
                .stream()
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    public List<ListaEsperaResponseDTO> listarPorRutPaciente(String rut) {
        if (rut == null || rut.isBlank()) {
            return Collections.emptyList();
        }
        return listaEsperaRepository.findByPaciente_Usuario_RutOrderByFechaIngresoDesc(rut.trim())
                .stream()
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    @Transactional
    public ListaEsperaResponseDTO iniciarAtencion(Long idListaEspera, AtencionTriageDTO dto) {
        ListaEspera item = listaEsperaRepository.findById(idListaEspera)
                .orElseThrow(() -> new RuntimeException("Registro de lista de espera no encontrado"));

        item.setEstado("EN_ATENCION");
        item.setFechaAtencion(LocalDateTime.now());
        if (dto != null && dto.getMedicoTratante() != null && !dto.getMedicoTratante().isBlank()) {
            item.setMedicoTratante(dto.getMedicoTratante());
        }
        if (dto != null && dto.getObservaciones() != null) {
            item.setObservaciones(dto.getObservaciones());
        }

        ListaEspera guardado = listaEsperaRepository.save(item);
        firebaseEventPublisher.publishTriageUpdate();
        return mapToResponseDTO(guardado);
    }

    @Transactional
    public ListaEsperaResponseDTO darAlta(Long idListaEspera, AtencionTriageDTO dto) {
        ListaEspera item = listaEsperaRepository.findById(idListaEspera)
                .orElseThrow(() -> new RuntimeException("Registro de lista de espera no encontrado"));

        item.setEstado("ATENDIDO");
        item.setFechaAlta(LocalDateTime.now());
        if (item.getFechaAtencion() == null) {
            item.setFechaAtencion(LocalDateTime.now());
        }

        if (dto != null) {
            if (dto.getDiagnostico() != null && !dto.getDiagnostico().isBlank()) {
                item.setDiagnostico(dto.getDiagnostico());
            }
            if (dto.getObservaciones() != null && !dto.getObservaciones().isBlank()) {
                item.setObservaciones(dto.getObservaciones());
            }
            if (dto.getMedicoTratante() != null && !dto.getMedicoTratante().isBlank()) {
                item.setMedicoTratante(dto.getMedicoTratante());
            }
        }

        ListaEspera guardado = listaEsperaRepository.save(item);
        firebaseEventPublisher.publishTriageUpdate();
        return mapToResponseDTO(guardado);
    }

    @Transactional
    public ListaEsperaResponseDTO clasificarTriage(Long idListaEspera, String nivelUrgencia, String medicoTratante, String observaciones, String especialidad) {
        ListaEspera item = listaEsperaRepository.findById(idListaEspera)
                .orElseThrow(() -> new RuntimeException("Registro de lista de espera no encontrado"));

        // Solo se puede clasificar si está PENDIENTE
        if (!"PENDIENTE".equalsIgnoreCase(item.getEstado())) {
            throw new RuntimeException("Solo se puede clasificar un paciente en estado PENDIENTE");
        }

        String urgenciaNormalizada = nivelUrgencia != null ? nivelUrgencia.toUpperCase().trim() : "MEDIA";
        if (!List.of("ALTA", "MEDIA", "BAJA").contains(urgenciaNormalizada)) {
            urgenciaNormalizada = "MEDIA";
        }

        String escala = "ALTA".equalsIgnoreCase(urgenciaNormalizada) ? "C2" : ("BAJA".equalsIgnoreCase(urgenciaNormalizada) ? "C4" : "C3");
        item.setEscalaTriage(escala);
        item.setNivelUrgencia(urgenciaNormalizada);
        item.setEstado("EN_EVALUACION"); // La enfermera clasificó y derivó al médico
        if (medicoTratante != null && !medicoTratante.isBlank()) {
            item.setMedicoTratante(medicoTratante.trim());
        }
        if (observaciones != null && !observaciones.isBlank()) {
            item.setObservaciones(observaciones.trim());
        }
        if (especialidad != null && !especialidad.isBlank()) {
            item.setEspecialidad(especialidad.trim());
        }

        ListaEspera guardado = listaEsperaRepository.save(item);

        // ── Publicar en RabbitMQ (Cola de Fila Virtual con Prioridad para el Médico) ──
        Paciente pac = guardado.getPaciente();
        Usuario usr = pac != null ? pac.getUsuario() : null;

        TicketTriageMensajeDTO ticketRabbit = TicketTriageMensajeDTO.builder()
                .idListaEspera(guardado.getIdListaEspera())
                .idPaciente(pac != null ? pac.getIdPaciente() : null)
                .rutPaciente(usr != null ? usr.getRut() : "N/A")
                .nombrePaciente(usr != null ? usr.getNombre() : "N/A")
                .especialidad(guardado.getEspecialidad())
                .escalaTriage(guardado.getEscalaTriage())
                .nivelUrgencia(guardado.getNivelUrgencia())
                .presionArterial(guardado.getPresionArterial())
                .frecuenciaCardiaca(guardado.getFrecuenciaCardiaca())
                .temperatura(guardado.getTemperatura())
                .saturacionOxigeno(guardado.getSaturacionOxigeno())
                .motivoConsulta(guardado.getMotivoConsulta())
                .enfermeraResponsable(guardado.getEnfermeraResponsable())
                .medicoTratante(guardado.getMedicoTratante())
                .fechaIngreso(guardado.getFechaIngreso())
                .build();

        triageProducerService.publicarTicketTriage(ticketRabbit);

        try {
            firebaseEventPublisher.publishTriageUpdate();
        } catch (Exception ignored) {}

        return mapToResponseDTO(guardado);
    }

    public ReporteEstadisticasDTO obtenerReportesEstadisticos() {
        List<ListaEspera> todos = listaEsperaRepository.findAll();
        List<Paciente> pacientes = pacienteRepository.findAll();

        long totalPacientes = pacientes.size();
        long pacientesActivos = pacientes.stream()
                .filter(p -> p.getUsuario() != null && Boolean.TRUE.equals(p.getUsuario().getEstado()))
                .count();

        long totalEnEspera = todos.stream().filter(l -> "PENDIENTE".equalsIgnoreCase(l.getEstado())).count();
        long totalEnAtencion = todos.stream().filter(l -> "EN_ATENCION".equalsIgnoreCase(l.getEstado())).count();
        long totalAtendidos = todos.stream().filter(l -> "ATENDIDO".equalsIgnoreCase(l.getEstado())).count();

        // Calcular promedio de espera en minutos
        double tiempoPromedio = todos.stream()
                .filter(l -> l.getFechaIngreso() != null && (l.getFechaAtencion() != null || l.getFechaAlta() != null))
                .mapToLong(l -> {
                    LocalDateTime fin = l.getFechaAtencion() != null ? l.getFechaAtencion() : l.getFechaAlta();
                    return Duration.between(l.getFechaIngreso(), fin).toMinutes();
                })
                .average()
                .orElse(0.0);

        Map<String, Long> urgenciaMap = new LinkedHashMap<>();
        urgenciaMap.put("ALTA", todos.stream().filter(l -> "ALTA".equalsIgnoreCase(l.getNivelUrgencia())).count());
        urgenciaMap.put("MEDIA", todos.stream().filter(l -> "MEDIA".equalsIgnoreCase(l.getNivelUrgencia())).count());
        urgenciaMap.put("BAJA", todos.stream().filter(l -> "BAJA".equalsIgnoreCase(l.getNivelUrgencia())).count());

        Map<String, Long> previsionMap = new LinkedHashMap<>();
        for (Paciente p : pacientes) {
            String prev = p.getPrevision() != null ? p.getPrevision().toUpperCase() : "PARTICULAR";
            previsionMap.put(prev, previsionMap.getOrDefault(prev, 0L) + 1);
        }

        Map<String, Long> especialidadMap = new HashMap<>();
        for (ListaEspera l : todos) {
            String esp = l.getEspecialidad() != null ? l.getEspecialidad() : "General";
            especialidadMap.put(esp, especialidadMap.getOrDefault(esp, 0L) + 1);
        }

        Map<String, Long> sexoMap = new LinkedHashMap<>();
        for (Paciente p : pacientes) {
            String sexo = p.getSexoBiologico() != null ? p.getSexoBiologico().toUpperCase() : "OTRO";
            sexoMap.put(sexo, sexoMap.getOrDefault(sexo, 0L) + 1);
        }

        return ReporteEstadisticasDTO.builder()
                .totalPacientes(totalPacientes)
                .pacientesActivos(pacientesActivos)
                .totalEnEspera(totalEnEspera)
                .totalEnAtencion(totalEnAtencion)
                .totalAtendidos(totalAtendidos)
                .tiempoPromedioEsperaMinutos(Math.round(tiempoPromedio * 10.0) / 10.0)
                .distribucionPorUrgencia(urgenciaMap)
                .distribucionPorPrevision(previsionMap)
                .distribucionPorEspecialidad(especialidadMap)
                .distribucionPorSexo(sexoMap)
                .build();
    }

    private ListaEsperaResponseDTO mapToResponseDTO(ListaEspera item) {
        Paciente pac = item.getPaciente();
        Usuario usr = pac != null ? pac.getUsuario() : null;

        Long minutosEspera = null;
        if (item.getFechaIngreso() != null) {
            LocalDateTime fin = item.getFechaAtencion() != null ? item.getFechaAtencion() : LocalDateTime.now();
            minutosEspera = Duration.between(item.getFechaIngreso(), fin).toMinutes();
        }

        List<String> alergias = Collections.emptyList();
        List<String> cronicas = Collections.emptyList();
        String grupoSanguineo = "N/R";

        if (pac != null && pac.getDatosClinicosSensibles() != null) {
            if (pac.getDatosClinicosSensibles().getAlergias() != null) {
                alergias = pac.getDatosClinicosSensibles().getAlergias();
            }
            if (pac.getDatosClinicosSensibles().getEnfermedadesCronicas() != null) {
                cronicas = pac.getDatosClinicosSensibles().getEnfermedadesCronicas();
            }
            if (pac.getDatosClinicosSensibles().getGrupoSanguineo() != null) {
                grupoSanguineo = pac.getDatosClinicosSensibles().getGrupoSanguineo();
            }
        }

        return ListaEsperaResponseDTO.builder()
                .idListaEspera(item.getIdListaEspera())
                .idPaciente(pac != null ? pac.getIdPaciente() : null)
                .rutPaciente(usr != null ? usr.getRut() : "N/A")
                .nombrePaciente(usr != null ? usr.getNombre() : "N/A")
                .emailPaciente(usr != null ? usr.getEmail() : "N/A")
                .prevision(pac != null ? pac.getPrevision() : "N/A")
                .sexoBiologico(pac != null && pac.getSexoBiologico() != null ? pac.getSexoBiologico() : "OTRO")
                .grupoSanguineo(grupoSanguineo)
                .alergias(alergias)
                .enfermedadesCronicas(cronicas)
                .especialidad(item.getEspecialidad())
                .nivelUrgencia(item.getNivelUrgencia())
                .escalaTriage(item.getEscalaTriage())
                .presionArterial(item.getPresionArterial())
                .frecuenciaCardiaca(item.getFrecuenciaCardiaca())
                .temperatura(item.getTemperatura())
                .saturacionOxigeno(item.getSaturacionOxigeno())
                .enfermeraResponsable(item.getEnfermeraResponsable())
                .estado(item.getEstado())
                .motivoConsulta(item.getMotivoConsulta())
                .diagnostico(item.getDiagnostico())
                .observaciones(item.getObservaciones())
                .medicoTratante(item.getMedicoTratante())
                .fechaIngreso(item.getFechaIngreso())
                .fechaAtencion(item.getFechaAtencion())
                .fechaAlta(item.getFechaAlta())
                .minutosEnEspera(minutosEspera)
                .build();
    }
}
