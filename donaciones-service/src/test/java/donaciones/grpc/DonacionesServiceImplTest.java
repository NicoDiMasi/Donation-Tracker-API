package donaciones.grpc;

import donaciones.controller.Notificador;
import donaciones.domain.Bien;
import donaciones.domain.Donacion;
import donaciones.domain.EntidadBeneficiaria;
import donaciones.domain.EstadoDonacion;
import donaciones.domain.PersonaAdministradora;
import donaciones.domain.Subcategoria;
import donaciones.domain.donante.PersonaHumana;
import donaciones.domain.donante.RepositorioPersonas;
import donaciones.domain.notificacion.ContactoPorEmail;
import donaciones.domain.notificacion.ContactoPorSMS;
import donaciones.repository.DonacionRepository;
import donaciones.repository.EntidadBeneficiariaRepository;
import donaciones.repository.PersonasAdministradorasRepository;
import io.github.flbulgarelli.jpa.extras.test.SimplePersistenceTest;
import io.grpc.stub.StreamObserver;
import java.util.List;
import logistica.grpc.CambiarEstadoRequest;
import logistica.grpc.CambiarEstadoResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class DonacionesServiceImplTest implements SimplePersistenceTest {

  private final DonacionRepository donaciones = new DonacionRepository();
  private final Notificador notificador = mock(Notificador.class);
  private final DonacionesServiceImpl servicio =
      new DonacionesServiceImpl(donaciones, notificador, new PersonasAdministradorasRepository());
  private Donacion donacion;

  @BeforeEach
  void guardarDonacionAsignada() {
    var contacto = new ContactoPorSMS("111");
    var donante = new PersonaHumana(
        "Ana", "Perez", 35, null, "30123456", null, "Calle 123", List.of(contacto), contacto, null);
    var entidad = new EntidadBeneficiaria("Comedor Sol", "Av. Mitre 300", "123", List.of());
    donacion = new Donacion(donante, new Bien(Subcategoria.FIDEOS, 5, "kg", "Fideos", null, null, null));
    donacion.asignarA(entidad);
    withTransaction(() -> {
      new RepositorioPersonas().agregar(donante);
      new EntidadBeneficiariaRepository().guardar(entidad);
      donaciones.guardar(donacion);
    });
  }

  @Test
  void enTrasladoCambiaElEstadoYAvisaElInicioDelTraslado() {
    assertTrue(cambiarEstado(donacion.getId(), "EN_TRASLADO", "").getExito());

    assertEquals(EstadoDonacion.EN_TRASLADO, donacionGuardada().getEstado());
    verify(notificador).inicioDeTraslado(donacion);
  }

  @Test
  void entregadaCambiaElEstadoYAvisaConElComprobante() {
    assertTrue(cambiarEstado(donacion.getId(), "ENTREGADA", "28/11/2026 10:30, camión AB123CD").getExito());

    assertEquals(EstadoDonacion.ENTREGADA, donacionGuardada().getEstado());
    verify(notificador).entregaConfirmada(donacion, "28/11/2026 10:30, camión AB123CD");
  }

  @Test
  void entregaFallidaGuardaElMotivoYAvisaTambienALasAdministradoras() {
    var correo = new ContactoPorEmail("admin@donatrack.org");
    var administradora = new PersonaAdministradora("Admin", List.of(correo), correo);
    withTransaction(() -> new PersonasAdministradorasRepository().guardar(administradora));

    assertTrue(cambiarEstado(donacion.getId(), "ENTREGA_FALLIDA", "Tocamos timbre pero nadie respondió").getExito());

    var guardada = donacionGuardada();
    assertEquals(EstadoDonacion.ENTREGA_FALLIDA, guardada.getEstado());
    assertEquals("Tocamos timbre pero nadie respondió", guardada.getHistorialEstados().get(2).justificacion());
    verify(notificador).entregaFallida(donacion, "Tocamos timbre pero nadie respondió", List.of(administradora));
  }

  @Test
  void elReingresoVuelveLaDonacionAlDeposito() {
    cambiarEstado(donacion.getId(), "ENTREGA_FALLIDA", "Nadie respondió");

    assertTrue(cambiarEstado(donacion.getId(), "EN_DEPOSITO", "").getExito());

    assertEquals(EstadoDonacion.EN_DEPOSITO, donacionGuardada().getEstado());
  }

  @Test
  void unaDonacionInexistenteRespondeSinExito() {
    var respuesta = cambiarEstado(404404L, "EN_TRASLADO", "");

    assertFalse(respuesta.getExito());
    assertEquals("No se encontró la donación con ID: 404404", respuesta.getMensaje());
  }

  @Test
  void unEstadoInvalidoRespondeSinExitoYNoCambiaLaDonacion() {
    assertFalse(cambiarEstado(donacion.getId(), "PERDIDA", "").getExito());

    assertEquals(EstadoDonacion.ASIGNADA, donacionGuardada().getEstado());
  }

  private CambiarEstadoResponse cambiarEstado(long idDonacion, String estado, String detalles) {
    var respuesta = new RespuestaRecibida();
    servicio.cambiarEstadoDonacion(CambiarEstadoRequest.newBuilder()
        .setIdDonacion(idDonacion).setNuevoEstado(estado).setDetallesAdicionales(detalles).build(), respuesta);
    return respuesta.recibida;
  }

  private Donacion donacionGuardada() {
    return donaciones.buscarPorId(donacion.getId()).orElseThrow();
  }

  // gRPC devuelve la respuesta por un StreamObserver: este se la guarda para el test
  private static class RespuestaRecibida implements StreamObserver<CambiarEstadoResponse> {
    private CambiarEstadoResponse recibida;

    public void onNext(CambiarEstadoResponse respuesta) {
      this.recibida = respuesta;
    }

    public void onError(Throwable error) { }

    public void onCompleted() { }
  }
}
