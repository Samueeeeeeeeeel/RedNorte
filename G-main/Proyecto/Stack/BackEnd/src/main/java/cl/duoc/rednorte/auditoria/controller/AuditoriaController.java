package cl.duoc.rednorte.auditoria.controller;

import cl.duoc.rednorte.auditoria.model.AuditoriaClinica;
import cl.duoc.rednorte.auditoria.repository.AuditoriaClinicaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/auditoria")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class AuditoriaController {

    private final AuditoriaClinicaRepository auditoriaRepository;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_MEDICO', 'ROLE_ENFERMERA', 'ADMIN', 'MEDICO', 'ENFERMERA', 'Administrador', 'Médico', 'Enfermera')")
    public ResponseEntity<List<AuditoriaClinica>> listarUltimosEventos(@RequestParam(required = false) String modulo) {
        if (modulo != null && !modulo.isBlank()) {
            return ResponseEntity.ok(auditoriaRepository.findByModuloOrderByFechaRegistroDesc(modulo.toUpperCase().trim()));
        }
        return ResponseEntity.ok(auditoriaRepository.findTop100ByOrderByFechaRegistroDesc());
    }
}
