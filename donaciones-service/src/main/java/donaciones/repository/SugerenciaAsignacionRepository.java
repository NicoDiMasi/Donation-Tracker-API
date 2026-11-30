package donaciones.repository;

import donaciones.domain.algoritmos.SugerenciaAsignacion;
import donaciones.domain.EstadoDonacion;
import donaciones.db.TransaccionPorRequest;
import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public class SugerenciaAsignacionRepository implements WithSimplePersistenceUnit {
  public void guardar(SugerenciaAsignacion sugerencia) {
    TransaccionPorRequest.iniciarSiEsNecesario();
    if (find(SugerenciaAsignacion.class, sugerencia.getId()) == null) persist(sugerencia);
  }

  public List<SugerenciaAsignacion> obtenerTodas() {
    return createQuery("from SugerenciaAsignacion", SugerenciaAsignacion.class).getResultList();
  }

  public List<SugerenciaAsignacion> obtenerPendientes() {
    return createQuery("select s from SugerenciaAsignacion s where s.donacion.estado = :estado",
        SugerenciaAsignacion.class)
        .setParameter("estado", EstadoDonacion.EN_DEPOSITO)
        .getResultList();
  }

  public void limpiar() {
    TransaccionPorRequest.iniciarSiEsNecesario();
    obtenerTodas().forEach(this::remove);
  }

  public void eliminarPorDonacion(Long id) {
    TransaccionPorRequest.iniciarSiEsNecesario();
    buscarPorID(id).ifPresent(this::remove);
  }

  public Optional<SugerenciaAsignacion> buscarPorID(Long id) {
    return Optional.ofNullable(find(SugerenciaAsignacion.class, id));
  }

  // null si todavía no hay sugerencias
  public LocalDateTime fechaUltimaEjecucion() {
    return createQuery("select max(s.fecha) from SugerenciaAsignacion s", LocalDateTime.class).getSingleResult();
  }
}
