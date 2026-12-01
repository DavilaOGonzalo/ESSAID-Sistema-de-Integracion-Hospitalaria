package com.tecsup.essaid.service;

import com.tecsup.essaid.dto.HospitalResponse;
import com.tecsup.essaid.repository.HospitalRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** EP-03: consulta de hospitales y servicios. */
@Service
public class HospitalService {

    private final HospitalRepository hospitalRepository;

    public HospitalService(HospitalRepository hospitalRepository) {
        this.hospitalRepository = hospitalRepository;
    }

    /** HU-09 / CA-09: hospitales registrados (solo los activos). */
    @Transactional(readOnly = true)
    public List<HospitalResponse> listar() {
        return hospitalRepository.findByActivoTrueOrderByNombreAsc()
                .stream()
                .map(HospitalResponse::de)
                .toList();
    }

    /** HU-10 / CA-10: busqueda filtrada por ubicacion (distrito, ciudad y/o texto). */
    @Transactional(readOnly = true)
    public List<HospitalResponse> buscar(String distrito, String ciudad, String texto) {
        return hospitalRepository.buscarPorUbicacion(normalizar(distrito), normalizar(ciudad), normalizar(texto))
                .stream()
                .map(HospitalResponse::de)
                .toList();
    }

    /** Lista de distritos para llenar el combo del buscador. */
    @Transactional(readOnly = true)
    public List<String> distritos() {
        return hospitalRepository.distritos();
    }

    private String normalizar(String valor) {
        return valor == null ? "" : valor.trim();
    }
}
