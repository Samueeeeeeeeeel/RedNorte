package cl.duoc.rednorte.auditoria.repository;

import cl.duoc.rednorte.auditoria.model.AuditoriaClinica;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AuditoriaClinicaRepository extends JpaRepository<AuditoriaClinica, Long> {
    List<AuditoriaClinica> findTop100ByOrderByFechaRegistroDesc();
    List<AuditoriaClinica> findByModuloOrderByFechaRegistroDesc(String modulo);
    List<AuditoriaClinica> findByRutAfectadoOrderByFechaRegistroDesc(String rutAfectado);
}
