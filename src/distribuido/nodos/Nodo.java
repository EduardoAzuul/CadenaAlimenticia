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
    protected final String host;
    protected final int puerto;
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

    protected void log(String texto) {
        System.out.println(LocalTime.now().format(HORA) + " [" + id + "] " + texto);
    }

    public String getId() { return id; }
}
