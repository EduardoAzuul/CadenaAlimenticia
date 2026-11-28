package distribuido.nodos;

import java.io.IOException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import distribuido.ConexionTCP;
import distribuido.Mensaje;

// Base de todos los nodos. Topología en estrella: todos se conectan al coordinador,
// y él reenvía los mensajes que van de una región a otra.
public abstract class Nodo implements Runnable {
    public static final String COORDINADOR = "COORDINADOR";
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    protected final String id;
    // Cambian si el coordinador se cae y otra computadora toma el control.
    protected volatile String host;
    protected volatile int puerto;
    // Última vez que llegó algo del coordinador (él manda SUCESION cada segundo).
    protected volatile long ultimoMensaje = System.currentTimeMillis();
    public static final long SILENCIO_MAXIMO_MS = 6000;
    protected final Map<String, ConexionTCP> conexiones = new ConcurrentHashMap<>();
    protected volatile boolean activo = true;

    protected Nodo(String id, String host, int puerto) {
        this.id = id;
        this.host = host;
        this.puerto = puerto;
    }

    public static final int INTENTOS_CONEXION = 30;
    public static final long ESPERA_ENTRE_INTENTOS_MS = 1000;

    // Cliente (región o panel): se conecta al coordinador. Reintenta un rato porque en otra
    // computadora el coordinador puede arrancar un poco después. null = no se pudo.
    protected ConexionTCP conectarAlCoordinador() {
        for (int intento = 1; activo && intento <= INTENTOS_CONEXION; intento++) {
            ConexionTCP conexion = new ConexionTCP(host, puerto);
            try {
                conexion.conectar();
                return conexion;
            } catch (IOException e) {
                if (intento == 1 || intento % 5 == 0) {
                    log("Esperando al coordinador en " + host + ":" + puerto + " (" + e.getMessage() + ")");
                }
            }
            try {
                Thread.sleep(ESPERA_ENTRE_INTENTOS_MS);
            } catch (InterruptedException e) {
                return null;
            }
        }
        log("No pude conectarme al coordinador en " + host + ":" + puerto
                + ". Revisa la IP, el puerto y el firewall de la otra computadora.");
        return null;
    }

    public boolean enviarMensaje(String destino, Mensaje mensaje) {
        ConexionTCP conexion = conexiones.get(destino);
        return conexion != null && conexion.enviar(mensaje);
    }

    public abstract void procesarMensaje(Mensaje mensaje);

    // Lee mensajes de una conexión hasta que se cierre.
    protected void escuchar(ConexionTCP conexion) {
        try {
            Mensaje m;
            while (activo && (m = conexion.recibir()) != null) {
                ultimoMensaje = System.currentTimeMillis();
                try {
                    procesarMensaje(m);
                } catch (RuntimeException e) {
                    log("Error procesando " + m.getTipo() + ": " + e);
                }
            }
        } catch (IOException e) {
            // conexión cerrada
        }
    }

    // Cliente: si el coordinador deja de hablar (la otra computadora se apagó o perdió la red,
    // y la conexión no se cierra sola), se cierra la conexión para que el nodo busque otro.
    protected void iniciarVigilante() {
        Thread t = new Thread(() -> {
            while (activo) {
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
                ConexionTCP c = conexiones.get(COORDINADOR);
                if (activo && c != null && c.estaAbierta()
                        && System.currentTimeMillis() - ultimoMensaje > SILENCIO_MAXIMO_MS) {
                    log("El coordinador no responde desde hace " + SILENCIO_MAXIMO_MS / 1000 + " s");
                    c.cerrar();
                }
            }
        }, "vigilante-" + id);
        t.setDaemon(true);
        t.start();
    }

    protected void log(String texto) {
        System.out.println(LocalTime.now().format(HORA) + " [" + id + "] " + texto);
    }

    public String getId() { return id; }
}
