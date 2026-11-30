package logistica.db;

import io.github.flbulgarelli.jpa.extras.simple.WithSimplePersistenceUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Una transaccion por pedido HTTP: se abre antes del handler y se cierra despues.
 * Asi un pedido que escribe en dos repositorios queda todo o nada, y los
 * controllers no tienen que saber nada de transacciones.
 */
public class TransaccionPorRequest implements WithSimplePersistenceUnit {
  private static final ThreadLocal<List<Runnable>> DESPUES_DEL_COMMIT = new ThreadLocal<>();

  public void abrir() {
    this.beginTransaction();
    DESPUES_DEL_COMMIT.set(new ArrayList<>());
  }

  public static void despuesDelCommit(Runnable accion) {
    List<Runnable> acciones = DESPUES_DEL_COMMIT.get();
    if (acciones == null) {
      // Los llamados fuera del ciclo HTTP administran su propia transacción.
      accion.run();
    } else {
      acciones.add(accion);
    }
  }

  // los controllers atrapan sus excepciones y responden con un status de error,
  // asi que el status es lo que dice si el pedido salio bien
  public void cerrar(int statusCode) {
    List<Runnable> acciones = DESPUES_DEL_COMMIT.get();
    try {
      if (statusCode < 400) {
        this.commitTransaction();
      } else {
        this.rollbackTransaction();
        return;
      }
    } catch (RuntimeException e) {
      if (getTransaction().isActive()) rollbackTransaction();
      throw e;
    } finally {
      DESPUES_DEL_COMMIT.remove();
      // el hilo lo reusa Jetty para otro pedido: si el EntityManager siguiera vivo, ese pedido
      // leeria las entidades que quedaron cacheadas de este en vez de ir a la base
      this.perThreadEntityManagerAccess().dispose();
    }
    if (acciones != null) acciones.forEach(Runnable::run);
  }
}
