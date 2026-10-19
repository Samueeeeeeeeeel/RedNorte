package cl.duoc.rednorte.farmacia.repository;

import cl.duoc.rednorte.farmacia.model.DispensacionReceta;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DispensacionRecetaRepository extends JpaRepository<DispensacionReceta, Long> {
    List<DispensacionReceta> findAllByOrderByFechaEmisionDesc();
    List<DispensacionReceta> findByEstadoOrderByFechaEmisionDesc(String estado);
    Optional<DispensacionReceta> findByIdListaEspera(Long idListaEspera);
    List<DispensacionReceta> findByRutPacienteOrderByFechaEmisionDesc(String rutPaciente);
}
