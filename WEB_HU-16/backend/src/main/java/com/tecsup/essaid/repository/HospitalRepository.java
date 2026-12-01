package com.tecsup.essaid.repository;

import com.tecsup.essaid.model.Hospital;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface HospitalRepository extends JpaRepository<Hospital, Long> {

    List<Hospital> findByActivoTrueOrderByNombreAsc();

    /**
     * HU-10: filtra por ubicacion. Cada parametro es opcional (si llega vacio, no filtra).
     * Ejemplo: distrito "Santa Anita" + ciudad "Lima".
     */
    @Query("""
            SELECT h FROM Hospital h
            WHERE h.activo = true
              AND (:distrito = '' OR LOWER(h.distrito) LIKE LOWER(CONCAT('%', :distrito, '%')))
              AND (:ciudad = '' OR LOWER(h.ciudad) LIKE LOWER(CONCAT('%', :ciudad, '%')))
              AND (:texto = '' OR LOWER(h.nombre) LIKE LOWER(CONCAT('%', :texto, '%'))
                               OR LOWER(h.direccion) LIKE LOWER(CONCAT('%', :texto, '%')))
            ORDER BY h.nombre ASC
            """)
    List<Hospital> buscarPorUbicacion(@Param("distrito") String distrito,
                                      @Param("ciudad") String ciudad,
                                      @Param("texto") String texto);

    @Query("SELECT DISTINCT h.distrito FROM Hospital h WHERE h.activo = true ORDER BY h.distrito")
    List<String> distritos();
}
