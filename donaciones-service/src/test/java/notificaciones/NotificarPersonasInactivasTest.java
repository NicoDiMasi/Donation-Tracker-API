package notificaciones;

import donaciones.controller.Notificador;
import donaciones.domain.donante.Genero;
import donaciones.domain.donante.Persona;
import donaciones.domain.donante.PersonaHumana;
import donaciones.domain.donante.RepositorioPersonas;
import donaciones.domain.donante.TipoDoc;
import donaciones.domain.notificacion.ContactoPorEmail;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.github.flbulgarelli.jpa.extras.test.SimplePersistenceTest;
import planificacion.NotificarPersonasInactivas;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

public class NotificarPersonasInactivasTest implements SimplePersistenceTest {

    private RepositorioPersonas repositorioPersonas;
    private PersonaHumana donanteAusente;

    @BeforeEach
    public void setUp() {
        ContactoPorEmail contactoMock = new ContactoPorEmail("notificaciones@example.org");

        donanteAusente = new PersonaHumana("Carlos Ausente", "Perez", 40, TipoDoc.DNI, "11111111", Genero.MASCULINO, "Calle 1", List.of(contactoMock), contactoMock, null);
        donanteAusente.setUltimaInteraccion(LocalDateTime.now().minusDays(25));

        PersonaHumana donanteActivo = new PersonaHumana("Ana Activa", "Lopez", 35, TipoDoc.DNI, "22222222", Genero.FEMENINO, "Calle 2", List.of(contactoMock), contactoMock, null);
        donanteActivo.setUltimaInteraccion(LocalDateTime.now().minusDays(5));

        repositorioPersonas = new RepositorioPersonas();
        repositorioPersonas.agregar(donanteAusente);
        repositorioPersonas.agregar(donanteActivo);
    }

    @Test
    public void testCrontabSimuladoDetectaInactividadYNotificaDirectamente() {
        Notificador notificador = mock(Notificador.class);

        List<Persona> historial = NotificarPersonasInactivas.notificarInactivos(repositorioPersonas, notificador);

        assertEquals(1, historial.size(), "Debe haberse generado exactamente una notificación para la persona ausente");
        verify(notificador).ausencia(donanteAusente, 20);
    }
}
