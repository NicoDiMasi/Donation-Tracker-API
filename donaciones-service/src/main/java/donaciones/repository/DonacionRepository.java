package donaciones.repository;

import donaciones.domain.Donacion;
import donaciones.db.TransaccionPorRequest;
import donaciones.domain.EstadoDonacion;
import donaciones.domain.Subcategoria;
import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;

import java.util.List;
import java.util.Optional;
import javax.persistence.LockModeType;

public class DonacionRepository implements WithSimplePersistenceUnit {
  public void guardar(Donacion donacion) {
    TransaccionPorRequest.iniciarSiEsNecesario();
    if (donacion.getId() == null) persist(donacion);
  }

  public List<Donacion> obtenerTodas() {
    return createQuery("from Donacion", Donacion.class).getResultList();
  }

  public List<Donacion> buscarPorUsuarioDonante(Long usuarioId) {
    TransaccionPorRequest.iniciarSiEsNecesario();
    return createQuery("from Donacion d where d.donante.usuario.id = :usuarioId order by d.fecha desc, d.id desc", Donacion.class)
        .setParameter("usuarioId", usuarioId).getResultList();
  }

  public List<Donacion> buscarPorUsuarioEntidad(Long usuarioId) {
    TransaccionPorRequest.iniciarSiEsNecesario();
    return createQuery("from Donacion d where d.entidadBeneficiaria.usuario.id = :usuarioId order by d.fecha desc, d.id desc", Donacion.class)
        .setParameter("usuarioId", usuarioId).getResultList();
  }

  public Optional<Donacion> buscarPorId(Long id) {
    return Optional.ofNullable(find(Donacion.class, id));
  }

  public List<Donacion> obtenerEnDeposito() {
    return buscarPorEstado(EstadoDonacion.EN_DEPOSITO);
  }

  public Optional<Donacion> buscarPorIdParaActualizar(Long id) {
    TransaccionPorRequest.iniciarSiEsNecesario();
    return Optional.ofNullable(find(Donacion.class, id));
  }

  public Optional<Donacion> bloquearPorId(Long id) {
    TransaccionPorRequest.iniciarSiEsNecesario();
    return Optional.ofNullable(entityManager().find(Donacion.class, id, LockModeType.PESSIMISTIC_WRITE));
  }

  public void borrarPorId(Long id) {
    TransaccionPorRequest.iniciarSiEsNecesario();
    buscarPorIdParaActualizar(id).ifPresent(this::remove);
  }

  public void eliminar(Donacion donacion) {
    TransaccionPorRequest.iniciarSiEsNecesario();
    remove(donacion);
  }

  public List<Donacion> buscarPorDonanteYEstado(Long donanteId, EstadoDonacion estado) {
    TransaccionPorRequest.iniciarSiEsNecesario();
    return createQuery("from Donacion d where d.donante.id = :donanteId and d.estado = :estado", Donacion.class)
        .setParameter("donanteId", donanteId)
        .setParameter("estado", estado)
        .getResultList();
  }

  public List<Donacion> buscarPorEntidadYEstado(Long entidadId, EstadoDonacion estado) {
    TransaccionPorRequest.iniciarSiEsNecesario();
    return createQuery("from Donacion d where d.entidadBeneficiaria.id = :entidadId and d.estado = :estado", Donacion.class)
        .setParameter("entidadId", entidadId)
        .setParameter("estado", estado)
        .getResultList();
  }

  public List<Donacion> buscarPorEntidad(Long entidadId) {
    TransaccionPorRequest.iniciarSiEsNecesario();
    return createQuery("from Donacion d where d.entidadBeneficiaria.id = :entidadId", Donacion.class)
        .setParameter("entidadId", entidadId)
        .getResultList();
  }

  public List<Donacion> buscarPorEstado(EstadoDonacion estado) {
    TransaccionPorRequest.iniciarSiEsNecesario();
    return createQuery("from Donacion d where d.estado = :estado", Donacion.class)
        .setParameter("estado", estado)
        .getResultList();
  }

  // Las vencidas siguen en el depósito, marcadas: las marca a mano la administradora
  // Las de entrega fallida esperan que la administradora las reingrese
  public List<Donacion> enDeposito(List<Subcategoria> subcategorias, boolean soloVencidas) {
    TransaccionPorRequest.iniciarSiEsNecesario();
    List<EstadoDonacion> estados = soloVencidas ? List.of(EstadoDonacion.VENCIDA)
        : List.of(EstadoDonacion.EN_DEPOSITO, EstadoDonacion.VENCIDA, EstadoDonacion.ENTREGA_FALLIDA);
    return createQuery("from Donacion d where d.estado in :estados and d.bien.subcategoria in :subcategorias order by d.id", Donacion.class)
        .setParameter("estados", estados)
        .setParameter("subcategorias", subcategorias)
        .getResultList();
  }
}
