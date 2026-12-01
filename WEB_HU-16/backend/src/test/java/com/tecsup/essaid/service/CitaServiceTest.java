package com.tecsup.essaid.service;

import com.tecsup.essaid.dto.CitaRequest;
import com.tecsup.essaid.exception.RecursoNoEncontradoException;
import com.tecsup.essaid.exception.ReglaNegocioException;
import com.tecsup.essaid.model.*;
import com.tecsup.essaid.repository.CitaRepository;
import com.tecsup.essaid.repository.HorarioRepository;
import com.tecsup.essaid.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Pruebas unitarias con Mockito (sin base de datos) de las reglas de negocio de citas. */
class CitaServiceTest {

    @Mock
    private CitaRepository citaRepository;
    @Mock
    private HorarioRepository horarioRepository;
    @Mock
    private UsuarioRepository usuarioRepository;

    @InjectMocks
    private CitaService citaService;

    private Usuario paciente;

    @BeforeEach
    void setup() {
        MockitoAnnotations.openMocks(this);
        paciente = new Usuario();
        paciente.setId(1L);
        when(usuarioRepository.findById(1L)).thenReturn(Optional.of(paciente));
    }

    private Horario horario(boolean disponible, LocalDate fecha) {
        Hospital hospital = new Hospital("Hospital Test", "Av. Test 1", "Santa Anita", "Lima", null);
        Servicio servicio = new Servicio("Cardiología", null);
        hospital.agregarServicio(servicio);
        Usuario medico = new Usuario();
        medico.setNombres("Carlos");
        medico.setApellidos("Ramirez");
        Horario h = new Horario(servicio, medico, fecha, LocalTime.of(9, 0), LocalTime.of(9, 30));
        h.setDisponible(disponible);
        return h;
    }

    @Test
    void solicitar_horarioOcupado_lanzaReglaNegocio() {
        when(horarioRepository.findById(5L)).thenReturn(Optional.of(horario(false, LocalDate.now().plusDays(2))));

        ReglaNegocioException ex = assertThrows(ReglaNegocioException.class,
                () -> citaService.solicitar(1L, new CitaRequest(5L, null)));

        assertTrue(ex.getMessage().contains("reservado"));
        verify(citaRepository, never()).save(any());
    }

    @Test
    void solicitar_horarioPasado_lanzaReglaNegocio() {
        when(horarioRepository.findById(5L)).thenReturn(Optional.of(horario(true, LocalDate.now().minusDays(1))));

        assertThrows(ReglaNegocioException.class,
                () -> citaService.solicitar(1L, new CitaRequest(5L, null)));
    }

    @Test
    void solicitar_horarioLibre_loOcupaYGuardaLaCita() {
        Horario h = horario(true, LocalDate.now().plusDays(3));
        when(horarioRepository.findById(5L)).thenReturn(Optional.of(h));
        when(citaRepository.save(any(Cita.class))).thenAnswer(inv -> inv.getArgument(0));

        var respuesta = citaService.solicitar(1L, new CitaRequest(5L, "Control"));

        assertFalse(h.isDisponible());
        assertEquals("PROGRAMADA", respuesta.estado());
        assertEquals("Cardiología", respuesta.servicio());
        verify(citaRepository, times(1)).save(any(Cita.class));
    }

    @Test
    void cancelar_citaDeOtroPaciente_lanzaNoEncontrado() {
        Usuario otro = new Usuario();
        otro.setId(99L);
        Cita cita = new Cita();
        cita.setPaciente(otro);
        cita.setHorario(horario(false, LocalDate.now().plusDays(1)));
        when(citaRepository.findById(10L)).thenReturn(Optional.of(cita));

        assertThrows(RecursoNoEncontradoException.class, () -> citaService.cancelar(1L, 10L));
    }

    @Test
    void cancelar_citaPropia_liberaElHorario() {
        Horario h = horario(false, LocalDate.now().plusDays(1));
        Cita cita = new Cita();
        cita.setPaciente(paciente);
        cita.setHorario(h);
        when(citaRepository.findById(10L)).thenReturn(Optional.of(cita));
        when(citaRepository.save(cita)).thenReturn(cita);

        var respuesta = citaService.cancelar(1L, 10L);

        assertEquals("CANCELADA", respuesta.estado());
        assertTrue(h.isDisponible());
    }
}
