import donaciones.controller.EntidadesBeneficiariasController;
import donaciones.domain.EntidadBeneficiaria;
import donaciones.domain.Necesidad;
import donaciones.domain.Periodo;
import donaciones.domain.Subcategoria;
import donaciones.dto.EntidadBeneficiariaDTO;
import donaciones.dto.EntidadBeneficiariaPatchDTO;
import donaciones.dto.NecesidadDTO;
import donaciones.repository.EntidadBeneficiariaRepository;
import io.github.flbulgarelli.jpa.extras.test.SimplePersistenceTest;
import io.javalin.http.Context;
import io.javalin.http.HttpStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EntidadesBeneficiariasControllerTest implements SimplePersistenceTest {

    private EntidadBeneficiariaRepository entidadesRepository;
    private EntidadesBeneficiariasController controller;
    private Context ctx;

    @BeforeEach
    void setUp() {
        entidadesRepository = new EntidadBeneficiariaRepository();
        controller = new EntidadesBeneficiariasController(entidadesRepository);
        ctx = mock(Context.class, RETURNS_DEEP_STUBS);
    }

    @Test
    void postCreaLaEntidadBeneficiaria() {
        when(ctx.bodyAsClass(EntidadBeneficiariaDTO.class)).thenReturn(new EntidadBeneficiariaDTO(
                "Escuela rural N°10", "Ruta 5 km 120", "1144445555", List.of("direccion@escuela10.edu.ar")));

        controller.postEntidadBeneficiaria(ctx);

        assertEquals(1, entidadesRepository.obtenerTodas().size());
        assertEquals("Escuela rural N°10", entidadesRepository.obtenerTodas().get(0).getRazonSocial());
        verify(ctx).status(HttpStatus.CREATED);
    }

    @Test
    void putActualizaLosDatosDeLaEntidad() {
        EntidadBeneficiaria entidad = guardarEscuela();
        when(ctx.pathParam("id")).thenReturn(entidad.getId().toString());
        when(ctx.bodyAsClass(EntidadBeneficiariaDTO.class)).thenReturn(new EntidadBeneficiariaDTO(
                "Escuela rural N°10", "Ruta 5 km 130", "1166667777", List.of("direccion@escuela10.edu.ar")));

        controller.putEntidadBeneficiaria(ctx);

        assertEquals("Ruta 5 km 130", entidad.getDireccion());
        assertEquals("1166667777", entidad.getTelefono());
    }

    @Test
    void patchCambiaSoloLosDatosQueLlegan() {
        EntidadBeneficiaria entidad = guardarEscuela();
        when(ctx.pathParam("id")).thenReturn(entidad.getId().toString());
        when(ctx.bodyAsClass(EntidadBeneficiariaPatchDTO.class))
                .thenReturn(new EntidadBeneficiariaPatchDTO(null, null, "1166667777", null));

        controller.patchEntidadBeneficiaria(ctx);

        assertEquals("1166667777", entidad.getTelefono());
        assertEquals("Ruta 5 km 120", entidad.getDireccion());
    }

    @Test
    void putDeUnaEntidadInexistenteDevuelveNotFound() {
        when(ctx.pathParam("id")).thenReturn("404");
        when(ctx.bodyAsClass(EntidadBeneficiariaDTO.class)).thenReturn(new EntidadBeneficiariaDTO(
                "Escuela rural N°10", "Ruta 5 km 130", "1166667777", List.of()));

        controller.putEntidadBeneficiaria(ctx);

        verify(ctx).status(HttpStatus.NOT_FOUND);
    }

    @Test
    void deleteEliminaLaEntidad() {
        EntidadBeneficiaria entidad = guardarEscuela();
        when(ctx.pathParam("id")).thenReturn(entidad.getId().toString());

        controller.deleteEntidadBeneficiaria(ctx);

        assertTrue(entidadesRepository.obtenerTodas().isEmpty());
    }

    @Test
    void postNecesidadRegistraUnaNecesidadRecurrente() {
        EntidadBeneficiaria entidad = guardarEscuela();
        when(ctx.pathParam("id")).thenReturn(entidad.getId().toString());
        when(ctx.bodyAsClass(NecesidadDTO.class)).thenReturn(new NecesidadDTO(
                "Fideos para el comedor", true, Map.of("FIDEOS", 100), "2026-12-01", "SEMANAL"));

        controller.postNecesidades(ctx);

        assertEquals(1, entidad.getNecesidades().size());
        Necesidad necesidad = entidad.getNecesidades().get(0);
        assertEquals(Periodo.SEMANAL, necesidad.getPeriodo());
        assertEquals(LocalDate.of(2026, 12, 1), necesidad.getFechaInicio());
        assertEquals(100, necesidad.getCantidadesRequeridas().get(Subcategoria.FIDEOS));
        verify(ctx).status(HttpStatus.CREATED);
    }

    @Test
    void postNecesidadRecurrenteSinPeriodoDevuelveBadRequest() {
        EntidadBeneficiaria entidad = guardarEscuela();
        when(ctx.pathParam("id")).thenReturn(entidad.getId().toString());
        when(ctx.bodyAsClass(NecesidadDTO.class)).thenReturn(new NecesidadDTO(
                "Fideos para el comedor", true, Map.of("FIDEOS", 100), "2026-12-01", null));

        controller.postNecesidades(ctx);

        assertTrue(entidad.getNecesidades().isEmpty());
        verify(ctx).status(HttpStatus.BAD_REQUEST);
    }

    @Test
    void putNecesidadActualizaLaNecesidad() {
        EntidadBeneficiaria entidad = guardarEscuelaConNecesidad();
        Long idNecesidad = entidad.getNecesidades().get(0).getId();
        when(ctx.pathParam("id")).thenReturn(entidad.getId().toString());
        when(ctx.pathParam("idNecesidad")).thenReturn(idNecesidad.toString());
        when(ctx.bodyAsClass(NecesidadDTO.class)).thenReturn(new NecesidadDTO(
                "Bancos y sillas tras la inundación", false, Map.of("BANCOS", 40, "SILLAS", 40), null, null));

        controller.putNecesidad(ctx);

        assertEquals(1, entidad.getNecesidades().size());
        assertEquals(40, entidad.getNecesidades().get(0).getCantidadesRequeridas().get(Subcategoria.BANCOS));
    }

    @Test
    void deleteNecesidadEliminaLaNecesidad() {
        EntidadBeneficiaria entidad = guardarEscuelaConNecesidad();
        Long idNecesidad = entidad.getNecesidades().get(0).getId();
        when(ctx.pathParam("id")).thenReturn(entidad.getId().toString());
        when(ctx.pathParam("idNecesidad")).thenReturn(idNecesidad.toString());

        controller.deleteNecesidad(ctx);

        assertTrue(entidad.getNecesidades().isEmpty());
    }

    private EntidadBeneficiaria guardarEscuela() {
        EntidadBeneficiaria entidad = new EntidadBeneficiaria(
                "Escuela rural N°10", "Ruta 5 km 120", "1144445555", List.of("direccion@escuela10.edu.ar"));
        entidadesRepository.guardar(entidad);
        return entidad;
    }

    // Ejemplo del enunciado: tras una inundación necesita 30 bancos y 30 sillas
    private EntidadBeneficiaria guardarEscuelaConNecesidad() {
        EntidadBeneficiaria entidad = new EntidadBeneficiaria(
                "Escuela rural N°10", "Ruta 5 km 120", "1144445555", List.of("direccion@escuela10.edu.ar"));
        entidad.registrarNecesidad(new Necesidad("Bancos y sillas tras la inundación", false, null, null,
                Map.of(Subcategoria.BANCOS, 30, Subcategoria.SILLAS, 30)));
        entidadesRepository.guardar(entidad);
        return entidad;
    }
}
