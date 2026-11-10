package cl.duoc.rednorte.triage.service;

import cl.duoc.rednorte.auth_service.model.Usuario;
import cl.duoc.rednorte.auth_service.repository.UsuarioRepository;
import cl.duoc.rednorte.paciente.model.Paciente;
import cl.duoc.rednorte.paciente.repository.PacienteRepository;
import cl.duoc.rednorte.triage.dto.AtencionTriageDTO;
import cl.duoc.rednorte.triage.dto.IngresoTriageDTO;
import cl.duoc.rednorte.triage.dto.ListaEsperaResponseDTO;
import cl.duoc.rednorte.triage.dto.ReporteEstadisticasDTO;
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

    @Autowired(required = false)
    private cl.duoc.rednorte.streaming.service.HospitalStreamProducer hospitalStreamProducer;

    @Autowired(required = false)
    private cl.duoc.rednorte.streaming.service.HospitalMetricsAggregatorService metricsAggregatorService;

    @Autowired(required = false)
    private org.springframework.messaging.simp.SimpMessagingTemplate wsTemplate;

    @Transactional
    public ListaEsperaResponseDTO ingresarPaciente(IngresoTriageDTO dto) {
        Usuario usuario = usuarioRepository.findByRut(dto.getRutPaciente().trim())
                .orElseThrow(() -> new RuntimeException("Paciente con RUT " + dto.getRutPaciente() + " no encontrado"));

        if (!Boolean.TRUE.equals(usuario.getEstado())) {
            throw new RuntimeException("El paciente se encuentra bloqueado o inactivo en el sistema.");
        }

        Paciente paciente = pacienteRepository.findByUsuario_IdUsuario(usuario.getIdUsuario())
                .orElseThrow(() -> new RuntimeException("Ficha de paciente no encontrada para el RUT indicado"));

        String urgenciaNormalizada = dto.getNivelUrgencia().toUpperCase().trim();
        if (!List.of("ALTA", "MEDIA", "BAJA").contains(urgenciaNormalizada)) {
            urgenciaNormalizada = "MEDIA";
        }

        ListaEspera item = ListaEspera.builder()
                .paciente(paciente)
                .especialidad(dto.getEspecialidad().trim())
                .nivelUrgencia(urgenciaNormalizada)
                .estado("PENDIENTE")
                .motivoConsulta(dto.getMotivoConsulta())
                .medicoTratante(dto.getMedicoTratante() != null && !dto.getMedicoTratante().isBlank() ? dto.getMedicoTratante().trim() : null)
                .fechaIngreso(LocalDateTime.now())
                .build();

        ListaEspera guardado = listaEsperaRepository.save(item);
        firebaseEventPublisher.publishTriageUpdate();

        if (hospitalStreamProducer != null) {
            String cat = "ALTA".equals(urgenciaNormalizada) ? "C2" : ("BAJA".equals(urgenciaNormalizada) ? "C4" : "C3");
            hospitalStreamProducer.publicarEventoHospitalario(cl.duoc.rednorte.streaming.dto.EventoHospitalarioDTO.builder()
                    .tipoEvento(cl.duoc.rednorte.streaming.dto.TipoEventoHospitalario.PACIENTE_ARRIBO)
                    .idListaEspera(guardado.getIdListaEspera())
                    .pacienteId(paciente.getIdPaciente())
                    .rut(usuario.getRut())
                    .nombrePaciente(usuario.getNombre())
                    .categoriaTriage(cat)
                    .nivelUrgencia(urgenciaNormalizada)
                    .tiempoEsperaMinutos(0.0)
                    .profesionalResponsable("Admisión Urgencias")
                    .detalle("Ingreso DAU: " + (guardado.getMotivoConsulta() != null ? guardado.getMotivoConsulta() : "Consulta Urgencia"))
                    .timestamp(LocalDateTime.now())
                    .build());
        }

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

        String obsPrevia = item.getObservaciones() != null ? item.getObservaciones() : "";
        String obsDto = (dto != null && dto.getObservaciones() != null) ? dto.getObservaciones() : "";
        String obsCombinada = obsPrevia + " " + obsDto;
        String cat = obsCombinada.contains("C1") ? "C1" : (obsCombinada.contains("C2") ? "C2" : (obsCombinada.contains("C4") ? "C4" : ("ALTA".equalsIgnoreCase(item.getNivelUrgencia()) ? "C2" : "C3")));

        String boxIdAsignado = "BOX-GEN-01";
        if (metricsAggregatorService != null) {
            String boxPreferido = metricsAggregatorService.extraerBoxIdExplicit(obsCombinada);
            String tipoRequerido = metricsAggregatorService.extraerTipoBoxDesdeObservaciones(obsCombinada, cat);
            String boxHabilitado = metricsAggregatorService.buscarBoxHabilitadoParaAsignacion(boxPreferido, tipoRequerido);
            if (boxHabilitado == null) {
                throw new IllegalArgumentException("Todos los boxes del tipo asignado (" + tipoRequerido + ") se encuentran ocupados en este momento. El paciente debe permanecer en Sala de Espera hasta que se desocupe una unidad.");
            }
            boxIdAsignado = boxHabilitado;
        }

        item.setEstado("EN_ATENCION");
        item.setFechaAtencion(LocalDateTime.now());
        if (dto != null && dto.getMedicoTratante() != null && !dto.getMedicoTratante().isBlank()
                && !dto.getMedicoTratante().toLowerCase().contains("turno")) {
            item.setMedicoTratante(dto.getMedicoTratante().trim());
        }

        String nuevaObs = obsPrevia.replaceAll("\\[BOX_PENDIENTE:[^\\]]+\\]", "").trim();
        if (!nuevaObs.contains("[BOX_ID:")) {
            nuevaObs = "[BOX_ID:" + boxIdAsignado + "] " + nuevaObs;
        }
        if (dto != null && dto.getObservaciones() != null && !dto.getObservaciones().isBlank() && !nuevaObs.contains(dto.getObservaciones())) {
            nuevaObs = nuevaObs + " | " + dto.getObservaciones();
        }
        if (nuevaObs.length() > 990) {
            nuevaObs = nuevaObs.substring(0, 990);
        }
        item.setObservaciones(nuevaObs.trim());

        ListaEspera guardado = listaEsperaRepository.save(item);
        firebaseEventPublisher.publishTriageUpdate();

        if (hospitalStreamProducer != null) {
            String rut = guardado.getPaciente() != null && guardado.getPaciente().getUsuario() != null ? guardado.getPaciente().getUsuario().getRut() : "N/A";
            String nombre = guardado.getPaciente() != null && guardado.getPaciente().getUsuario() != null ? guardado.getPaciente().getUsuario().getNombre() : "Paciente";
            double esperaMin = guardado.getFechaIngreso() != null ? Duration.between(guardado.getFechaIngreso(), guardado.getFechaAtencion()).toSeconds() / 60.0 : 5.0;

            hospitalStreamProducer.publicarEventoHospitalario(cl.duoc.rednorte.streaming.dto.EventoHospitalarioDTO.builder()
                    .tipoEvento(cl.duoc.rednorte.streaming.dto.TipoEventoHospitalario.BOX_ASIGNADO)
                    .idListaEspera(guardado.getIdListaEspera())
                    .pacienteId(guardado.getPaciente() != null ? guardado.getPaciente().getIdPaciente() : null)
                    .rut(rut)
                    .nombrePaciente(nombre)
                    .boxId(boxIdAsignado)
                    .categoriaTriage(cat)
                    .nivelUrgencia(guardado.getNivelUrgencia())
                    .tiempoEsperaMinutos(Math.round(esperaMin * 10.0) / 10.0)
                    .profesionalResponsable(guardado.getMedicoTratante() != null ? guardado.getMedicoTratante() : "Médico de Turno")
                    .detalle("Ingreso desde Sala de Espera a " + boxIdAsignado + " (Habilitado)")
                    .timestamp(LocalDateTime.now())
                    .build());
        }
        if (metricsAggregatorService != null) {
            metricsAggregatorService.difundirMetricasConsolidadas();
        }

        return mapToResponseDTO(guardado);
    }

    @Autowired
    private cl.duoc.rednorte.producer.TriageEventProducer triageEventProducer;

    @Autowired
    private cl.duoc.rednorte.producer.FarmaciaEventProducer farmaciaEventProducer;

    @Autowired
    private cl.duoc.rednorte.producer.NotificationProducer notificationProducer;

    @Autowired
    private cl.duoc.rednorte.producer.AuditLogProducer auditLogProducer;

    private String normalizarNombreMedico(String nombre) {
        if (nombre == null) return "";
        return java.text.Normalizer.normalize(nombre, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .toLowerCase()
                .replaceAll("^(dr\\.|dra\\.|dr\\(a\\)\\.|doctor|doctora)\\s*", "")
                .replaceAll("[^a-z0-9]", "");
    }

    @Transactional
    public ListaEsperaResponseDTO darAlta(Long idListaEspera, AtencionTriageDTO dto) {
        ListaEspera item = listaEsperaRepository.findById(idListaEspera)
                .orElseThrow(() -> new RuntimeException("Registro de lista de espera no encontrado"));

        // ── Control de Custodia Médica y Propiedad de Atención ──
        org.springframework.security.core.Authentication auth =
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        boolean isAdminOrSuperuser = auth != null && auth.getAuthorities().stream().anyMatch(a -> {
            String aut = a.getAuthority().toUpperCase();
            return aut.contains("ADMIN") || aut.contains("SUPERUSER");
        });

        if (!isAdminOrSuperuser && item.getMedicoTratante() != null && !item.getMedicoTratante().isBlank()) {
            String cleanAsignado = normalizarNombreMedico(item.getMedicoTratante());
            boolean esGenerico = cleanAsignado.contains("turno") || cleanAsignado.contains("sinasignar") || cleanAsignado.isBlank();

            if (!esGenerico && dto != null && dto.getMedicoTratante() != null && !dto.getMedicoTratante().isBlank()) {
                String cleanSolicitante = normalizarNombreMedico(dto.getMedicoTratante());
                if (!cleanAsignado.equals(cleanSolicitante) && !cleanAsignado.contains(cleanSolicitante) && !cleanSolicitante.contains(cleanAsignado)) {
                    throw new IllegalArgumentException("Acceso Restringido: El paciente está en atención con " + item.getMedicoTratante() +
                            ". Solo el médico tratante asignado o un Administrador pueden emitir el alta médica. Utilice 'Tomar Caso' si necesita transferir la atención.");
                }
            }
        }

        item.setEstado("ATENDIDO");
        item.setFechaAlta(LocalDateTime.now());
        if (item.getFechaAtencion() == null) {
            item.setFechaAtencion(LocalDateTime.now());
        }

        String obsEnfermeriaPrevia = item.getObservaciones();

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

        // ── Emitir Evento Asíncrono de Receta Electrónica a RabbitMQ ──
        try {
            String rut = guardado.getPaciente() != null && guardado.getPaciente().getUsuario() != null
                    ? guardado.getPaciente().getUsuario().getRut() : "N/A";
            String nombre = guardado.getPaciente() != null && guardado.getPaciente().getUsuario() != null
                    ? guardado.getPaciente().getUsuario().getNombre() : "Paciente";
            String email = guardado.getPaciente() != null && guardado.getPaciente().getUsuario() != null
                    ? guardado.getPaciente().getUsuario().getEmail() : null;

            java.util.List<cl.duoc.rednorte.producer.dto.RecetaMedicaEventDTO.FarmacoItemDTO> listaFarmacos = new java.util.ArrayList<>();

            if (dto != null && dto.getFarmacos() != null && !dto.getFarmacos().isEmpty()) {
                for (var f : dto.getFarmacos()) {
                    if (f != null && f.principioActivo() != null && !f.principioActivo().isBlank()) {
                        String dosis = (f.dosis() != null && !f.dosis().isBlank()) ? f.dosis() : "Dosis habitual";
                        String freq = (f.frecuencia() != null && !f.frecuencia().isBlank()) ? f.frecuencia() : "Según pauta médica";
                        listaFarmacos.add(new cl.duoc.rednorte.producer.dto.RecetaMedicaEventDTO.FarmacoItemDTO(f.principioActivo().trim(), dosis.trim(), freq.trim()));
                    }
                }
            } else if (guardado.getObservaciones() != null && guardado.getObservaciones().contains("Prescripción:")) {
                String rxPart = guardado.getObservaciones().substring(guardado.getObservaciones().indexOf("Prescripción:") + "Prescripción:".length()).trim();
                String[] items = rxPart.split(",\\s*");
                for (String it : items) {
                    if (it.contains("(") && it.contains(")")) {
                        String med = it.substring(0, it.indexOf("(")).trim();
                        String sub = it.substring(it.indexOf("(") + 1, it.indexOf(")")).trim();
                        String[] parts = sub.split("-\\s*");
                        String dosis = parts.length > 0 ? parts[0].trim() : "1 unidad";
                        String freq = parts.length > 1 ? parts[1].trim() : "Según indicación";
                        listaFarmacos.add(new cl.duoc.rednorte.producer.dto.RecetaMedicaEventDTO.FarmacoItemDTO(med, dosis, freq));
                    } else if (!it.isBlank()) {
                        listaFarmacos.add(new cl.duoc.rednorte.producer.dto.RecetaMedicaEventDTO.FarmacoItemDTO(it.trim(), "1 unidad", "Según indicación"));
                    }
                }
            }

            if (listaFarmacos.isEmpty()) {
                listaFarmacos.add(new cl.duoc.rednorte.producer.dto.RecetaMedicaEventDTO.FarmacoItemDTO("Indicación Médica General", "1 dosis", "Según pauta médica"));
            }

            // Separar indicaciones del médico de las notas de triage/enfermería
            String indicacionesMedicas = null;
            if (dto != null && dto.getIndicaciones() != null && !dto.getIndicaciones().isBlank()) {
                indicacionesMedicas = dto.getIndicaciones().trim();
            } else if (dto != null && dto.getObservaciones() != null && !dto.getObservaciones().isBlank()) {
                String obs = dto.getObservaciones();
                if (obs.contains("Prescripción:")) {
                    obs = obs.substring(0, obs.indexOf("Prescripción:")).replace("|", "").trim();
                }
                if (!obs.isBlank() && !obs.startsWith("[TRIAGE")) {
                    indicacionesMedicas = obs;
                }
            }

            if (indicacionesMedicas == null || indicacionesMedicas.isBlank()) {
                indicacionesMedicas = "Cumplir indicaciones terapéuticas y farmacológicas según posología prescrita. En caso de presentar signos de alarma o descompensación, reconsultar de inmediato en el servicio de urgencias.";
            }

            cl.duoc.rednorte.producer.dto.RecetaMedicaEventDTO recetaDto = new cl.duoc.rednorte.producer.dto.RecetaMedicaEventDTO(
                    guardado.getIdListaEspera(),
                    rut,
                    nombre,
                    email,
                    guardado.getMedicoTratante() != null ? guardado.getMedicoTratante() : "Médico de Turno",
                    guardado.getDiagnostico() != null ? guardado.getDiagnostico() : "Consulta de Urgencia",
                    listaFarmacos,
                    indicacionesMedicas,
                    LocalDateTime.now()
            );

            farmaciaEventProducer.emitirRecetaAlta(recetaDto);

            // Enviar notificación por correo al paciente mediante RabbitMQ (se envía todo para permitir captura de fallos en DLQ)
            if (email != null && !email.isBlank()) {
                try {
                    String cuerpoEmail = String.format(
                        "Estimado(a) %s,\n\n" +
                        "Le informamos que su atención médica en el Servicio de Urgencias de RedNorte ha finalizado exitosamente.\n\n" +
                        "📋 Resumen de Atención Médica:\n" +
                        "• Diagnóstico: %s\n" +
                        "• Médico Tratante: %s\n" +
                        "• Indicaciones Médicas: %s\n" +
                        (listaFarmacos != null && !listaFarmacos.isEmpty() ? "• Prescripción Farmacéutica: " + listaFarmacos.size() + " medicamento(s) listos para retiro en Farmacia Hospitalaria.\n" : "• Medicamentos: Sin prescripción farmacológica adicional.\n") +
                        "\n📑 Puede consultar su historial clínico y descargar su Epicrisis / Receta Digital con sello criptográfico AMQP en el Portal del Paciente: https://rednorte.camnr.uk\n\n" +
                        "Atentamente,\nServicio de Urgencias y Farmacia Hospitalaria — RedNorte",
                        nombre != null ? nombre : "Paciente",
                        guardado.getDiagnostico() != null ? guardado.getDiagnostico() : "Atención de Urgencia",
                        guardado.getMedicoTratante() != null ? guardado.getMedicoTratante() : "Médico de Turno",
                        indicacionesMedicas
                    );

                    notificationProducer.enviarNotificacionEmail(new cl.duoc.rednorte.producer.dto.NotificationEmailDTO(
                        "alta",
                        email.trim(),
                        nombre != null ? nombre : "Paciente",
                        "📄 Comprobante Oficial de Atención y Alta Médica — RedNorte",
                        cuerpoEmail
                    ));
                } catch (Exception notifEx) {
                    System.err.println("⚠️ Error encolando correo de alta a paciente: " + notifEx.getMessage());
                }
            }

            // Registrar en auditoría clínica
            auditLogProducer.registrarAuditoria(new cl.duoc.rednorte.producer.dto.AuditLogDTO(
                    "ALTA_MEDICA",
                    "EMISION_ALTA_Y_RECETA",
                    rut,
                    guardado.getMedicoTratante(),
                    "Alta otorgada con diagnóstico: " + guardado.getDiagnostico(),
                    LocalDateTime.now()
            ));

            if (hospitalStreamProducer != null) {
                String obs = (guardado.getObservaciones() != null ? guardado.getObservaciones() : "") + " " + (obsEnfermeriaPrevia != null ? obsEnfermeriaPrevia : "");
                String cat = obs.contains("C1") ? "C1" : (obs.contains("C2") ? "C2" : ("ALTA".equalsIgnoreCase(guardado.getNivelUrgencia()) ? "C2" : "C3"));
                String boxIdExplicit = metricsAggregatorService != null ? metricsAggregatorService.extraerBoxIdExplicit(obs) : null;
                String boxId = (boxIdExplicit != null && !boxIdExplicit.isBlank())
                        ? boxIdExplicit
                        : ("C1".equals(cat) ? "BOX-REAN-01" : "BOX-GEN-01");
                hospitalStreamProducer.publicarEventoHospitalario(cl.duoc.rednorte.streaming.dto.EventoHospitalarioDTO.builder()
                        .tipoEvento(cl.duoc.rednorte.streaming.dto.TipoEventoHospitalario.PACIENTE_ALTA)
                        .idListaEspera(guardado.getIdListaEspera())
                        .pacienteId(guardado.getPaciente() != null ? guardado.getPaciente().getIdPaciente() : null)
                        .rut(rut)
                        .nombrePaciente(nombre)
                        .boxId(boxId)
                        .categoriaTriage(cat)
                        .nivelUrgencia(guardado.getNivelUrgencia())
                        .profesionalResponsable(guardado.getMedicoTratante() != null ? guardado.getMedicoTratante() : "Médico de Turno")
                        .detalle("Alta médica emitida (" + boxId + " liberado): " + (guardado.getDiagnostico() != null ? guardado.getDiagnostico() : "Atención finalizada"))
                        .timestamp(LocalDateTime.now())
                        .build());
            }
            if (metricsAggregatorService != null) {
                metricsAggregatorService.difundirMetricasConsolidadas();
            }

        } catch (Exception amqpEx) {
            System.err.println("⚠️ Error publicando evento AMQP de Alta: " + amqpEx.getMessage());
        }

        return mapToResponseDTO(guardado);
    }

    @Transactional
    public ListaEsperaResponseDTO reasignarAtencion(Long idListaEspera, AtencionTriageDTO dto) {
        ListaEspera item = listaEsperaRepository.findById(idListaEspera)
                .orElseThrow(() -> new RuntimeException("Registro de lista de espera no encontrado"));

        String medicoAnterior = item.getMedicoTratante() != null ? item.getMedicoTratante() : "Sin asignar";
        String nuevoMedico = (dto != null && dto.getMedicoTratante() != null && !dto.getMedicoTratante().isBlank())
                ? dto.getMedicoTratante() : "Médico de Turno";

        item.setMedicoTratante(nuevoMedico);
        item.setEstado("EN_ATENCION");
        item.setFechaAtencion(LocalDateTime.now());
        if (dto != null && dto.getObservaciones() != null && !dto.getObservaciones().isBlank()) {
            String obsExistente = item.getObservaciones() != null ? item.getObservaciones() + " | " : "";
            item.setObservaciones(obsExistente + "[Traspaso de caso de " + medicoAnterior + " a " + nuevoMedico + ": " + dto.getObservaciones() + "]");
        }

        ListaEspera guardado = listaEsperaRepository.save(item);
        firebaseEventPublisher.publishTriageUpdate();

        try {
            auditLogProducer.registrarAuditoria(new cl.duoc.rednorte.producer.dto.AuditLogDTO(
                    "TRIAGE_REASIGNACION",
                    "TRANSFERENCIA_CASO",
                    guardado.getPaciente() != null && guardado.getPaciente().getUsuario() != null ? guardado.getPaciente().getUsuario().getRut() : "N/A",
                    nuevoMedico,
                    "Caso transferido desde " + medicoAnterior + " a " + nuevoMedico,
                    LocalDateTime.now()
            ));
        } catch (Exception e) {
            System.err.println("⚠️ Error registrando auditoría de reasignación: " + e.getMessage());
        }

        return mapToResponseDTO(guardado);
    }

    @Transactional
    public ListaEsperaResponseDTO clasificarTriage(Long idListaEspera, String nivelUrgencia, String medicoTratante, String observaciones) {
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

        String rut = item.getPaciente() != null && item.getPaciente().getUsuario() != null
                ? item.getPaciente().getUsuario().getRut() : "N/A";
        String nombre = item.getPaciente() != null && item.getPaciente().getUsuario() != null
                ? item.getPaciente().getUsuario().getNombre() : "Paciente";

        String manchester = "C3";
        if (observaciones != null && observaciones.contains("TRIAGE C1")) manchester = "C1";
        else if (observaciones != null && observaciones.contains("TRIAGE C2")) manchester = "C2";
        else if (observaciones != null && observaciones.contains("TRIAGE C4")) manchester = "C4";
        else if (observaciones != null && observaciones.contains("TRIAGE C5")) manchester = "C5";
        else if ("ALTA".equalsIgnoreCase(urgenciaNormalizada)) manchester = "C2";
        else if ("BAJA".equalsIgnoreCase(urgenciaNormalizada)) manchester = "C4";

        // Liberar Box de Evaluación de Enfermería (BOX-TRIAGE-01 / 02)
        if (metricsAggregatorService != null) {
            metricsAggregatorService.liberarBoxTriageEnfermeria(rut, nombre);
        }

        String obsLimpias = observaciones != null ? observaciones.trim() : "";
        String boxHabilitado = null;
        String tipoRequerido = "GENERAL";

        if (metricsAggregatorService != null) {
            String boxPreferido = metricsAggregatorService.extraerBoxIdExplicit(obsLimpias);
            tipoRequerido = metricsAggregatorService.extraerTipoBoxDesdeObservaciones(obsLimpias, manchester);
            // Si la enfermera no marcó explícitamente espera por falta de cupo, verificar si hay box habilitado
            if (!obsLimpias.contains("[BOX_PENDIENTE:")) {
                boxHabilitado = metricsAggregatorService.buscarBoxHabilitadoParaAsignacion(boxPreferido, tipoRequerido);
            }
        }

        item.setNivelUrgencia(urgenciaNormalizada);
        if (medicoTratante != null && !medicoTratante.isBlank()
                && !medicoTratante.toLowerCase().contains("turno")
                && !medicoTratante.toLowerCase().contains("sin preferencia")) {
            item.setMedicoTratante(medicoTratante.trim());
        } else {
            item.setMedicoTratante(null);
        }

        if (boxHabilitado != null) {
            // Hay box habilitado de ese tipo -> Paciente ingresa directamente al Box Clínico asignado
            item.setEstado("EN_ATENCION");
            item.setFechaAtencion(LocalDateTime.now());
            obsLimpias = obsLimpias.replaceAll("\\[BOX_ID:[^\\]]+\\]", "").replaceAll("\\[BOX_PENDIENTE:[^\\]]+\\]", "").trim();
            obsLimpias = "[BOX_ID:" + boxHabilitado + "] " + obsLimpias;
        } else {
            // Todos los boxes de ese tipo están ocupados -> Paciente vuelve a Sala de Espera hasta que se desocupe uno
            item.setEstado("EN_EVALUACION");
            obsLimpias = obsLimpias.replaceAll("\\[BOX_ID:[^\\]]+\\]", "").trim();
            if (!obsLimpias.contains("[BOX_PENDIENTE:")) {
                obsLimpias = "[BOX_PENDIENTE:" + tipoRequerido + "] " + obsLimpias;
            }
        }

        if (obsLimpias.length() > 990) {
            obsLimpias = obsLimpias.substring(0, 990);
        }
        item.setObservaciones(obsLimpias);

        ListaEspera guardado = listaEsperaRepository.save(item);
        firebaseEventPublisher.publishTriageUpdate();

        // ── Emitir Evento Asíncrono de Triage a RabbitMQ (Topic Exchange) ──
        try {
            cl.duoc.rednorte.producer.dto.TriageEventDTO triageDto = new cl.duoc.rednorte.producer.dto.TriageEventDTO(
                    guardado.getIdListaEspera(),
                    rut,
                    nombre,
                    urgenciaNormalizada,
                    manchester,
                    boxHabilitado != null ? boxHabilitado : "Sala de Espera (" + tipoRequerido + " ocupado)",
                    guardado.getMedicoTratante(),
                    obsLimpias,
                    obsLimpias,
                    LocalDateTime.now()
            );

            triageEventProducer.publicarEvaluacionTriage(triageDto);

            auditLogProducer.registrarAuditoria(new cl.duoc.rednorte.producer.dto.AuditLogDTO(
                    "TRIAGE",
                    "CLASIFICACION_URGENCIA",
                    rut,
                    medicoTratante != null ? medicoTratante : "Enfermería Triage",
                    "Paciente categorizado en Manchester: " + manchester + " (" + urgenciaNormalizada + ")",
                    LocalDateTime.now()
            ));

            if (hospitalStreamProducer != null) {
                double esperaMin = guardado.getFechaIngreso() != null ? Duration.between(guardado.getFechaIngreso(), LocalDateTime.now()).toSeconds() / 60.0 : 2.0;
                hospitalStreamProducer.publicarEventoHospitalario(cl.duoc.rednorte.streaming.dto.EventoHospitalarioDTO.builder()
                        .tipoEvento(cl.duoc.rednorte.streaming.dto.TipoEventoHospitalario.TRIAGE_COMPLETADO)
                        .idListaEspera(guardado.getIdListaEspera())
                        .pacienteId(guardado.getPaciente() != null ? guardado.getPaciente().getIdPaciente() : null)
                        .rut(rut)
                        .nombrePaciente(nombre)
                        .boxId(boxHabilitado)
                        .categoriaTriage(manchester)
                        .nivelUrgencia(urgenciaNormalizada)
                        .tiempoEsperaMinutos(Math.round(esperaMin * 10.0) / 10.0)
                        .profesionalResponsable(medicoTratante != null ? medicoTratante : "Enfermería Triage")
                        .detalle(boxHabilitado != null
                                ? "Evaluado en Triage (" + manchester + ") -> Derivado a " + boxHabilitado
                                : "Evaluado en Triage (" + manchester + ") -> Vuelve a Sala de Espera (Sin cupo en " + tipoRequerido + ")")
                        .timestamp(LocalDateTime.now())
                        .build());

                if (boxHabilitado != null) {
                    hospitalStreamProducer.publicarEventoHospitalario(cl.duoc.rednorte.streaming.dto.EventoHospitalarioDTO.builder()
                            .tipoEvento(cl.duoc.rednorte.streaming.dto.TipoEventoHospitalario.BOX_ASIGNADO)
                            .idListaEspera(guardado.getIdListaEspera())
                            .pacienteId(guardado.getPaciente() != null ? guardado.getPaciente().getIdPaciente() : null)
                            .rut(rut)
                            .nombrePaciente(nombre)
                            .boxId(boxHabilitado)
                            .categoriaTriage(manchester)
                            .nivelUrgencia(urgenciaNormalizada)
                            .tiempoEsperaMinutos(Math.round(esperaMin * 10.0) / 10.0)
                            .profesionalResponsable(guardado.getMedicoTratante() != null ? guardado.getMedicoTratante() : "Médico de Turno")
                            .detalle("Ingreso inmediato a " + boxHabilitado + " tras evaluación de enfermería")
                            .timestamp(LocalDateTime.now())
                            .build());
                }
            }
            if (metricsAggregatorService != null) {
                metricsAggregatorService.difundirMetricasConsolidadas();
            }

            if (wsTemplate != null) {
                wsTemplate.convertAndSend("/topic/triage-actualizaciones", Map.of(
                        "tipo", "ORDEN_LABORATORIO_ENFERMERIA",
                        "idListaEspera", guardado.getIdListaEspera(),
                        "rutPaciente", rut,
                        "nombrePaciente", nombre,
                        "observaciones", obsLimpias,
                        "timestamp", LocalDateTime.now().toString()
                ));
            }

        } catch (Exception amqpEx) {
            System.err.println("⚠️ Error publicando evento AMQP de Triage: " + amqpEx.getMessage());
        }

        return mapToResponseDTO(guardado);
    }

    /**
     * Marca la orden de laboratorio de enfermería como completada cuando el resultado es dentro de rangos normales.
     */
    @Transactional
    public void marcarOrdenLaboratorioNormal(cl.duoc.rednorte.streaming.dto.LaboratorioResultadoDTO resultado) {
        if (resultado == null) return;
        ListaEspera target = null;
        if (resultado.getIdListaEspera() != null) {
            target = listaEsperaRepository.findById(resultado.getIdListaEspera()).orElse(null);
        }
        if (target == null && resultado.getRut() != null) {
            for (ListaEspera item : listaEsperaRepository.findActivosOrdenadosPorPrioridad()) {
                if (item.getPaciente() != null && item.getPaciente().getUsuario() != null
                        && resultado.getRut().trim().equalsIgnoreCase(item.getPaciente().getUsuario().getRut().trim())) {
                    target = item;
                    break;
                }
            }
        }
        if (target != null) {
            String obsActual = target.getObservaciones() != null ? target.getObservaciones() : "";
            String obsSinOrdenPendiente = obsActual.replace("[ORDEN_LAB:", "[ORDEN_LAB_COMPLETADA:");
            String selloNormal = String.format("[🧪 LAB VALIDADO NORMAL: %s = %s %s]",
                    resultado.getNombreExamen(), resultado.getValorMedido(), resultado.getUnidadMedida());
            String nuevaObs = selloNormal + (obsSinOrdenPendiente.isBlank() ? "" : " | " + obsSinOrdenPendiente);
            if (nuevaObs.length() > 990) nuevaObs = nuevaObs.substring(0, 990);
            target.setObservaciones(nuevaObs);
            listaEsperaRepository.save(target);
            firebaseEventPublisher.publishTriageUpdate();
            if (wsTemplate != null) {
                wsTemplate.convertAndSend("/topic/triage-actualizaciones", Map.of(
                        "tipo", "RESULTADO_NORMAL_LIS",
                        "idListaEspera", target.getIdListaEspera(),
                        "timestamp", LocalDateTime.now().toString()
                ));
            }
        }
    }

    /**
     * Escalamiento reactivo automático de Triage gatillado por un Valor de Pánico en el Stream de Laboratorio (Propuesta 4).
     */
    @Transactional
    public ListaEsperaResponseDTO escalarPrioridadPorValorPanico(cl.duoc.rednorte.streaming.dto.LaboratorioResultadoDTO resultado) {
        ListaEspera target = null;

        // 1. Buscar por idListaEspera si viene informado
        if (resultado.getIdListaEspera() != null) {
            target = listaEsperaRepository.findById(resultado.getIdListaEspera()).orElse(null);
        }

        // 2. Si no viene idListaEspera, buscar atención activa del paciente por RUT o ID
        if (target == null) {
            List<ListaEspera> activos = listaEsperaRepository.findActivosOrdenadosPorPrioridad();
            for (ListaEspera item : activos) {
                if (item.getPaciente() != null) {
                    boolean matchId = resultado.getPacienteId() != null && resultado.getPacienteId().equals(item.getPaciente().getIdPaciente());
                    boolean matchRut = resultado.getRut() != null && item.getPaciente().getUsuario() != null
                            && resultado.getRut().trim().equalsIgnoreCase(item.getPaciente().getUsuario().getRut().trim());
                    if (matchId || matchRut) {
                        target = item;
                        break;
                    }
                }
            }
        }

        // 3. Si el paciente registrado aún no estaba en lista de espera activa, crear ingreso de urgencia inmediato
        if (target == null) {
            Paciente pac = null;
            if (resultado.getPacienteId() != null) {
                pac = pacienteRepository.findById(resultado.getPacienteId()).orElse(null);
            }
            if (pac == null && resultado.getRut() != null && !resultado.getRut().isBlank()) {
                pac = usuarioRepository.findByRut(resultado.getRut().trim())
                        .flatMap(u -> pacienteRepository.findByUsuario_IdUsuario(u.getIdUsuario()))
                        .orElse(null);
            }
            if (pac != null) {
                target = ListaEspera.builder()
                        .paciente(pac)
                        .especialidad("Medicina de Urgencia / Reanimación")
                        .nivelUrgencia("ALTA")
                        .estado("EN_EVALUACION")
                        .motivoConsulta("Ingreso reactivo por Valor de Pánico en Laboratorio: " + resultado.getNombreExamen())
                        .fechaIngreso(LocalDateTime.now())
                        .build();
            }
        }

        if (target == null) {
            return null;
        }

        String prioridadPrevia = target.getNivelUrgencia();
        target.setNivelUrgencia("ALTA");
        if ("PENDIENTE".equalsIgnoreCase(target.getEstado())) {
            target.setEstado("EN_EVALUACION");
        }

        String selloPanico = String.format(
                "[🚨 TRIAGE C1 -SHOCK ROOM- ESCALADO POR STREAMING LIS: %s = %s %s (%s) | Validado por %s]",
                resultado.getNombreExamen(),
                resultado.getValorMedido(),
                resultado.getUnidadMedida(),
                resultado.getDiagnosticoCriticoAsociado() != null ? resultado.getDiagnosticoCriticoAsociado() : "Valor de Pánico Vital",
                resultado.getTecnologoValidador() != null ? resultado.getTecnologoValidador() : "Laboratorio Central"
        );

        String obsBase = target.getObservaciones() != null ? target.getObservaciones() : "";
        obsBase = obsBase.replace("[ORDEN_LAB:", "[ORDEN_LAB_COMPLETADA:");

        if (metricsAggregatorService != null) {
            if ("EN_ATENCION".equalsIgnoreCase(target.getEstado())) {
                String reanLibre = metricsAggregatorService.buscarBoxHabilitadoParaAsignacion(null, "REANIMACION");
                if (reanLibre != null) {
                    obsBase = obsBase.replaceAll("\\[BOX_ID:[^\\]]+\\]", "").trim();
                    obsBase = "[BOX_ID:" + reanLibre + "] " + obsBase;
                }
            } else {
                obsBase = obsBase.replaceAll("\\[BOX_PENDIENTE:[^\\]]+\\]", "").trim();
                obsBase = "[BOX_PENDIENTE:REANIMACION] " + obsBase;
            }
        }

        String obsPrevia = !obsBase.isBlank() ? " | " + obsBase : "";
        String nuevaObs = selloPanico + obsPrevia;
        if (nuevaObs.length() > 990) {
            nuevaObs = nuevaObs.substring(0, 990);
        }
        target.setObservaciones(nuevaObs);

        ListaEspera guardado = listaEsperaRepository.save(target);
        firebaseEventPublisher.publishTriageUpdate();
        if (metricsAggregatorService != null) {
            metricsAggregatorService.difundirMetricasConsolidadas();
        }

        String rut = guardado.getPaciente() != null && guardado.getPaciente().getUsuario() != null
                ? guardado.getPaciente().getUsuario().getRut() : (resultado.getRut() != null ? resultado.getRut() : "N/A");
        String nombre = guardado.getPaciente() != null && guardado.getPaciente().getUsuario() != null
                ? guardado.getPaciente().getUsuario().getNombre() : (resultado.getNombrePaciente() != null ? resultado.getNombrePaciente() : "Paciente");

        try {
            auditLogProducer.registrarAuditoria(new cl.duoc.rednorte.producer.dto.AuditLogDTO(
                    "STREAMING_LIS",
                    "ESCALAMIENTO_AUTOMATICO_C1",
                    rut,
                    resultado.getTecnologoValidador() != null ? resultado.getTecnologoValidador() : "Motor Streaming LIS",
                    "Paciente " + nombre + " escalado automáticamente de " + prioridadPrevia + " a ALTA (C1 Shock Room) por "
                            + resultado.getNombreExamen() + " = " + resultado.getValorMedido() + " " + resultado.getUnidadMedida(),
                    LocalDateTime.now()
            ));
        } catch (Exception e) {
            System.err.println("⚠️ Error registrando auditoría de escalamiento LIS: " + e.getMessage());
        }

        if (hospitalStreamProducer != null) {
            boolean yaEnAtencion = "EN_ATENCION".equalsIgnoreCase(guardado.getEstado());
            hospitalStreamProducer.publicarEventoHospitalario(cl.duoc.rednorte.streaming.dto.EventoHospitalarioDTO.builder()
                    .tipoEvento(cl.duoc.rednorte.streaming.dto.TipoEventoHospitalario.ESCALAMIENTO_CRITICO_LIS)
                    .idListaEspera(guardado.getIdListaEspera())
                    .pacienteId(guardado.getPaciente() != null ? guardado.getPaciente().getIdPaciente() : null)
                    .rut(rut)
                    .nombrePaciente(nombre)
                    .boxId(yaEnAtencion ? "BOX-REAN-01" : null)
                    .categoriaTriage("C1")
                    .nivelUrgencia("ALTA")
                    .tiempoEsperaMinutos(0.5)
                    .profesionalResponsable(guardado.getMedicoTratante() != null ? guardado.getMedicoTratante() : (resultado.getTecnologoValidador() != null ? resultado.getTecnologoValidador() : "TM. Claudia Morales"))
                    .detalle("Valor de Pánico: " + resultado.getNombreExamen() + " (" + resultado.getValorMedido() + " " + resultado.getUnidadMedida() + ") -> Escalado a C1")
                    .timestamp(LocalDateTime.now())
                    .build());
        }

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
