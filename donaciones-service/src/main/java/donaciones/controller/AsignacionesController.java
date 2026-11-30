package donaciones.controller;

import donaciones.domain.Donacion;
import donaciones.domain.EstadoDonacion;
import donaciones.domain.EntidadBeneficiaria;
import donaciones.domain.Periodo;
import donaciones.domain.Subcategoria;
import donaciones.domain.algoritmos.OrganizadorAsignaciones;
import donaciones.domain.algoritmos.SugerenciaAsignacion;
import donaciones.db.TransaccionPorRequest;
import donaciones.dto.AsignacionRequestDTO;
import donaciones.dto.DonacionLogisticaDTO;
import donaciones.dto.EntidadRankingDTO;
import donaciones.grpc.LogisticaGrpcClient;
import donaciones.repository.DonacionRepository;
import donaciones.repository.EntidadBeneficiariaRepository;
import donaciones.repository.SugerenciaAsignacionRepository;
import io.javalin.http.ConflictResponse;
import io.javalin.http.Context;
import io.javalin.http.HttpStatus;
import io.javalin.http.NotFoundResponse;
import logistica.grpc.TrazarRutaResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

public class AsignacionesController {
  private static final Logger logger = LoggerFactory.getLogger(AsignacionesController.class);

  private final DonacionRepository donacionRepository;
  private final EntidadBeneficiariaRepository entidadRepository;
  private final SugerenciaAsignacionRepository sugerenciaRepository;
  private final OrganizadorAsignaciones organizadorAsignaciones;
  private final LogisticaGrpcClient logisticaGrpcClient;
  private final Notificador notificador;

  public AsignacionesController(
      DonacionRepository donacionRepository,
      EntidadBeneficiariaRepository entidadRepository,
      SugerenciaAsignacionRepository sugerenciaRepository,
      LogisticaGrpcClient logisticaGrpcClient,
      Notificador notificador,
      OrganizadorAsignaciones organizadorAsignaciones
  ) {
    this.donacionRepository = donacionRepository;
    this.entidadRepository = entidadRepository;
    this.sugerenciaRepository = sugerenciaRepository;
    this.logisticaGrpcClient = logisticaGrpcClient;
    this.notificador = notificador;
    this.organizadorAsignaciones = organizadorAsignaciones;
  }

  public List<SugerenciaAsignacion> procesarDonacionesEnDeposito() {
    List<Donacion> donacionesEnDeposito = donacionRepository.obtenerEnDeposito();

    List<EntidadBeneficiaria> entidadesConNecesidadesActivas = entidadRepository.obtenerTodas().stream()
        .filter(entidad -> entidad.getNecesidades() != null && !entidad.getNecesidades().isEmpty())
        .toList();

    List<SugerenciaAsignacion> sugerenciasGeneradas = donacionesEnDeposito.stream()
        .map(donacion -> organizadorAsignaciones.procesarMatchmaking(donacion, entidadesConNecesidadesActivas))
        .toList();
    sugerenciasGeneradas.forEach(sugerenciaRepository::guardar);

    return sugerenciasGeneradas;
  }

