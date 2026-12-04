import donaciones.controller.DonacionController;
import donaciones.controller.DonacionDepositoDTO;
import donaciones.controller.Notificador;
import donaciones.domain.Bien;
import donaciones.domain.Categoria;
import donaciones.domain.Donacion;
import donaciones.domain.EntidadBeneficiaria;
import donaciones.domain.EstadoBien;
import donaciones.domain.EstadoDonacion;
import donaciones.domain.Subcategoria;
import donaciones.domain.donante.PersonaHumana;
import donaciones.domain.donante.RepositorioPersonas;
import donaciones.domain.donante.Rol;
import donaciones.domain.donante.Usuario;
import donaciones.domain.notificacion.ContactoPorSMS;
import donaciones.dto.BienDTO;
import donaciones.dto.DonacionPatchDTO;
import donaciones.dto.DonacionRequestDTO;
import donaciones.dto.DonacionResponseDTO;
import donaciones.grpc.LogisticaGrpcClient;
import donaciones.repository.DonacionRepository;
import donaciones.repository.EntidadBeneficiariaRepository;
import donaciones.repository.PersonasAdministradorasRepository;
import donaciones.web.SesionUsuario;
import io.javalin.http.Context;
import io.javalin.http.HttpStatus;
import io.javalin.http.NotFoundResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.github.flbulgarelli.jpa.extras.test.SimplePersistenceTest;
import logistica.grpc.ReingresarEntregaResponse;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DonacionControllerTest implements SimplePersistenceTest {
    private DonacionRepository donacionesRepository;
    private RepositorioPersonas personasRepository;
    private DonacionController controller;
    private LogisticaGrpcClient logisticaGrpcClient;
    private Context ctx;

    @BeforeEach
    void setUp() {
        donacionesRepository = new DonacionRepository();
        personasRepository = new RepositorioPersonas();
        controller = new DonacionController(
                donacionesRepository,
                personasRepository,
                new PersonasAdministradorasRepository(),
                mock(Notificador.class),
                logisticaGrpcClient = mock(LogisticaGrpcClient.class)
            );
        ctx = mock(Context.class, RETURNS_DEEP_STUBS);
    }

    @Test
    void crearDevuelveCreatedCuandoLaDonacionSeGuarda() {
        PersonaHumana donante = guardarDonante();
        when(ctx.bodyAsClass(DonacionRequestDTO.class)).thenReturn(dto(donante.getId(), "Fideos"));

        controller.crear(ctx);

        assertEquals(1, donacionesRepository.obtenerTodas().size());
        verify(ctx, atLeastOnce()).status(HttpStatus.CREATED);
    }

    @Test
    void crearDevuelveErrorCuandoLaSubcategoriaEsInvalida() {
        when(ctx.bodyAsClass(DonacionRequestDTO.class)).thenReturn(dto(123L, "NO_EXISTE"));

        controller.crear(ctx);

        verify(ctx, atLeastOnce()).status(HttpStatus.BAD_REQUEST);
    }

    @Test
    void confirmarEntregaDevuelveNotFoundCuandoNoExisteLaDonacion() {
        when(ctx.pathParam("id")).thenReturn("1");
        when(ctx.bodyAsClass(DonacionPatchDTO.class))
                .thenReturn(new DonacionPatchDTO(null, null, "ENTREGADA", "AB123CD"));

        controller.actualizarParcial(ctx);

        verify(ctx, atLeastOnce()).status(HttpStatus.NOT_FOUND);
    }

    @Test
    void marcarEnTrasladoActualizaUnaDonacionPersistida() {
        PersonaHumana donante = guardarDonante();
        EntidadBeneficiaria entidad = new EntidadBeneficiaria("Comedor", "Calle 1", "123", List.of());
        new EntidadBeneficiariaRepository().guardar(entidad);
        Donacion donacion = new Donacion(donante, new Bien(Subcategoria.FIDEOS, 1, "kg", "desc", null, null, null));
        donacion.asignarA(entidad);
        donacionesRepository.guardar(donacion);
        when(ctx.pathParam("id")).thenReturn(donacion.getId().toString());
        when(ctx.bodyAsClass(DonacionPatchDTO.class))
                .thenReturn(new DonacionPatchDTO(null, null, "EN_TRASLADO", "https://donatrack.org/mapa/1"));

        controller.actualizarParcial(ctx);

        assertEquals(EstadoDonacion.EN_TRASLADO, donacion.getEstado());
    }

    @Test
    void crearDonacionGuardaUnaDonacionCuandoElDonanteExiste() {
        PersonaHumana donante = guardarDonante();

        controller.crearDonacion(dto(donante.getId(), "Fideos"));

        assertEquals(1, donacionesRepository.obtenerTodas().size());
    }

    @Test
    void crearDonacionLanzaExcepcionSiElDonanteNoExiste() {
        assertThrows(IllegalArgumentException.class, () -> controller.crearDonacion(dto(404L, "Fideos")));
    }

    @Test
    void parsearCategoriaLanzaExcepcionParaValorInvalido() {
        assertThrows(IllegalArgumentException.class, () -> controller.parsearSubcategoria("NO_EXISTE"));
    }

    @Test
    void parsearEstadoLanzaExcepcionParaValorInvalido() {
        assertThrows(IllegalArgumentException.class, () -> controller.parsearEstado("MALO"));
    }

    @Test
    void crearSubcategoriaConstruyeUnObjetoConLaCategoriaEsperada() {
        Subcategoria subcategoria = controller.parsearSubcategoria("ALIMENTOS");

        assertEquals(Categoria.ALIMENTOS, subcategoria.getCategoria());
        assertEquals("Fideos", subcategoria.nombre());
    }

    @Test
    void listarConvierteDonacionesPersistidasADTOsSeguros() {
        PersonaHumana donante = guardarDonante();
        Donacion donacion = new Donacion(donante, new Bien(Subcategoria.FIDEOS, 3, "kg", "Fideos", null, null, null));
        donacionesRepository.guardar(donacion);

        controller.listar(ctx);

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(ctx).json(captor.capture());
        List<?> respuesta = (List<?>) captor.getValue();
        assertEquals(1, respuesta.size());
        DonacionResponseDTO dto = (DonacionResponseDTO) respuesta.get(0);
        assertEquals(donacion.getId(), dto.id());
        assertEquals("30123456", dto.donante().documento());
        assertEquals("FIDEOS", dto.bien().subcategoria());
    }

    private PersonaHumana guardarDonante() {
        ContactoPorSMS contacto = new ContactoPorSMS("111");
        PersonaHumana donante = new PersonaHumana(
                "Ana", "Perez", 35, null, "30123456", null, "Calle 123", List.of(contacto), contacto, null);
        personasRepository.agregar(donante);
        return donante;
    }

    private DonacionRequestDTO dto(Long idDonante, String subcategoria) {
        return new DonacionRequestDTO(idDonante, "desc",
                List.of(new BienDTO(false, false, subcategoria, 5, "descripción", null, null, null)));
    }

    @Test
    void elDepositoMuestraLasDonacionesConEntregaFallidaParaReingresarlas() {
        PersonaHumana donante = guardarDonante();
        EntidadBeneficiaria entidad = new EntidadBeneficiaria("Comedor", "Calle 1", "123", List.of());
        new EntidadBeneficiariaRepository().guardar(entidad);
        Donacion donacion = new Donacion(donante, new Bien(Subcategoria.FIDEOS, 1, "kg", "desc", null, null, null));
        donacion.asignarA(entidad);
        donacion.cambiarEstado(EstadoDonacion.ENTREGA_FALLIDA, "Tocamos timbre pero nadie respondió");
        donacionesRepository.guardar(donacion);

        assertEquals(List.of(donacion), donacionesRepository.enDeposito(List.of(Subcategoria.values()), false));
        assertTrue(new DonacionDepositoDTO(donacion).isFallida());
    }

    @Test
    void reingresarADepositoLePideALogisticaQueReingreseLaEntregaYVuelveAlDeposito() {
        when(ctx.pathParam("id")).thenReturn("7");
        when(logisticaGrpcClient.reingresarEntrega(7L)).thenReturn(ReingresarEntregaResponse.newBuilder()
                .setExito(true).setMensaje("Entrega de la donación 7 reingresada al depósito").build());

        controller.reingresarADeposito(ctx);

        verify(logisticaGrpcClient).reingresarEntrega(7L);
        verify(ctx).sessionAttribute("aviso", "Entrega de la donación 7 reingresada al depósito");
        verify(ctx).redirect("/admin/donaciones");
    }

    @Test
    void unaCargaConVariosBienesGeneraUnaDonacionPorSubcategoria() {
        PersonaHumana donante = guardarDonante();

        controller.crearDonacion(new DonacionRequestDTO(donante.getId(), "Donación de la planta de pastas", List.of(
                new BienDTO(false, false, "FIDEOS", 100, "Paquetes de fideos", null, null, null),
                new BienDTO(false, true, "LECHE", 50, "Tetra-packs de leche", null, "2027-01-01", null),
                new BienDTO(true, false, "SILLAS", 6, "Sillas de madera", "USADO", null, null))));

        List<Donacion> donaciones = donacionesRepository.obtenerTodas();
        assertEquals(3, donaciones.size());
        assertEquals(Subcategoria.FIDEOS, donaciones.get(0).getBien().getSubcategoria());
        assertEquals(100, donaciones.get(0).getBien().getCantidad());
        assertEquals(Subcategoria.LECHE, donaciones.get(1).getBien().getSubcategoria());
        assertEquals(LocalDate.of(2027, 1, 1), donaciones.get(1).getBien().getVencimiento());
        assertEquals(Subcategoria.SILLAS, donaciones.get(2).getBien().getSubcategoria());
        assertEquals(EstadoBien.USADO, donaciones.get(2).getBien().getEstado());
    }

    @Test
    void dosBienesPerecederosConDistintoVencimientoGeneranDosDonaciones() {
        PersonaHumana donante = guardarDonante();

        controller.crearDonacion(new DonacionRequestDTO(donante.getId(), "Leche", List.of(
                new BienDTO(false, true, "LECHE", 20, "Leche entera", null, "2027-01-01", null),
                new BienDTO(false, true, "LECHE", 30, "Leche entera", null, "2027-02-01", null))));

        List<Donacion> donaciones = donacionesRepository.obtenerTodas();
        assertEquals(2, donaciones.size());
        assertEquals(LocalDate.of(2027, 1, 1), donaciones.get(0).getBien().getVencimiento());
        assertEquals(LocalDate.of(2027, 2, 1), donaciones.get(1).getBien().getVencimiento());
    }

    @Test
    void marcarVencidaPasaLaDonacionAVencidaYVuelveAlDeposito() {
        PersonaHumana donante = guardarDonante();
        Donacion donacion = new Donacion(donante,
                new Bien(Subcategoria.LECHE, 10, "litros", "Leche entera", null, null, LocalDate.of(2026, 11, 1)));
        donacionesRepository.guardar(donacion);
        when(ctx.pathParam("id")).thenReturn(donacion.getId().toString());

        controller.marcarVencida(ctx);

        assertEquals(EstadoDonacion.VENCIDA, donacion.getEstado());
        verify(ctx).sessionAttribute("aviso",
                "La donación #" + donacion.getId() + " (Leche · 10 litros) se marcó como vencida.");
        verify(ctx).redirect("/admin/donaciones");
    }

    @Test
    void marcarVencidaUnaDonacionInexistenteDevuelveNotFound() {
        when(ctx.pathParam("id")).thenReturn("404");

        assertThrows(NotFoundResponse.class, () -> controller.marcarVencida(ctx));
    }

    @Test
    void putReemplazaElBienDeLaDonacion() {
        PersonaHumana donante = guardarDonante();
        Donacion donacion = new Donacion(donante, new Bien(Subcategoria.FIDEOS, 5, "kg", "Fideos", null, null, null));
        donacionesRepository.guardar(donacion);
        when(ctx.pathParam("id")).thenReturn(donacion.getId().toString());
        when(ctx.bodyAsClass(DonacionRequestDTO.class)).thenReturn(new DonacionRequestDTO(null, "Arroz",
                List.of(new BienDTO(false, false, "ARROZ", 8, "Arroz largo fino", null, null, null))));

        controller.actualizar(ctx);

        assertEquals(Subcategoria.ARROZ, donacion.getBien().getSubcategoria());
        assertEquals(8, donacion.getBien().getCantidad());
    }

    @Test
    void putDeUnaDonacionInexistenteDevuelveNotFound() {
        when(ctx.pathParam("id")).thenReturn("404");
        when(ctx.bodyAsClass(DonacionRequestDTO.class)).thenReturn(dto(null, "ARROZ"));

        controller.actualizar(ctx);

        verify(ctx).status(HttpStatus.NOT_FOUND);
    }

    @Test
    void patchSinEstadoCambiaSoloElBien() {
        PersonaHumana donante = guardarDonante();
        Donacion donacion = new Donacion(donante, new Bien(Subcategoria.FIDEOS, 5, "kg", "Fideos", null, null, null));
        donacionesRepository.guardar(donacion);
        when(ctx.pathParam("id")).thenReturn(donacion.getId().toString());
        when(ctx.bodyAsClass(DonacionPatchDTO.class)).thenReturn(new DonacionPatchDTO(null,
                List.of(new BienDTO(false, false, "FIDEOS", 12, "Fideos", null, null, null)), null, null));

        controller.actualizarParcial(ctx);

        assertEquals(12, donacion.getBien().getCantidad());
        assertEquals(donante, donacion.getDonante());
        assertEquals(EstadoDonacion.EN_DEPOSITO, donacion.getEstado());
    }

    @Test
    void deleteEliminaLaDonacion() {
        PersonaHumana donante = guardarDonante();
        Donacion donacion = new Donacion(donante, new Bien(Subcategoria.FIDEOS, 5, "kg", "Fideos", null, null, null));
        donacionesRepository.guardar(donacion);
        when(ctx.pathParam("id")).thenReturn(donacion.getId().toString());

        controller.eliminar(ctx);

        assertTrue(donacionesRepository.obtenerTodas().isEmpty());
    }

    @Test
    void deleteDeUnaDonacionInexistenteDevuelveNotFound() {
        when(ctx.pathParam("id")).thenReturn("404");

        controller.eliminar(ctx);

        verify(ctx).status(HttpStatus.NOT_FOUND);
    }

    @Test
    void elDonanteFiltraSusDonacionesPorEstado() {
        PersonaHumana donante = guardarDonanteConCuenta();
        donacionesRepository.guardar(new Donacion(donante, new Bien(Subcategoria.FIDEOS, 5, "kg", "Fideos", null, null, null)));
        Donacion vencida = new Donacion(donante, new Bien(Subcategoria.LECHE, 10, "litros", "Leche", null, null, LocalDate.of(2026, 11, 1)));
        vencida.cambiarEstado(EstadoDonacion.VENCIDA, null);
        donacionesRepository.guardar(vencida);
        iniciarSesionComo(donante);
        when(ctx.queryParam("estado")).thenReturn("VENCIDA");

        assertEquals(1, controller.misDonaciones(ctx).get("total"));
    }

    @Test
    void elDonanteFiltraSusDonacionesPorCategoriaYSubcategoria() {
        PersonaHumana donante = guardarDonanteConCuenta();
        donacionesRepository.guardar(new Donacion(donante, new Bien(Subcategoria.FIDEOS, 5, "kg", "Fideos", null, null, null)));
        donacionesRepository.guardar(new Donacion(donante, new Bien(Subcategoria.ARROZ, 3, "kg", "Arroz", null, null, null)));
        donacionesRepository.guardar(new Donacion(donante, new Bien(Subcategoria.SILLAS, 6, "unidades", "Sillas", null, EstadoBien.USADO, null)));
        iniciarSesionComo(donante);
        when(ctx.queryParam("categoria")).thenReturn("ALIMENTOS");

        assertEquals(2, controller.misDonaciones(ctx).get("total"));

        when(ctx.queryParams("subcategoria")).thenReturn(List.of("ARROZ"));

        assertEquals(1, controller.misDonaciones(ctx).get("total"));
    }

    private PersonaHumana guardarDonanteConCuenta() {
        ContactoPorSMS contacto = new ContactoPorSMS("111");
        PersonaHumana donante = new PersonaHumana("Ana", "Perez", 35, null, "30123456", null, "Calle 123",
                List.of(contacto), contacto, new Usuario("ana@mail.com", "clave-segura", Rol.DONANTE));
        personasRepository.agregar(donante);
        return donante;
    }

    // Sin filtros: lo que no se elige en la pantalla llega vacío
    private void iniciarSesionComo(PersonaHumana donante) {
        when(ctx.sessionAttribute(SesionUsuario.USUARIO_ID)).thenReturn(donante.getUsuario().getId());
        when(ctx.queryParams("subcategoria")).thenReturn(List.of());
    }
}
