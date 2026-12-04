package logistica.domain;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class EntregaTest {

  private Entrega entrega;

  @BeforeEach
  void setUp() {
    entrega = new Entrega(new ArrayList<>(), "Calle 123", "Comedor Sol");
  }

  @Test
  void reingresarAntesDeResolverLaOtraDonacionConservaElResultadoParcial() {
    entrega = new Entrega(List.of(
        new DonacionEncolada(1L, 1, "kg", "Escuela", "Escuela"),
        new DonacionEncolada(2L, 2, "kg", "Escuela", "Escuela")), "Escuela", "Escuela");
    entrega.iniciarTraslado();
    entrega.resolverDonacion(1L, false);
    entrega.retirarRechazada(1L);
    assertEquals(EstadoEntrega.EN_TRASLADO, entrega.getEstado());
    entrega.resolverDonacion(2L, true);
    assertEquals(EstadoEntrega.PARCIAL, entrega.getEstado());
    assertThrows(IllegalStateException.class, () -> entrega.retirarRechazada(2L));
    assertThrows(IllegalStateException.class, () -> entrega.resolverDonacion(2L, false));
  }

  @Test
  void arrancaEnEstadoPendiente() {
    assertEquals(EstadoEntrega.PENDIENTE, entrega.getEstado());
  }

  @Test
  void iniciarTrasladoPasaDePendienteAEnTraslado() {
    entrega.iniciarTraslado();
    assertEquals(EstadoEntrega.EN_TRASLADO, entrega.getEstado());
  }

  @Test
  void noSePuedeIniciarTrasladoDeNuevoSiYaEstaEnTraslado() {
    entrega.iniciarTraslado();
    assertThrows(IllegalStateException.class, () -> entrega.iniciarTraslado());
  }

  @Test
  void marcarEntregadaPasaDeEnTrasladoAEntregada() {
    entrega.iniciarTraslado();
    entrega.marcarEntregada();
    assertEquals(EstadoEntrega.ENTREGADA, entrega.getEstado());
  }

  @Test
  void noSePuedeMarcarEntregadaSiTodaviaEstaPendiente() {
    assertThrows(IllegalStateException.class, () -> entrega.marcarEntregada());
  }

  @Test
  void marcarNoRecibidaPasaDeEnTrasladoANoRecibida() {
    entrega.iniciarTraslado();
    entrega.marcarNoRecibida();
    assertEquals(EstadoEntrega.NO_RECIBIDA, entrega.getEstado());
  }

  @Test
  void reingresarADepositoPasaDeNoRecibidaAPendiente() {
    entrega.iniciarTraslado();
    entrega.marcarNoRecibida();
    entrega.reingresarADeposito();
    assertEquals(EstadoEntrega.PENDIENTE, entrega.getEstado());
  }

  @Test
  void noSePuedeReingresarADepositoSiNoEstaNoRecibida() {
    assertThrows(IllegalStateException.class, () -> entrega.reingresarADeposito());
  }
}
