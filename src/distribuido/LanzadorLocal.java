package distribuido;

import java.util.List;
import distribuido.nodos.ConfigRegion;
import modelo.TasasReproduccion;
import distribuido.nodos.NodoCoordinador;
import distribuido.nodos.NodoPanel;
import distribuido.nodos.NodoRegion;

// Arranca nodos dentro de esta JVM (igual se comunican por TCP).
//   lanzar          todo en esta computadora (coordinador, panel y regiones)
//   crearSimulacion esta computadora es el coordinador; además espera regiones de otras computadoras
//   unirse          esta computadora solo pone sus regiones (y su panel) en la simulación de otra
// También se puede lanzar cada nodo con su propio main (NodoCoordinador, NodoRegion, NodoPanel).
public class LanzadorLocal {

    // vecinas vacía = todas las demás regiones activas (las avisa el coordinador).
    public record DefinicionRegion(String nombre, List<String> vecinas, ConfigRegion config) {}

    public static void main(String[] args) throws InterruptedException {
        // La Pradera es fértil; en el Bosque caben pocas plantas, así que sus herbívoros migran.
        lanzar(5000, 150, 300, true, TasasReproduccion.porDefecto(), List.of(
                new DefinicionRegion("Pradera", List.of("Bosque"), ConfigRegion.porDefecto()),
                new DefinicionRegion("Bosque", List.of("Pradera"), ConfigRegion.pobre())));
    }

    // Bloquea unos cientos de ms mientras arrancan los nodos: no llamarlo desde el hilo de Swing.
    public static void lanzar(int puerto, int dias, long pausaMs, boolean conPanel, TasasReproduccion tasas,
                              List<DefinicionRegion> regiones) throws InterruptedException {
        crearSimulacion(puerto, dias, pausaMs, conPanel, tasas, regiones, 0);
    }

    // El Reloj no arranca hasta que estén conectadas las regiones locales más las remotas.
    public static void crearSimulacion(int puerto, int dias, long pausaMs, boolean conPanel, TasasReproduccion tasas,
                                       List<DefinicionRegion> regiones, int regionesRemotas)
            throws InterruptedException {
        int total = regiones.size() + regionesRemotas;
        hilo("coordinador", new NodoCoordinador(puerto, dias, pausaMs, total, tasas, 0, Respaldo.EQUIPO));
        Thread.sleep(300);
        unirse("localhost", puerto, conPanel, regiones);
    }

    // Se conecta al coordinador de otra computadora. Los días, la pausa y las tasas los decide él.
    // Si ese coordinador se cae, esta computadora puede tomar el control (ver Respaldo) usando
    // el mismo número de puerto.
    public static void unirse(String host, int puerto, boolean conPanel, List<DefinicionRegion> regiones)
            throws InterruptedException {
        Respaldo respaldo = new Respaldo(new Respaldo.Destino(host, puerto), puerto);
        if (conPanel) {
            NodoPanel panel = new NodoPanel(NodoPanel.idUnico(), host, puerto);
            panel.setRespaldo(respaldo);
            hilo("panel", panel);
            Thread.sleep(300);
        }
        for (DefinicionRegion r : regiones) {
            NodoRegion region = new NodoRegion(r.nombre(), host, puerto, r.vecinas(), r.config());
            region.setRespaldo(respaldo);
            hilo(r.nombre(), region);
        }
    }

    private static void hilo(String nombre, Runnable nodo) {
        new Thread(nodo, nombre).start();
    }
}
