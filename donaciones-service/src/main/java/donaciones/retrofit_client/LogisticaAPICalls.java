package donaciones.retrofit_client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import donaciones.dto.DonacionLogisticaDTO;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.Path;

import java.util.List;

public interface LogisticaAPICalls {

  @POST("api/donaciones")
  Call<String> enviarDonaciones(@Body List<DonacionLogisticaDTO> donaciones);

  @GET("api/rutas")
  Call<List<RutaLogistica>> obtenerRutas();

  @POST("api/planificaciones")
  Call<Void> planificarRutas();

  @POST("api/rutas/{id}/inicio")
  Call<Void> iniciarRuta(@Path("id") long idRuta);

  @JsonIgnoreProperties(ignoreUnknown = true)
  record RutaLogistica(long id, String estado, CamionRuta camion, List<ParadaRuta> entregas) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record CamionRuta(String patente) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record ParadaRuta(String entidadNombre) {}
}
