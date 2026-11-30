package logistica.domain;

import javax.persistence.CascadeType;
import javax.persistence.Column;
import javax.persistence.CollectionTable;
import javax.persistence.ElementCollection;
import javax.persistence.MapKeyColumn;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.OneToMany;
import javax.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
@Entity
@Table(name = "entregas")
public class Entrega {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  // cascade ALL: al guardar la entrega se guardan sus donaciones, que llegan en el mismo callback
  @OneToMany(cascade = CascadeType.ALL)
  @JoinColumn(name = "entrega_id")
  private List<DonacionEncolada> listaDonaciones;


  private String destino;
  private String entidadNombre;

  @Enumerated(EnumType.STRING)
  private EstadoEntrega estado;

  @ElementCollection
  @CollectionTable(name = "resultado_recepcion", joinColumns = @JoinColumn(name = "entrega_id"))
  @MapKeyColumn(name = "donacion_id")
  @Column(name = "resultado", nullable = false)
  @Enumerated(EnumType.STRING)
  private Map<Long, EstadoEntrega> resultados = new HashMap<>();

  @Column(unique = true)
  private String comprobante;

  // Comentario o motivo que deja la entidad al confirmar o rechazar la entrega
  private String justificacion;


  public Entrega(List<DonacionEncolada> listaDonaciones, String destino, String entidadNombre) {
    this.listaDonaciones = new ArrayList<>(listaDonaciones);
    this.destino = destino;
    this.entidadNombre = entidadNombre;
    this.estado = EstadoEntrega.PENDIENTE;
  }

  protected Entrega(){}

  public Long getId() {
    return id;
  }

  public EstadoEntrega getEstado() {
    return estado;
  }

  public String getDestino() {
    return destino;
  }

  public String getComprobante() {
    return comprobante;
  }

  public String getEntidadNombre() {
    return entidadNombre;
  }


  public List<DonacionEncolada> getListaDonaciones() {
    return listaDonaciones;
  }

  public void iniciarTraslado() {
    if (estado != EstadoEntrega.PENDIENTE) {
      throw new IllegalStateException("No se puede iniciar traslado desde " + estado);
    }
    this.estado = EstadoEntrega.EN_TRASLADO;
  }

  public void marcarEntregada() {
    exigirOperacionIndividual();
    if (estado != EstadoEntrega.EN_TRASLADO) {
      throw new IllegalStateException("No se puede marcar entregada desde " + estado);
    }
    this.estado = EstadoEntrega.ENTREGADA;
    this.comprobante = "ENT-" + this.id;
  }

  public void marcarNoRecibida() {
    exigirOperacionIndividual();
    if (estado != EstadoEntrega.EN_TRASLADO) {
      throw new IllegalStateException("No se puede marcar no recibida desde " + estado);
    }
    this.estado = EstadoEntrega.NO_RECIBIDA;
  }

  public void reingresarADeposito() {
    exigirOperacionIndividual();
    if (estado != EstadoEntrega.NO_RECIBIDA) {
      throw new IllegalStateException("No se puede reingresar a depósito desde " + estado);
    }
    this.estado = EstadoEntrega.PENDIENTE;
    resultados.clear();
  }

  public void justificar(String justificacion) {
    this.justificacion = justificacion;
  }

  public String getJustificacion() {
    return justificacion;
  }

  private void exigirOperacionIndividual() {
    if (listaDonaciones.size() > 1 || resultados.size() > 1
        || (estado == EstadoEntrega.EN_TRASLADO && !resultados.isEmpty())) {
      throw new IllegalStateException("Seleccioná la donación de la parada");
    }
  }

  private DonacionEncolada buscarDonacion(long idDonacion) {
    return listaDonaciones.stream().filter(d -> d.getDonacionID() == idDonacion)
        .findFirst().orElseThrow(() -> new IllegalArgumentException("La donación no pertenece a la entrega"));
  }

  public boolean resolverDonacion(long idDonacion, boolean recibida) {
    buscarDonacion(idDonacion);
    EstadoEntrega resultado = recibida ? EstadoEntrega.ENTREGADA : EstadoEntrega.NO_RECIBIDA;
    if (resultados.get(idDonacion) == resultado || (resultados.isEmpty() && estado == resultado)) {
      return false;
    }
    if (estado != EstadoEntrega.EN_TRASLADO || resultados.containsKey(idDonacion)) {
      throw new IllegalStateException("La donación ya fue resuelta o no está en traslado");
    }
    resultados.put(idDonacion, resultado);
    if (recibida) comprobante = "ENT-" + id;
    if (listaDonaciones.stream().allMatch(d -> resultados.containsKey(d.getDonacionID()))) {
      estado = resultados.values().stream().allMatch(r -> r == resultado) ? resultado : EstadoEntrega.PARCIAL;
    }
    return true;
  }

  public DonacionEncolada retirarRechazada(long idDonacion) {
    DonacionEncolada donacion = buscarDonacion(idDonacion);
    // Las entregas anteriores al registro individual conservan su estado global.
    if (resultados.get(idDonacion) != EstadoEntrega.NO_RECIBIDA && estado != EstadoEntrega.NO_RECIBIDA) {
      throw new IllegalStateException("Solo se puede reingresar una donación rechazada");
    }
    resultados.put(idDonacion, EstadoEntrega.NO_RECIBIDA);
    listaDonaciones.remove(donacion);
    if (listaDonaciones.isEmpty()) estado = EstadoEntrega.PENDIENTE;
    return donacion;
  }
}