  public List<SugerenciaAsignacion> procesarDonacionesEnDepositoEnLotes(int tamanioLote) {
    if (tamanioLote < 1) {
      throw new IllegalArgumentException("El tamaño del lote debe ser positivo");
    }

    List<Long> idsDonaciones = donacionRepository.obtenerEnDeposito().stream()
        .map(Donacion::getId)
        .toList();
    TransaccionPorRequest transaccion = new TransaccionPorRequest();
    transaccion.perThreadEntityManagerAccess().dispose();

    List<SugerenciaAsignacion> sugerenciasGeneradas = new ArrayList<>();
    for (int inicio = 0; inicio < idsDonaciones.size(); inicio += tamanioLote) {
      List<Long> idsLote = idsDonaciones.subList(inicio, Math.min(inicio + tamanioLote, idsDonaciones.size()));
      try {
        List<EntidadBeneficiaria> entidadesConNecesidadesActivas = entidadRepository.obtenerTodas().stream()
            .filter(entidad -> entidad.getNecesidades() != null && !entidad.getNecesidades().isEmpty())
            .toList();
        List<SugerenciaAsignacion> sugerenciasLote = idsLote.stream()
            .map(donacionRepository::buscarPorId)
            .flatMap(Optional::stream)
            .filter(donacion -> donacion.getEstado() == EstadoDonacion.EN_DEPOSITO)
            .map(donacion -> organizadorAsignaciones.procesarMatchmaking(donacion, entidadesConNecesidadesActivas))
            .toList();
        transaccion.withTransaction(() -> sugerenciasLote.forEach(sugerenciaRepository::guardar));
        sugerenciasGeneradas.addAll(sugerenciasLote);
      } finally {
        transaccion.perThreadEntityManagerAccess().dispose();
      }
    }
    return sugerenciasGeneradas;
  }

  public List<SugerenciaAsignacion> obtenerSugerenciasGuardadas() {
    return sugerenciaRepository.obtenerTodas();
  }

  // Ejecucion a demanda de los algoritmos; hace lo mismo que el cron ProcesarAsignaciones
  public void ejecutarAlgoritmos(Context ctx) {
    this.limpiarSugerencias();
    ctx.status(HttpStatus.CREATED).json(this.procesarDonacionesEnDeposito());
  }

  public void getSugerencias(Context ctx) {
    ctx.json(sugerenciaRepository.obtenerPendientes());
  }

  public void getCoincidencias(Context ctx) {
    Long idDonacion = Long.parseLong(ctx.pathParam("id"));

    SugerenciaAsignacion sugerencia = obtenerSugerenciaPorDonacion(idDonacion);
    ctx.json(sugerencia.getCoincidencias());
  }

  public void getEntidadesPorAlgoritmo(Context ctx) {
    Long idDonacion = Long.parseLong(ctx.pathParam("id"));

    SugerenciaAsignacion sugerencia = obtenerSugerenciaPorDonacion(idDonacion);
    ctx.json(sugerencia.getEntidadesPorAlgoritmo());
  }

  public void asignarDonacion(Context ctx) {
    Long idSugerencia = Long.parseLong(ctx.pathParam("id"));
    AsignacionRequestDTO dto = ctx.bodyAsClass(AsignacionRequestDTO.class);

    if (dto == null || dto.idEntidad() == null) {
      throw new IllegalArgumentException("Se requiere idEntidad en el body de la request");
    }

    asignar(idSugerencia, dto.idEntidad(), dto.nombreEntidadSeleccionada(), ctx);
  }

  // Compartido entre PATCH /api/sugerencias/{id}/asignaciones y el form de /admin/asignaciones/{id}
  private void asignar(Long idSugerencia, Long idEntidad, String nombreEntidad, Context ctx) {
    Donacion donacion = donacionRepository.bloquearPorId(idSugerencia)
        .orElseThrow(() -> new NotFoundResponse("No existe la donación"));
    if (donacion.getEstado() != EstadoDonacion.EN_DEPOSITO) {
      throw new ConflictResponse("La donación ya no está disponible para asignar.");
    }
    SugerenciaAsignacion sugerencia = sugerenciaRepository.buscarPorID(idSugerencia)
        .orElseThrow(() -> new ConflictResponse("La sugerencia ya no está disponible. Volvé a elegir el destino."));

    if (!sugerencia.incluyeEntidad(idEntidad)) {
      throw new IllegalArgumentException("La entidad seleccionada no aparece en ninguna de las listas generadas por los algoritmos");
    }

    EntidadBeneficiaria entidad = this.entidadRepository.buscarPorIdParaActualizar(idEntidad)
        .orElseThrow(() -> new IllegalArgumentException("No existe la entidad especificada"));
    confirmarAsignacion(donacion, entidad, nombreEntidad, ctx);

    this.sugerenciaRepository.eliminarPorDonacion(donacion.getId());

  }

