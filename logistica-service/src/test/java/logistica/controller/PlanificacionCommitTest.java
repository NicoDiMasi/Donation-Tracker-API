package logistica.controller;

import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;
import io.javalin.http.Context;
import java.util.List;
import java.util.UUID;
import logistica.db.TransaccionPorRequest;
import logistica.domain.Camion;
import logistica.domain.DonacionEncolada;
import logistica.notificacion.NotificadorEntregas;
import logistica.repository.CamionesRepository;
import logistica.repository.DonacionesRepository;
import logistica.repository.RutasRepository;
import logistica.retrofit_client.PlanificacionCallbackRequest;
import logistica.retrofit_client.PlanificacionCallbackRequest.AsignacionCamion;
import logistica.retrofit_client.PlanificacionCallbackRequest.ParadaPlanificada;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlanificacionCommitTest implements WithSimplePersistenceUnit {
  private final RutasRepository rutas = new RutasRepository();
  private final NotificadorEntregas notificador = mock(NotificadorEntregas.class);
  private final TransaccionPorRequest transaccion = spy(new TransaccionPorRequest());
  private final Context ctx = mock(Context.class, RETURNS_DEEP_STUBS);
  private Camion camion;
  private PlanificadorController controller;

  @BeforeEach
  void prepararCallback() {
    camion = new Camion(UUID.randomUUID().toString(), 10, 2, 1000);
    withTransaction(() -> new CamionesRepository().agregar(camion));
    perThreadEntityManagerAccess().dispose();
    controller = new PlanificadorController(new CamionesRepository(), rutas,
        new DonacionesRepository(), null, notificador);
    var donacion = new DonacionEncolada(camion.getId() + 990000L, 1, "kg", "Escuela", "Escuela");
    var asignacion = new AsignacionCamion(camion.getPatente(),
        List.of(new ParadaPlanificada(List.of(donacion))));
    when(ctx.bodyAsClass(PlanificacionCallbackRequest.class))
        .thenReturn(new PlanificacionCallbackRequest(List.of(asignacion), List.of()));
    transaccion.abrir();
  }

  @AfterEach
  void limpiar() {
    if (perThreadEntityManagerAccess().isAttached()) {
      if (getTransaction().isActive()) transaccion.cerrar(500);
      else perThreadEntityManagerAccess().dispose();
    }
    withTransaction(() -> {
      rutas.obtenerTodas().stream().filter(r -> r.getCamion().getId().equals(camion.getId()))
          .forEach(this::remove);
      remove(find(Camion.class, camion.getId()));
    });
    perThreadEntityManagerAccess().dispose();
  }

  @Test
  void avisaUnaVezQueLaRutaSePuedeLeerDesdeOtraTransaccion() {
    doAnswer(invocacion -> {
      assertFalse(getTransaction().isActive());
      assertEquals(1, rutas.obtenerTodas().stream()
          .filter(r -> r.getCamion().getId().equals(camion.getId())).count());
      perThreadEntityManagerAccess().dispose();
      return null;
    }).when(notificador).avisarDonacionesListas(anyList());
    controller.obtenerRutas(ctx);
    verifyNoInteractions(notificador);

    transaccion.cerrar(201);

    verify(notificador).avisarDonacionesListas(List.of(camion.getId() + 990000L));
  }

  @Test
  void siFallaElCommitNoAvisaNiConservaLaRuta() {
    controller.obtenerRutas(ctx);
    doThrow(new IllegalStateException("Falló el commit")).when(transaccion).commitTransaction();

    assertThrows(IllegalStateException.class, () -> transaccion.cerrar(201));

    verifyNoInteractions(notificador);
    assertTrue(rutas.obtenerTodas().stream()
        .noneMatch(r -> r.getCamion().getId().equals(camion.getId())));
  }

  @Test
  void unaRespuestaDeErrorDescartaElAviso() {
    controller.obtenerRutas(ctx);

    transaccion.cerrar(400);

    verifyNoInteractions(notificador);
    assertTrue(rutas.obtenerTodas().stream()
        .noneMatch(r -> r.getCamion().getId().equals(camion.getId())));
  }

  @Test
  void siFallaElAvisoLaRutaSigueGuardada() {
    controller.obtenerRutas(ctx);
    doThrow(new IllegalStateException("Donaciones está caído"))
        .when(notificador).avisarDonacionesListas(anyList());

    assertDoesNotThrow(() -> transaccion.cerrar(201));

    assertEquals(1, rutas.obtenerTodas().stream()
        .filter(r -> r.getCamion().getId().equals(camion.getId())).count());
  }
}
