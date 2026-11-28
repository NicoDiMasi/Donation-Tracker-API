package logistica.mock;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import logistica.domain.Coordenadas;
import logistica.domain.EstadoEntrega;
import logistica.domain.EstadoRuta;
import logistica.dto.LocalizacionDTO;
import retrofit2.Call;
import retrofit2.Retrofit;
import retrofit2.converter.jackson.JacksonConverterFactory;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.PATCH;
import retrofit2.http.Path;

import java.io.IOException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Simula el GPS de los camiones asignados a rutas en curso.
 */
public class MockGps {

  interface LogisticaGps {
    @GET("api/rutas")
    Call<List<RutaGps>> consultarRutas();

    @PATCH("api/camiones/{patente}/localizacion")
    Call<Void> reportar(@Path("patente") String patente, @Body LocalizacionDTO reporte);
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  record RutaGps(long id, EstadoRuta estado, CamionGps camion, List<ParadaGps> entregas) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record CamionGps(String patente) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record ParadaGps(long id, EstadoEntrega estado, String destino) {}

  private static final int INTERVALO_MS = 5000;
  private static final int PASOS_POR_TRAMO = 60;
  private static final Coordenadas DEPOSITO = new Coordenadas(-34.598, -58.420);

  // Direcciones de demostración. También se admite un destino explícito "latitud,longitud".
  private static final Map<String, Coordenadas> DESTINOS_SEED = Map.of(
      "ruta 5 km 32, san andrés de giles", new Coordenadas(-34.4705, -59.4890),
      "av. tapia de cruz 1200, escobar", new Coordenadas(-34.3467, -58.7920),
      "calle 14 n°560, la plata", new Coordenadas(-34.9214, -57.9545),
      "av. mitre 2450, avellaneda", new Coordenadas(-34.6624, -58.3650),
      "belgrano 780, luján", new Coordenadas(-34.5703, -59.1050),
      "calle 9 n°1120, florencio varela", new Coordenadas(-34.8069, -58.2760),
      "av. uruguay 3150, posadas, misiones", new Coordenadas(-27.3671, -55.8961),
      "onelli 1450, san carlos de bariloche, río negro", new Coordenadas(-41.1335, -71.3103),
      "pasaje güemes 210, salta", new Coordenadas(-24.7883, -65.4106));

  private final LogisticaGps api;
  private final Map<Long, Tramo> tramosPorRuta = new HashMap<>();
  private final Set<Long> paradasSinCoordenadas = new HashSet<>();

  private MockGps(LogisticaGps api) {
    this.api = api;
  }

  public static void main(String[] args) throws InterruptedException {
    var api = new Retrofit.Builder()
        .baseUrl(System.getenv().getOrDefault("LOGISTICA_URL", "http://localhost:7070/"))
        .addConverterFactory(JacksonConverterFactory.create())
        .build()
        .create(LogisticaGps.class);
    var gps = new MockGps(api);
    System.out.println("mock-gps: reportando ubicacion cada " + (INTERVALO_MS / 1000) + "s");

    while (true) {
      gps.reportarRutasEnCurso();
      Thread.sleep(INTERVALO_MS);
    }
  }

  private void reportarRutasEnCurso() {
    try {
      var respuesta = api.consultarRutas().execute();
      if (!respuesta.isSuccessful() || respuesta.body() == null) {
        System.err.printf("mock-gps: no se pudieron consultar las rutas [%d]%n", respuesta.code());
        return;
      }

      Set<Long> rutasEnCurso = new HashSet<>();
      Set<Long> paradasActivas = new HashSet<>();
      for (RutaGps ruta : respuesta.body()) {
        if (ruta.estado() != EstadoRuta.EN_CURSO || ruta.camion() == null) continue;
        rutasEnCurso.add(ruta.id());
        ruta.entregas().stream()
            .filter(parada -> parada.estado() == EstadoEntrega.EN_TRASLADO)
            .min(Comparator.comparingLong(ParadaGps::id))
            .ifPresent(parada -> {
              paradasActivas.add(parada.id());
              reportarParada(ruta, parada);
            });
      }
      tramosPorRuta.keySet().retainAll(rutasEnCurso);
      paradasSinCoordenadas.retainAll(paradasActivas);
    } catch (IOException | RuntimeException e) {
      System.err.println("mock-gps: fallo al consultar rutas -> " + e.getMessage());
    }
  }

  private void reportarParada(RutaGps ruta, ParadaGps parada) {
    Tramo anterior = tramosPorRuta.get(ruta.id());
    Tramo tramo;
    if (anterior != null && anterior.paradaId() == parada.id()) {
      tramo = new Tramo(parada.id(), anterior.origen(), anterior.destino(),
          Math.min(anterior.paso() + 1, PASOS_POR_TRAMO));
    } else {
      var destino = resolverDestino(parada.destino());
      if (destino.isEmpty()) {
        if (paradasSinCoordenadas.add(parada.id())) {
          System.err.printf("mock-gps: ruta %d, parada %d sin coordenadas de destino%n", ruta.id(), parada.id());
        }
        return;
      }
      Coordenadas origen = anterior == null ? DEPOSITO : anterior.posicion();
      tramo = new Tramo(parada.id(), origen, destino.get(), 0);
    }

    Coordenadas posicion = tramo.posicion();
    var reporte = new LocalizacionDTO(posicion.getLatitud(), posicion.getLongitud(), tramo.velocidad());
    if (reportar(ruta.camion().patente(), reporte)) {
      tramosPorRuta.put(ruta.id(), tramo);
    }
  }

  private static Optional<Coordenadas> resolverDestino(String destino) {
    if (destino == null) return Optional.empty();
    String direccion = destino.strip();
    Coordenadas delSeed = DESTINOS_SEED.get(direccion.toLowerCase(Locale.ROOT));
    if (delSeed != null) return Optional.of(delSeed);

    String[] punto = direccion.split(",", -1);
    if (punto.length != 2) return Optional.empty();
    try {
      double latitud = Double.parseDouble(punto[0]);
      double longitud = Double.parseDouble(punto[1]);
      if (Double.isFinite(latitud) && Double.isFinite(longitud)) {
        return Optional.of(new Coordenadas(latitud, longitud));
      }
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
    return Optional.empty();
  }

  private boolean reportar(String patente, LocalizacionDTO reporte) {
    try {
      var respuesta = api.reportar(patente, reporte).execute();
      System.out.printf("mock-gps: %s -> (%.4f, %.4f) %.0f km/h [%d]%n",
          patente, reporte.latitud(), reporte.longitud(), reporte.velocidad(), respuesta.code());
      return respuesta.isSuccessful();
    } catch (IOException | RuntimeException e) {
      System.err.println("mock-gps: fallo al reportar " + patente + " -> " + e.getMessage());
      return false;
    }
  }

  private record Tramo(long paradaId, Coordenadas origen, Coordenadas destino, int paso) {
    Coordenadas posicion() {
      double avance = (double) paso / PASOS_POR_TRAMO;
      double latitud = origen.getLatitud() + (destino.getLatitud() - origen.getLatitud()) * avance;
      double longitud = origen.getLongitud() + (destino.getLongitud() - origen.getLongitud()) * avance;
      return new Coordenadas(latitud, longitud);
    }

    double velocidad() {
      boolean mismoPunto = origen.getLatitud() == destino.getLatitud()
          && origen.getLongitud() == destino.getLongitud();
      return paso == PASOS_POR_TRAMO || mismoPunto ? 0 : 45;
    }
  }
}