  /** Orquestación de caso de uso: repositorios, integración externa y respuesta HTTP pertenecen al controller MVC. */
  public List<EntidadRankingDTO> ejecutarAlgoritmoYObtenerRanking(Long donacionId, String criterio) {
    Donacion donacion = donacionRepository.buscarPorId(donacionId)
        .orElseThrow(() -> new IllegalArgumentException("No existe la donación"));
    return organizadorAsignaciones.sugerirEntidadesPorCriterio(
      donacion,
      entidadRepository.obtenerTodas(),
      criterio
    ).stream()
        .map(entidad -> new EntidadRankingDTO(entidad.getRazonSocial()))
        .toList();
  }

  private void confirmarAsignacion(
      Donacion donacion,
      EntidadBeneficiaria entidad,
      String nombreEntidad,
      Context ctx
  ) {
    donacion.asignarA(entidad);
    if (notificador != null) notificador.donacionAsignada(donacion);
    if (logisticaGrpcClient == null) return;

    DonacionLogisticaDTO dto = new DonacionLogisticaDTO(
        donacion.getId(), donacion.getBien().getCantidad(), donacion.getBien().getUnidad(),
        entidad.getDireccion(), nombreEntidad == null ? entidad.getRazonSocial() : nombreEntidad);
    TransaccionPorRequest.despuesDelCommit(() -> {
      try {
        enviarAsignacionALogistica(dto);
      } catch (RuntimeException exception) {
        logger.error("La asignación {} se guardó, pero falló su notificación a logística", donacion.getId(), exception);
        ctx.status(HttpStatus.BAD_GATEWAY)
            .result("La asignación se guardó, pero no se pudo informar a logística; revisar antes de reintentar");
      }
    });
  }

  private void enviarAsignacionALogistica(DonacionLogisticaDTO dto) {
    try {
      TrazarRutaResponse response = logisticaGrpcClient.trazarRuta(dto, "DEPOSITO_CENTRAL");
      if (!response.getExito()) {
        throw new IllegalStateException(response.getMensaje());
      }
    } catch (Exception e) {
      throw new IllegalStateException("No se pudo informar la asignación a logística vía gRPC", e);
    }
  }

  public void limpiarSugerencias() {
    this.sugerenciaRepository.limpiar();
  }

  private SugerenciaAsignacion obtenerSugerenciaPorDonacion(Long idDonacion) {
    return sugerenciaRepository.buscarPorID(idDonacion)
        .orElseThrow(() -> new IllegalArgumentException("No existe una sugerencia para la donacion especificada"));
  }

