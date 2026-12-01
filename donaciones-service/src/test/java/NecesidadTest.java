import donaciones.domain.Bien;
import donaciones.domain.EstadoBien;
import donaciones.domain.Necesidad;
import donaciones.domain.Periodo;
import donaciones.domain.Subcategoria;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class NecesidadTest {

    @Test
    void nuevaNecesidadNoEstaSatisfecha() {
        Necesidad necesidad = new Necesidad(
                "necesitan fideos",
                false,
                null,
                null,
                Map.of(Subcategoria.FIDEOS, 20)
        );
        assertFalse(necesidad.estaSatisfecha());
    }

    @Test
    void necesidadEstaSatisfechaCuandoSeSuplenTodasLasCantidades() {
        Necesidad necesidad = new Necesidad(
                "necesitan fideos",
                false,
                null,
                null,
                Map.of(Subcategoria.FIDEOS, 20)
        );
        necesidad.registrarSuplido(new Bien(Subcategoria.FIDEOS, 20, "kg", null, null, null, null));
        assertTrue(necesidad.estaSatisfecha());
    }

    @Test
    void registrarSuplidoParcialNoSatisfaceLaNecesidad() {
        Necesidad necesidad = new Necesidad(
                "necesitan fideos",
                false,
                null,
                null,
                Map.of(Subcategoria.FIDEOS, 20)
        );
        necesidad.registrarSuplido(new Bien(Subcategoria.FIDEOS, 10, "kg", null, null, null, null));
        assertFalse(necesidad.estaSatisfecha());
    }

    @Test
    void registrarSuplidoNoExcedeLaCantidadRequerida() {
        Necesidad necesidad = new Necesidad(
                "necesitan fideos",
                false,
                null,
                null,
                Map.of(Subcategoria.FIDEOS, 10)
        );
        necesidad.registrarSuplido(new Bien(Subcategoria.FIDEOS, 50, "kg", null, null, null, null));
        assertTrue(necesidad.estaSatisfecha());
    }

    @Test
    void registrarSuplidoConCantidadCeroNoModificaElEstado() {
        Necesidad necesidad = new Necesidad(
                "necesitan fideos",
                false,
                null,
                null,
                Map.of(Subcategoria.FIDEOS, 10)
        );
        necesidad.registrarSuplido(new Bien(Subcategoria.FIDEOS, 0, "kg", null, null, null, null));
        assertFalse(necesidad.estaSatisfecha());
    }

    @Test
    void necesidadConMultiplesSubcategoriasRequiereTodas() {
        Necesidad necesidad = new Necesidad(
                "necesitan varias cosas",
                false,
                null,
                null,
                Map.of(Subcategoria.FIDEOS, 10, Subcategoria.BANCOS, 3)
        );
        necesidad.registrarSuplido(new Bien(Subcategoria.FIDEOS, 10, "kg", null, null, null, null));
        assertFalse(necesidad.estaSatisfecha());

        necesidad.registrarSuplido(new Bien(Subcategoria.BANCOS, 3, "unidad", null, null, EstadoBien.USADO, null));
        assertTrue(necesidad.estaSatisfecha());
    }

    // --- Renovación ---

    @Test
    void sinRenovacionNoSeRenueva() {
        Necesidad necesidad = new Necesidad("desc", false, null, null, Map.of(Subcategoria.FIDEOS, 1));
        assertFalse(necesidad.seRenueva());
    }

    @Test
    void sinRenovacionNuncaEstaVencida() {
        Necesidad necesidad = new Necesidad("desc", false, null, null, Map.of(Subcategoria.FIDEOS, 1));
        assertFalse(necesidad.estaVencida());
    }

    @Test
    void necesidadConPeriodoSeRenueva() {
        Necesidad necesidad = new Necesidad("desc", true, LocalDate.now(), Periodo.SEMANAL, Map.of(Subcategoria.FIDEOS, 1));
        assertTrue(necesidad.seRenueva());
    }

    @Test
    void necesidadRenovableNoEstaVencidaSiFechaFinEsFutura() {
        Necesidad necesidad = new Necesidad("desc", true, LocalDate.now(), Periodo.SEMANAL, Map.of(Subcategoria.FIDEOS, 1));
        assertFalse(necesidad.estaVencida());
        assertEquals(LocalDate.now().plusDays(7), necesidad.getFechaFin());
    }

    @Test
    void necesidadRenovableEstaVencidaSiFechaFinEsPasada() {
        Necesidad necesidad = new Necesidad("desc", true, LocalDate.now().minusDays(10), Periodo.SEMANAL, Map.of(Subcategoria.FIDEOS, 1));
        assertTrue(necesidad.estaVencida());
    }

    @Test
    void alComenzarOtraSemanaElProgresoVuelveACeroYLasRecepcionesSeAcumulanDeNuevo() {
        LocalDate hoy = LocalDate.now();
        Necesidad necesidad = new Necesidad("Fideos", true, hoy.minusWeeks(3),
                Periodo.SEMANAL, Map.of(Subcategoria.FIDEOS, 10));
        Bien fideos = new Bien(Subcategoria.FIDEOS, 10, "kg", null, null, null, null);
        necesidad.registrarSuplido(fideos, hoy.minusWeeks(3));

        assertEquals(0, necesidad.getCantidadesSuplidas().get(Subcategoria.FIDEOS));
        assertFalse(necesidad.estaSatisfecha());
        assertTrue(necesidad.seSatisfaceCon(fideos));

        necesidad.registrarSuplido(fideos.conCantidad(4), hoy);
        necesidad.registrarSuplido(fideos.conCantidad(3), hoy);
        assertEquals(7, necesidad.getCantidadesSuplidas().get(Subcategoria.FIDEOS));
        assertEquals(hoy.plusWeeks(1), necesidad.getFechaFin());
    }

    @Test
    void unPeriodoMensualIniciadoEl31VuelveAl31DespuesDeFebrero() {
        Necesidad necesidad = new Necesidad("Fideos", true, LocalDate.of(2024, 1, 31),
                Periodo.MENSUAL, Map.of(Subcategoria.FIDEOS, 10));
        Bien fideos = new Bien(Subcategoria.FIDEOS, 3, "kg", null, null, null, null);
        necesidad.registrarSuplido(fideos, LocalDate.of(2024, 2, 29));
        assertEquals(LocalDate.of(2024, 3, 31), necesidad.getFechaFin());
        necesidad.registrarSuplido(fideos, LocalDate.of(2024, 3, 31));
        assertEquals(LocalDate.of(2024, 4, 30), necesidad.getFechaFin());
    }

    @Test
    void necesidadRenovableRequiereFechaInicioYPeriodo() {
        assertThrows(IllegalArgumentException.class,
                () -> new Necesidad("desc", true, null, Periodo.SEMANAL, Map.of(Subcategoria.FIDEOS, 1)));
        assertThrows(IllegalArgumentException.class,
                () -> new Necesidad("desc", true, LocalDate.now(), null, Map.of(Subcategoria.FIDEOS, 1)));
    }
}
