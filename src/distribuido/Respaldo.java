package distribuido;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import distribuido.nodos.NodoCoordinador;
import modelo.TasasReproduccion;

// Tolerancia a la caída del coordinador. Hay uno por computadora (por proceso), compartido
// por sus regiones y su panel.
//
// El coordinador manda SUCESION cada segundo con el día actual, los días totales, la pausa,
// las tasas y la lista ordenada de computadoras candidatas (en el orden en que se unieron).
// Si un nodo pierde al coordinador, le pregunta aquí a quién conectarse:
//   - si esta computadora es el primer candidato vivo, levanta un coordinador propio que
//     continúa desde el último día y espera solo a sus regiones locales;
//   - si no, espera a que ese candidato abra su puerto y se conecta a él.
// Todos los nodos de esta computadora reciben el mismo destino (se elige una sola vez).
public class Respaldo {
    // Identifica a esta computadora/proceso ante el coordinador.
    public static final String EQUIPO = nombreEquipo() + "-" + ProcessHandle.current().pid();
    // Cuánto se espera a que un candidato abra su puerto antes de pasar al siguiente.
    public static final long ESPERA_CANDIDATO_MS = 15_000;

    public record Destino(String host, int puerto) {}
    public record Candidato(String equipo, String host, int puerto) {}

    private final int puertoRespaldo;      // donde esta computadora abriría su coordinador
    private final AtomicInteger regionesLocales = new AtomicInteger();
    private final AtomicInteger ultimoDia = new AtomicInteger();
    private volatile Mensaje ultimaSucesion;
    private Destino actual;

    public Respaldo(Destino inicial, int puertoRespaldo) {
        this.actual = inicial;
        this.puertoRespaldo = puertoRespaldo;
    }

    public int getPuertoRespaldo() { return puertoRespaldo; }
    public void regionIniciada() { regionesLocales.incrementAndGet(); }
    public void regionTerminada() { regionesLocales.decrementAndGet(); }

    // Lo llaman los nodos al recibir SUCESION o TICK.
    public void registrarSucesion(Mensaje m) {
        ultimaSucesion = m;
        registrarDia(m.getEntero("dia"));
    }

    public void registrarDia(int dia) {
        ultimoDia.accumulateAndGet(dia, Math::max);
    }

    // Un nodo perdió la conexión con "perdido". Regresa a dónde conectarse, o null si no hay
    // cómo seguir (nunca llegó una SUCESION o ningún candidato responde).
    public synchronized Destino siguiente(Destino perdido) {
        if (!perdido.equals(actual)) {
            return actual; // otro nodo de esta computadora ya eligió al nuevo coordinador
        }
        Mensaje s = ultimaSucesion;
        if (s == null) {
            log("Se perdió al coordinador y no hay datos para continuar");
            return null;
        }
        for (Candidato c : candidatos(s)) {
            if (c.equipo().equals(EQUIPO)) {
                actual = tomarControl(s);
                return actual;
            }
            Destino d = new Destino(c.host(), c.puerto());
            log("Esperando a que " + c.equipo() + " (" + c.host() + ":" + c.puerto() + ") tome el control...");
            if (alcanzable(d)) {
                actual = d;
                return actual;
            }
            log(c.equipo() + " no respondió; pruebo con el siguiente candidato");
        }
        log("Ningún candidato puede continuar la simulación");
        return null;
    }

    // Esta computadora se vuelve el coordinador: mismos días, pausa y tasas; sigue desde el último día.
    private Destino tomarControl(Mensaje s) {
        int dia = ultimoDia.get();
        int dias = s.getEntero("dias");
        long pausa = s.getEntero("pausaMs");
        TasasReproduccion tasas = s.getMapa("tasasReproduccion") instanceof Map<?, ?> m
                ? TasasReproduccion.desdeMapa(m) : TasasReproduccion.porDefecto();
        int locales = Math.max(1, regionesLocales.get());
        log("Esta computadora toma el control de la simulación: sigue desde el día " + dia + " de " + dias
                + " con " + locales + " región(es) propia(s), puerto " + puertoRespaldo);
        NodoCoordinador nuevo = new NodoCoordinador(puertoRespaldo, dias, pausa, locales, tasas, dia, EQUIPO);
        new Thread(nuevo, "coordinador-respaldo").start();
        try {
            Thread.sleep(300); // que abra el puerto antes de que se conecten
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return new Destino("localhost", puertoRespaldo);
    }

    private static List<Candidato> candidatos(Mensaje s) {
        List<Candidato> lista = new ArrayList<>();
        if (s.getMapa("candidatos") instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof Map<?, ?> m) {
                    lista.add(new Candidato(String.valueOf(m.get("equipo")), String.valueOf(m.get("host")),
                            ((Number) m.get("puerto")).intValue()));
                }
            }
        }
        return lista;
    }

    // ¿Abre su puerto antes de ESPERA_CANDIDATO_MS? (Él también tarda en notar la caída.)
    private static boolean alcanzable(Destino d) {
        long limite = System.currentTimeMillis() + ESPERA_CANDIDATO_MS;
        while (System.currentTimeMillis() < limite) {
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress(d.host(), d.puerto()), 1000);
                return true;
            } catch (IOException e) {
                try {
                    Thread.sleep(500);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
        }
        return false;
    }

    private static String nombreEquipo() {
        try {
            return java.net.InetAddress.getLocalHost().getHostName();
        } catch (IOException e) {
            return "equipo";
        }
    }

    private static void log(String texto) {
        System.out.println(java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss.SSS"))
                + " [RESPALDO] " + texto);
    }
}