  public Map<String, Object> asignaciones(Context ctx) {
    Map<String, Object> model = new HashMap<>();
    model.put("titulo", "Asignaciones pendientes");
    model.put("rol", "admin");
    model.put("seccion", "asignaciones");
    // La fecha de la última ejecución es la de la sugerencia más nueva
    LocalDateTime ultimaEjecucion = sugerenciaRepository.fechaUltimaEjecucion();
    model.put("ultimaEjecucion", ultimaEjecucion == null ? "-" : ultimaEjecucion.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")));
    model.put("sugerencias", sugerenciaRepository.obtenerPendientes().stream()
        .map(AsignacionesController::sugerenciaParaVista)
        .toList());
    return model;
  }

  public Map<String, Object> asignacion(Context ctx) {
    String id = ctx.pathParam("id");

    Map<String, Object> model = new HashMap<>();
    model.put("titulo", "Elegir entidad final");
    model.put("rol", "admin");
    model.put("seccion", "asignaciones");

    SugerenciaAsignacion sugerencia = sugerenciaRepository.buscarPorID(Long.valueOf(id))
        .filter(s -> s.getDonacion().getEstado() == EstadoDonacion.EN_DEPOSITO)
        .orElseThrow(NotFoundResponse::new);
    model.put("donacion", sugerenciaParaVista(sugerencia));
    Map<String, List<EntidadBeneficiaria>> rankings = sugerencia.getEntidadesPorAlgoritmo();
    model.put("algoritmos", rankings.entrySet().stream()
        .map(ranking -> Map.of(
            "nombre", ranking.getKey(),
            "entidades", ranking.getValue().stream()
                .map(e -> Map.of("id", e.getId().toString(), "nombre", e.getRazonSocial()))
                .toList()))
        .toList());
    Subcategoria subcategoria = sugerencia.getDonacion().getBien().getSubcategoria();
    model.put("coincidencias", sugerencia.getCoincidencias().stream()
        .map(e -> Map.of(
            "id", e.getId().toString(),
            "nombre", e.getRazonSocial(),
            "detalle", necesidadPendiente(e, subcategoria),
            // En qué puesto la puso cada algoritmo
            "posiciones", rankings.entrySet().stream()
                .map(ranking -> ranking.getKey() + " #" + (ranking.getValue().indexOf(e) + 1))
                .collect(Collectors.joining(" · "))))
        .toList());
    return model;
  }

  // Cuánto le falta a la entidad de esa subcategoría, ej. "Necesita 40 más esta semana"
  private static String necesidadPendiente(EntidadBeneficiaria entidad, Subcategoria subcategoria) {
    return entidad.getNecesidades().stream()
        .filter(n -> n.getCantidadesRequeridas().containsKey(subcategoria))
        .findFirst()
        .map(n -> {
          int falta = n.getCantidadesRequeridas().get(subcategoria) - n.getCantidadesSuplidas().getOrDefault(subcategoria, 0);
          String detalle = "Necesita " + falta + " más";
          if (n.getPeriodo() == Periodo.SEMANAL) {
            detalle += " esta semana";
          } else if (n.getPeriodo() == Periodo.MENSUAL) {
            detalle += " este mes";
          }
          return detalle;
        })
        .orElse("");
  }

  // La sugerencia como la muestran la lista y el detalle: la donación y cuántas coincidencias tuvo
  private static Map<String, String> sugerenciaParaVista(SugerenciaAsignacion sugerencia) {
    Donacion donacion = sugerencia.getDonacion();
    int coincidencias = sugerencia.getCoincidencias().size();
    return Map.of(
        "id", donacion.getId().toString(),
        "bien", donacion.getBien().getSubcategoria().nombre(),
        "cantidad", donacion.getBien().getCantidad() + " " + donacion.getBien().getUnidad(),
        "donante", donacion.getDonante().getNombre(),
        "ingreso", donacion.getFecha().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
        "coincidencias", String.valueOf(coincidencias),
        "resultado", coincidencias == 0 ? "Sin coincidencias"
            : coincidencias == 1 ? "1 coincidencia" : coincidencias + " coincidencias");
  }

  public void confirmarDestino(Context ctx) {
    try {
      asignar(Long.valueOf(ctx.pathParam("id")), ctx.formParamAsClass("entidad", Long.class).get(), null, ctx);
    } catch (ConflictResponse e) {
      var modelo = asignaciones(ctx);
      modelo.put("error", e.getMessage());
      ctx.status(HttpStatus.CONFLICT).render("admin/asignaciones", modelo);
      return;
    }
    ctx.sessionAttribute("aviso", "Se confirmó el destino de la donación #" + ctx.pathParam("id") + ".");
    ctx.redirect("/admin/asignaciones");
  }

  public void ejecutarAlgoritmosAhora(Context ctx) {
    // Lo mismo que POST /api/sugerencias
    this.limpiarSugerencias();
    this.procesarDonacionesEnDeposito();
    ctx.sessionAttribute("aviso", "Se ejecutaron los algoritmos de asignación sobre las donaciones en depósito.");
    ctx.redirect("/admin/asignaciones");
  }
}
