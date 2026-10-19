package cl.duoc.rednorte.farmacia.repository;

import cl.duoc.rednorte.farmacia.model.InventarioFarmacia;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InventarioFarmaciaRepository extends JpaRepository<InventarioFarmacia, Long> {
    Optional<InventarioFarmacia> findByCodigo(String codigo);
    
    @Query("SELECT i FROM InventarioFarmacia i WHERE LOWER(i.principioActivo) LIKE LOWER(CONCAT('%', :nombre, '%'))")
    List<InventarioFarmacia> findByPrincipioActivoContainingIgnoreCase(String nombre);

    List<InventarioFarmacia> findAllByOrderByPrincipioActivoAsc();
}
