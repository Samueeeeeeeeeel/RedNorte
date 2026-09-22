package cl.duoc.rednorte.triage.repository;

import cl.duoc.rednorte.triage.model.ListaEspera;
import cl.duoc.rednorte.paciente.model.Paciente;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ListaEsperaRepository extends JpaRepository<ListaEspera, Long> {

    List<ListaEspera> findByEstado(String estado);

    List<ListaEspera> findByEstadoIn(List<String> estados);

    // Activos para ADMISION: todos los estados no terminados
    @Query("SELECT l FROM ListaEspera l WHERE l.estado IN ('PENDIENTE', 'EN_EVALUACION', 'EN_ATENCION') ORDER BY " +
           "CASE WHEN l.nivelUrgencia = 'ALTA' THEN 1 WHEN l.nivelUrgencia = 'MEDIA' THEN 2 ELSE 3 END ASC, " +
           "l.fechaIngreso ASC")
    List<ListaEspera> findActivosOrdenadosPorPrioridad();

    // Para Enfermera: ve los recien ingresados por Admision (PENDIENTE)
    @Query("SELECT l FROM ListaEspera l WHERE l.estado = 'PENDIENTE' ORDER BY " +
           "CASE WHEN l.nivelUrgencia = 'ALTA' THEN 1 WHEN l.nivelUrgencia = 'MEDIA' THEN 2 ELSE 3 END ASC, " +
           "l.fechaIngreso ASC")
    List<ListaEspera> findPendientesParaEnfermera();

    // Para Medico: ve los derivados por enfermera (EN_EVALUACION) y los que estan en atencion
    @Query("SELECT l FROM ListaEspera l WHERE l.estado IN ('EN_EVALUACION', 'EN_ATENCION') ORDER BY " +
           "CASE WHEN l.nivelUrgencia = 'ALTA' THEN 1 WHEN l.nivelUrgencia = 'MEDIA' THEN 2 ELSE 3 END ASC, " +
           "l.fechaIngreso ASC")
    List<ListaEspera> findListaEsperaParaMedico();

    List<ListaEspera> findAllByOrderByFechaIngresoDesc();

    List<ListaEspera> findByPaciente_Usuario_RutOrderByFechaIngresoDesc(String rut);

    long countByEstado(String estado);

    long countByNivelUrgenciaAndEstadoIn(String nivelUrgencia, List<String> estados);

    void deleteByPaciente(Paciente paciente);
}
