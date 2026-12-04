package donaciones.domain;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import javax.persistence.*;

@Entity
@Table(name = "necesidad")
public class Necesidad {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) @Column(name = "necesidad_id") private Long id;
    @Column(name = "descripcion") private String descripcion;
    @ElementCollection @CollectionTable(name = "cantidad_requerida", joinColumns = @JoinColumn(name = "necesidad_id"))
    @MapKeyEnumerated(EnumType.STRING) @MapKeyColumn(name = "subcategoria_id") @Column(name = "cantidad_requerida")
    private Map<Subcategoria, Integer> cantidadesRequeridas = new HashMap<>();
    @ElementCollection @CollectionTable(name = "cantidad_suplida", joinColumns = @JoinColumn(name = "necesidad_id"))
    @MapKeyEnumerated(EnumType.STRING) @MapKeyColumn(name = "subcategoria_id") @Column(name = "cantidad_suplida")
    private Map<Subcategoria, Integer> cantidadesSuplidas = new HashMap<>();
    @Column(name = "fecha_inicio") private LocalDate fechaInicio;
    // Cierre del período al que pertenecen las cantidades suplidas guardadas.
    @Column(name = "fecha_fin") private LocalDate fechaFin;
    @Enumerated(EnumType.STRING) @Column(name = "periodo") private Periodo periodo;

    protected Necesidad() { }

    public Necesidad(
            String descripcion,
            boolean renovacion,
            LocalDate fechaInicio,
            Periodo periodo,
            Map<Subcategoria, Integer> cantidadesRequeridas
    ) {
        asignarDatos(descripcion, renovacion, fechaInicio, periodo, cantidadesRequeridas);
        this.cantidadesSuplidas = new HashMap<>(cantidadesRequeridas);
        this.cantidadesSuplidas.replaceAll(((subcategoria, integer) -> 0));
    }

    // Conserva lo recibido cuando la edición mantiene el mismo período activo.
    public void actualizarCon(Necesidad datos) {
        if (!datos.cantidadesRequeridas.keySet().equals(this.cantidadesRequeridas.keySet())) {
            throw new IllegalArgumentException("La subcategoría no se puede cambiar: eliminá la necesidad y registrá otra");
        }
        if (datos.isRenovacion() != this.isRenovacion()) {
            throw new IllegalArgumentException("El tipo no se puede cambiar: eliminá la necesidad y registrá otra");
        }
        LocalDate hoy = LocalDate.now();
        LocalDate finActual = finDelPeriodo(hoy);
        LocalDate nuevoFin = datos.finDelPeriodo(hoy);
        boolean conservarCantidades = Objects.equals(fechaFin, finActual)
                && (!isRenovacion() || (fechaInicio.equals(datos.fechaInicio) && periodo == datos.periodo));
        datos.cantidadesRequeridas.forEach((subcategoria, cantidad) -> {
            if (conservarCantidades && cantidad < cantidadesSuplidas.getOrDefault(subcategoria, 0)) {
                throw new IllegalArgumentException("La cantidad no puede ser menor a lo que ya se recibió");
            }
        });
        asignarDatos(datos.descripcion, datos.isRenovacion(), datos.fechaInicio, datos.periodo, datos.cantidadesRequeridas);
        fechaFin = nuevoFin;
        if (!conservarCantidades) cantidadesSuplidas.replaceAll((subcategoria, cantidad) -> 0);
    }

    private void asignarDatos(
            String descripcion,
            boolean renovacion,
            LocalDate fechaInicio,
            Periodo periodo,
            Map<Subcategoria, Integer> cantidadesRequeridas
    ) {
        this.descripcion = descripcion;
        if (renovacion && (fechaInicio == null || periodo == null)) {
            throw new IllegalArgumentException("Una necesidad renovable requiere fecha de inicio y período");
        }
        this.periodo = renovacion ? periodo : null;
        // La fecha de inicio se guarda en los dos tipos; solo la recurrente la usa para calcular la fecha de fin
        this.fechaInicio = fechaInicio;
        this.fechaFin = calcularFechaFin();
        this.cantidadesRequeridas.clear();
        this.cantidadesRequeridas.putAll(cantidadesRequeridas);
    }

    public Long getId() {
        return id;
    }

    public String getDescripcion() {
        return descripcion;
    }

    public Map<Subcategoria, Integer> getCantidadesRequeridas() {
        return Map.copyOf(cantidadesRequeridas);
    }

    public Map<Subcategoria, Integer> getCantidadesSuplidas() {
        if (Objects.equals(fechaFin, finDelPeriodo(LocalDate.now()))) return Map.copyOf(cantidadesSuplidas);
        Map<Subcategoria, Integer> suplidas = new HashMap<>(cantidadesRequeridas);
        suplidas.replaceAll((subcategoria, cantidad) -> 0);
        return Map.copyOf(suplidas);
    }

    // Sin uso desde que actualizarNecesidadPorId edita la necesidad existente (para el clean up)
    public void setId(Long id) {
        this.id = id;
    }

    public boolean isRenovacion() {
        return periodo != null;
    }

    public boolean seRenueva() {
        return isRenovacion();
    }

    public boolean estaVencida() {
        return isRenovacion() && !LocalDate.now().isBefore(fechaFin);
    }

    public LocalDate getFechaInicio() {
        return fechaInicio;
    }

    public LocalDate getFechaFin() {
        return fechaFin;
    }

    public Periodo getPeriodo() {
        return periodo;
    }

    private LocalDate calcularFechaFin() {
        if (periodo == null || fechaInicio == null) {
            return null;
        }
        return periodo == Periodo.SEMANAL
                ? fechaInicio.plusDays(7)
                : fechaInicio.plusMonths(1);
    }

    public void registrarSuplido(Bien bien) {
        registrarSuplido(bien, LocalDate.now());
    }

    public void registrarSuplido(Bien bien, LocalDate fechaRecepcion) {
        if (bien.getCantidad() <= 0 || (isRenovacion() && fechaRecepcion.isBefore(fechaInicio))) {
            return;
        }
        Subcategoria subcategoria = bien.getSubcategoria();
        Integer requerida = cantidadesRequeridas.get(subcategoria);
        if (requerida == null) return;
        LocalDate fin = finDelPeriodo(fechaRecepcion);
        if (isRenovacion() && fin.isBefore(fechaFin)) return;
        if (!Objects.equals(fechaFin, fin)) {
            cantidadesSuplidas.replaceAll((categoria, cantidad) -> 0);
            fechaFin = fin;
        }
        int cantidadActual = cantidadesSuplidas.getOrDefault(subcategoria, 0);
        cantidadesSuplidas.put(subcategoria, cantidadActual + Math.min(bien.getCantidad(), requerida - cantidadActual));
    }

    public boolean estaSatisfecha() {
        Map<Subcategoria, Integer> suplidas = getCantidadesSuplidas();
        return cantidadesRequeridas.entrySet().stream()
                .allMatch(requerida -> suplidas.getOrDefault(requerida.getKey(), 0) >= requerida.getValue());
    }

    public boolean seSatisfaceCon(Bien bienDonado) {
        return bienDonado != null && cantidadPendiente(bienDonado.getSubcategoria()) > 0;
    }

    public int cantidadPendiente(Subcategoria subcategoria) {
        LocalDate hoy = LocalDate.now();
        if (isRenovacion() && hoy.isBefore(fechaInicio)) return 0;
        int suplido = Objects.equals(fechaFin, finDelPeriodo(hoy)) ? cantidadesSuplidas.getOrDefault(subcategoria, 0) : 0;
        return Math.max(0, cantidadesRequeridas.getOrDefault(subcategoria, 0) - suplido);
    }

    // La fecha inicial queda fija para que un ciclo mensual iniciado el 31 recupere ese día cuando exista.
    private LocalDate finDelPeriodo(LocalDate fecha) {
        if (!isRenovacion() || fecha.isBefore(fechaInicio)) return calcularFechaFin();
        if (periodo == Periodo.SEMANAL) {
            return fechaInicio.plusWeeks(ChronoUnit.WEEKS.between(fechaInicio, fecha) + 1);
        }
        long meses = ChronoUnit.MONTHS.between(YearMonth.from(fechaInicio), YearMonth.from(fecha));
        return fecha.isBefore(fechaInicio.plusMonths(meses))
                ? fechaInicio.plusMonths(meses) : fechaInicio.plusMonths(meses + 1);
    }
}
