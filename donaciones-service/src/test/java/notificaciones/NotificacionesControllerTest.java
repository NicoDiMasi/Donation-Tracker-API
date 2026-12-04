package notificaciones;

import donaciones.controller.NotificacionesController;
import donaciones.domain.donante.PersonaHumana;
import donaciones.domain.donante.RepositorioPersonas;
import donaciones.domain.donante.Rol;
import donaciones.domain.donante.Usuario;
import donaciones.domain.notificacion.ContactoPorSMS;
import donaciones.domain.notificacion.Notificacion;
import donaciones.repository.NotificacionRepository;
import donaciones.web.SesionUsuario;
import io.github.flbulgarelli.jpa.extras.test.SimplePersistenceTest;
import io.javalin.http.Context;
import io.javalin.http.NotFoundResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NotificacionesControllerTest implements SimplePersistenceTest {

    private NotificacionRepository notificaciones;
    private NotificacionesController controller;
    private Context ctx;
    private PersonaHumana ana;
    private Notificacion asignada;
    private Notificacion enCamino;

    @BeforeEach
    void setUp() {
        notificaciones = new NotificacionRepository();
        controller = new NotificacionesController(notificaciones);
        ctx = mock(Context.class, RETURNS_DEEP_STUBS);
        ana = guardarDonante("Ana", "ana@mail.com");
        asignada = new Notificacion(ana, "¡Tu donación ya tiene destino!");
        enCamino = new Notificacion(ana, "¡La donación está en camino!");
        notificaciones.guardar(asignada);
        notificaciones.guardar(enCamino);
        when(ctx.sessionAttribute(SesionUsuario.USUARIO_ID)).thenReturn(ana.getUsuario().getId());
    }

    @Test
    void marcarLeidaMarcaSoloEsaNotificacion() {
        when(ctx.pathParam("id")).thenReturn(asignada.getId().toString());

        controller.marcarLeidaDonante(ctx);

        assertTrue(asignada.isLeida());
        assertFalse(enCamino.isLeida());
        verify(ctx).redirect("/donante/notificaciones");
    }

    @Test
    void marcarTodasLeidasMarcaTodasLasDelDonante() {
        controller.marcarTodasLeidasDonante(ctx);

        assertTrue(asignada.isLeida());
        assertTrue(enCamino.isLeida());
    }

    @Test
    void unDonanteNoPuedeMarcarLaNotificacionDeOtro() {
        PersonaHumana beto = guardarDonante("Beto", "beto@mail.com");
        Notificacion deBeto = new Notificacion(beto, "¡Tu donación ya tiene destino!");
        notificaciones.guardar(deBeto);
        when(ctx.pathParam("id")).thenReturn(deBeto.getId().toString());

        assertThrows(NotFoundResponse.class, () -> controller.marcarLeidaDonante(ctx));
        assertFalse(deBeto.isLeida());
    }

    private PersonaHumana guardarDonante(String nombre, String email) {
        ContactoPorSMS contacto = new ContactoPorSMS("111");
        PersonaHumana donante = new PersonaHumana(nombre, "Perez", 35, null, "30123456", null, "Calle 123",
                List.of(contacto), contacto, new Usuario(email, "clave-segura", Rol.DONANTE));
        new RepositorioPersonas().agregar(donante);
        return donante;
    }
}
