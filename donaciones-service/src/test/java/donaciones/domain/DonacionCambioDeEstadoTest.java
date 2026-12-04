package donaciones.domain;

import donaciones.domain.donante.Persona;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

public class DonacionCambioDeEstadoTest {

    private EntidadBeneficiaria entidad;
    private Donacion donacion;

    @BeforeEach
    void setUp() {
        entidad = mock(EntidadBeneficiaria.class);
        donacion = new Donacion(mock(Persona.class), mock(Bien.class));
        donacion.setId(7L);
    }

    @Test
    void alCrearseQuedaEnDepositoYConUnRegistroInicialEnElHistorial() {
        assertEquals(EstadoDonacion.EN_DEPOSITO, donacion.getEstado());
        assertEquals(1, donacion.getHistorialEstados().size());
        assertNull(donacion.getHistorialEstados().get(0).estadoAnterior());
        assertEquals(EstadoDonacion.EN_DEPOSITO, donacion.getHistorialEstados().get(0).estadoNuevo());
    }

    @Test
    void asignarAPasaAAsignadaYGuardaLaEntidad() {
        donacion.asignarA(entidad);

        assertEquals(EstadoDonacion.ASIGNADA, donacion.getEstado());
        assertEquals(entidad, donacion.getEntidadBeneficiaria());
    }

    @Test
    void iniciarTrasladoPasaAEnTraslado() {
        donacion.asignarA(entidad);

        donacion.cambiarEstado(EstadoDonacion.EN_TRASLADO, null);

        assertEquals(EstadoDonacion.EN_TRASLADO, donacion.getEstado());
    }

    @Test
    void cambiarEstadoAEntregadaPasaAEntregada() {
        donacion.asignarA(entidad);

        donacion.cambiarEstado(EstadoDonacion.ENTREGADA, null);

        assertEquals(EstadoDonacion.ENTREGADA, donacion.getEstado());
    }

    @Test
    void cambiarEstadoAEntregaFallidaDejaElMotivoComoJustificacionEnElHistorial() {
        donacion.asignarA(entidad);

        donacion.cambiarEstado(EstadoDonacion.ENTREGA_FALLIDA, "Tocamos timbre pero nadie respondió");

        assertEquals(EstadoDonacion.ENTREGA_FALLIDA, donacion.getEstado());

        RegistroCambioEstado ultimo = donacion.getHistorialEstados().get(2);
        assertEquals(EstadoDonacion.ASIGNADA, ultimo.estadoAnterior());
        assertEquals(EstadoDonacion.ENTREGA_FALLIDA, ultimo.estadoNuevo());
        assertEquals("Tocamos timbre pero nadie respondió", ultimo.justificacion());
    }

    @Test
    void cadaCambioDeEstadoDejaSuRegistroEnElHistorial() {
        donacion.asignarA(entidad);
        donacion.cambiarEstado(EstadoDonacion.EN_TRASLADO, null);
        donacion.cambiarEstado(EstadoDonacion.ENTREGADA, null);

        assertEquals(4, donacion.getHistorialEstados().size());
        assertEquals(EstadoDonacion.ASIGNADA, donacion.getHistorialEstados().get(1).estadoNuevo());
        assertEquals(EstadoDonacion.EN_TRASLADO, donacion.getHistorialEstados().get(2).estadoNuevo());
        assertEquals(EstadoDonacion.ENTREGADA, donacion.getHistorialEstados().get(3).estadoNuevo());
    }

    @Test
    void laEntregaFallidaReingresadaVuelveAEnDepositoYSePuedeReasignarAOtraEntidad() {
        EntidadBeneficiaria otra = mock(EntidadBeneficiaria.class);
        donacion.asignarA(entidad);
        donacion.cambiarEstado(EstadoDonacion.ENTREGA_FALLIDA, "Tocamos timbre pero nadie respondió");

        donacion.cambiarEstado(EstadoDonacion.EN_DEPOSITO, null);

        assertEquals(EstadoDonacion.EN_DEPOSITO, donacion.getEstado());
        // la entidad que no la recibió la sigue viendo hasta que se reasigne
        assertEquals(entidad, donacion.getEntidadBeneficiaria());
        RegistroCambioEstado reingreso = donacion.getHistorialEstados().get(3);
        assertEquals(EstadoDonacion.ENTREGA_FALLIDA, reingreso.estadoAnterior());
        assertEquals(EstadoDonacion.EN_DEPOSITO, reingreso.estadoNuevo());

        donacion.asignarA(otra);

        assertEquals(EstadoDonacion.ASIGNADA, donacion.getEstado());
        assertEquals(otra, donacion.getEntidadBeneficiaria());
        assertEquals(5, donacion.getHistorialEstados().size());
    }
}
