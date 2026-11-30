package logistica.grpc;

import io.github.flbulgarelli.jpa.extras.test.SimplePersistenceTest;
import io.grpc.stub.StreamObserver;
import java.util.ArrayList;
import java.util.List;
import logistica.db.TransaccionPorRequest;
import logistica.domain.Camion;
import logistica.domain.DonacionEncolada;
import logistica.domain.Entrega;
import logistica.domain.EstadoEntrega;
import logistica.domain.Ruta;
import logistica.notificacion.NotificadorEntregas;
import logistica.repository.CamionesRepository;
import logistica.repository.DonacionesRepository;
import logistica.repository.RutasRepository;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentCaptor.forClass;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LogisticaServiceImplTest implements SimplePersistenceTest {

  @Test
  void cadaDonacionTieneSuRecepcionYSoloLaRechazadaPuedeReingresar() {
    var rutas = new RutasRepository();
    var cliente = mock(DonacionesGrpcClient.class);
    when(cliente.cambiarEstadoDonacion(org.mockito.ArgumentMatchers.anyLong(),
        org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.nullable(String.class)))
        .thenReturn(CambiarEstadoResponse.newBuilder().setExito(true).build());
    var servicio = new LogisticaServiceImpl(rutas, new DonacionesRepository(),
        new NotificadorEntregas(cliente), new TransaccionPorRequest(), null);
    var camion = new Camion("MX901AA", 30, 2, 900);
    var parada = new Entrega(List.of(
        new DonacionEncolada(90401L, 6, "unidades", "Escuela", "Escuela"),
        new DonacionEncolada(90402L, 8, "unidades", "Escuela", "Escuela")), "Escuela", "Escuela");
    var ruta = new Ruta(camion, List.of(parada));
    ruta.iniciar();
    withTransaction(() -> {
      new CamionesRepository().agregar(camion);
      rutas.agregar(ruta);
    });

    var confirmacion = ReportarEntregaRequest.newBuilder().setEntregaId(90401L).setExito(true).build();
    @SuppressWarnings("unchecked")
    StreamObserver<ReportarEntregaResponse> respuestas = mock(StreamObserver.class);
    servicio.reportarEntrega(confirmacion, respuestas);
    servicio.reportarEntrega(confirmacion, respuestas);
    withTransaction(() -> assertEquals(EstadoEntrega.EN_TRASLADO,
        rutas.buscarEntregaPorId(parada.getId()).orElseThrow().getEstado()));
    servicio.reportarEntrega(ReportarEntregaRequest.newBuilder().setEntregaId(90402L)
        .setJustificacion("Faltaron las camperas").build(), respuestas);
    var captor = forClass(ReportarEntregaResponse.class);
    verify(respuestas, times(3)).onNext(captor.capture());
    assertTrue(captor.getAllValues().stream().allMatch(ReportarEntregaResponse::getExito));
    verify(cliente).cambiarEstadoDonacion(org.mockito.ArgumentMatchers.eq(90401L),
        org.mockito.ArgumentMatchers.eq("ENTREGADA"), org.mockito.ArgumentMatchers.contains("MX901AA"));
    verify(cliente).cambiarEstadoDonacion(90402L, "ENTREGA_FALLIDA", "Faltaron las camperas");
    org.mockito.Mockito.verifyNoMoreInteractions(cliente);
    @SuppressWarnings("unchecked")
    StreamObserver<ReingresarEntregaResponse> reingreso = mock(StreamObserver.class);
    servicio.reingresarEntrega(ReingresarEntregaRequest.newBuilder().setIdDonacion(90402L).build(), reingreso);
    withTransaction(() -> {
      Ruta guardada = rutas.buscarPorId(ruta.getId()).orElseThrow();
      assertTrue(guardada.getCamion().estaDisponible());
      Entrega entrega = guardada.getEntregas().get(0);
      assertEquals(EstadoEntrega.PARCIAL, entrega.getEstado());
      assertEquals(List.of(90401L), entrega.getListaDonaciones().stream()
          .map(DonacionEncolada::getDonacionID).toList());
    });
  }

  @Test
  void recibeLaAsignacionPorGrpcYLaDejaPendienteUnaSolaVez() {
    var donaciones = new DonacionesRepository();
    var servicio = new LogisticaServiceImpl(
        new RutasRepository(), donaciones, null, new TransaccionPorRequest(), null);
    var solicitud = TrazarRutaRequest.newBuilder()
        .setIdDonacion("90123")
        .setIdEntidadDestino("Av. Mitre 300")
        .setCantidadBienes(3)
        .setUnidad("unidades")
        .setEntidadNombre("Comedor Sol")
        .build();
    @SuppressWarnings("unchecked")
    StreamObserver<TrazarRutaResponse> respuesta = mock(StreamObserver.class);

    servicio.trazarRuta(solicitud, respuesta);
    servicio.trazarRuta(solicitud, respuesta);

    var respuestas = forClass(TrazarRutaResponse.class);
    verify(respuesta, times(2)).onNext(respuestas.capture());
    assertTrue(respuestas.getAllValues().stream().allMatch(TrazarRutaResponse::getExito));
    withTransaction(() -> {
      var pendientes = donaciones.obtenerTodas().stream()
          .filter(donacion -> donacion.getDonacionID() == 90123L)
          .toList();
      assertEquals(1, pendientes.size());
      var pendiente = pendientes.get(0);
      assertEquals(3, pendiente.getCantidadBienes());
      assertEquals("unidades", pendiente.getUnidad());
      assertEquals("Av. Mitre 300", pendiente.getDestino());
      assertEquals("Comedor Sol", pendiente.getEntidadNombre());
      donaciones.remover(pendientes);
    });
  }

  @Test
  void reingresarLaEntregaNoRecibidaLaDejaPendienteYLaDonacionSePuedeVolverAEncolar() {
    var rutas = new RutasRepository();
    var donaciones = new DonacionesRepository();
    var donacionesGrpc = mock(DonacionesGrpcClient.class);
    when(donacionesGrpc.cambiarEstadoDonacion(90200L, "EN_DEPOSITO", null))
        .thenReturn(CambiarEstadoResponse.newBuilder().setExito(true).build());
    var servicio = new LogisticaServiceImpl(
        rutas, donaciones, new NotificadorEntregas(donacionesGrpc), new TransaccionPorRequest(), null);
    var camion = new Camion("RE900AA", 45.0, 3.2, 12000);
    var entrega = new Entrega(new ArrayList<>(List.of(
        new DonacionEncolada(90200L, 5, "kg", "Av. Mitre 300", "Comedor Sol"))), "Av. Mitre 300", "Comedor Sol");
    var ruta = new Ruta(camion, List.of(entrega));
    ruta.iniciar();
    entrega.marcarNoRecibida();
    withTransaction(() -> {
      new CamionesRepository().agregar(camion);
      rutas.agregar(ruta);
    });
    @SuppressWarnings("unchecked")
    StreamObserver<ReingresarEntregaResponse> respuesta = mock(StreamObserver.class);

    servicio.reingresarEntrega(ReingresarEntregaRequest.newBuilder().setIdDonacion(90200L).build(), respuesta);

    var respuestas = forClass(ReingresarEntregaResponse.class);
    verify(respuesta).onNext(respuestas.capture());
    assertTrue(respuestas.getValue().getExito());
    verify(donacionesGrpc).cambiarEstadoDonacion(90200L, "EN_DEPOSITO", null);
    withTransaction(() -> {
      var reingresada = rutas.buscarEntregaPorId(entrega.getId()).orElseThrow();
      assertEquals(EstadoEntrega.PENDIENTE, reingresada.getEstado());
      assertTrue(reingresada.getListaDonaciones().isEmpty());
    });

    // reasignada a otra entidad, la donación vuelve a la cola de planificación
    var reasignacion = TrazarRutaRequest.newBuilder()
        .setIdDonacion("90200")
        .setIdEntidadDestino("Calle 456")
        .setCantidadBienes(5)
        .setUnidad("kg")
        .setEntidadNombre("Fundacion Esperanza")
        .build();
    @SuppressWarnings("unchecked")
    StreamObserver<TrazarRutaResponse> respuestaTrazar = mock(StreamObserver.class);
    servicio.trazarRuta(reasignacion, respuestaTrazar);

    withTransaction(() -> {
      var pendientes = donaciones.obtenerTodas().stream()
          .filter(donacion -> donacion.getDonacionID() == 90200L)
          .toList();
      assertEquals(1, pendientes.size());
      assertEquals("Calle 456", pendientes.get(0).getDestino());
      donaciones.remover(pendientes);
    });
  }
}
