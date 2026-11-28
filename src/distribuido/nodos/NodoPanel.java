package distribuido.nodos;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import distribuido.ConexionTCP;
import distribuido.Mensaje;
import distribuido.Respaldo;
import distribuido.TipoMensaje;
import modelo.Especie;
import visual.HistorialSimulacion;
import visual.VentanaRegion;
import visual.VentanaResultados;
import visual.VentanaTotales;

// Solo mira: recibe los STATS que reenvía el coordinador y abre una ventana por región.
// No interviene en la simulación.
public class NodoPanel extends Nodo {
    // Si el coordinador no manda la pausa entre días, las animaciones duran esto.
    private static final long PAUSA_DESCONOCIDA_MS = 700;
    private final Map<String, Map<Especie, Integer>> poblacionesPorRegion = new ConcurrentHashMap<>();
    private final Map<String, VentanaRegion> ventanas = new ConcurrentHashMap<>();
    private final HistorialSimulacion historial = new HistorialSimulacion();
    private final VentanaTotales totales = new VentanaTotales(); // general: todas las regiones

    private volatile Respaldo respaldo;

    public NodoPanel(String id, String host, int puerto) {
        super(id, host, puerto);
    }

    public void setRespaldo(Respaldo respaldo) { this.respaldo = respaldo; }

    @Override
    public void run() {
        ConexionTCP coordinador = conectarAlCoordinador();
        if (coordinador == null) return;
        iniciarVigilante();
        while (true) {
            conexiones.put(COORDINADOR, coordinador);
            ultimoMensaje = System.currentTimeMillis();
            coordinador.enviar(new Mensaje(TipoMensaje.REGISTRO, id, COORDINADOR, 0).con("rol", "PANEL"));
            log("Conectado al coordinador en " + coordinador);
            escuchar(coordinador);
            if (!activo || respaldo == null) break;
            // Se perdió al coordinador: las ventanas se quedan y se siguen llenando con el nuevo.
            Respaldo.Destino nuevo = respaldo.siguiente(new Respaldo.Destino(host, puerto));
            if (nuevo == null) break;
            host = nuevo.host();
            puerto = nuevo.puerto();
            coordinador = conectarAlCoordinador();
            if (coordinador == null) break;
        }
        log("Desconectado");
    }

    @Override
    public void procesarMensaje(Mensaje m) {
        switch (m.getTipo()) {
            case STATS -> actualizarVista(m);
            case SUCESION -> {
                if (respaldo != null) respaldo.registrarSucesion(m);
            }
            case REGIONES -> {
                // Las regiones que ya no están (p. ej. se apagó su computadora) se marcan caídas.
                List<String> activas = m.getListaTextos("regiones");
                for (Map.Entry<String, VentanaRegion> e : ventanas.entrySet()) {
                    if (!activas.contains(e.getKey())) {
                        e.getValue().marcarCaida();
                        totales.marcarCaida(e.getKey());
                    }
                }
            }
            case RECHAZADO -> {
                log("El coordinador rechazó el panel: " + m.getTexto("motivo"));
                activo = false;
                conexiones.get(COORDINADOR).cerrar();
            }
            case REGION_CAIDA -> {
                VentanaRegion v = ventanas.get(m.getTexto("region"));
                if (v != null) v.marcarCaida();
                totales.marcarCaida(m.getTexto("region"));
            }
            case METEORITO -> {
                log("¡Cae un meteorito!");
                ventanas.values().forEach(VentanaRegion::caeMeteorito);
            }
            case FIN -> {
                ventanas.values().forEach(VentanaRegion::simulacionTerminada);
                log("Fin de la simulación: abriendo resultados (las ventanas se quedan abiertas)");
                VentanaResultados.mostrar(historial);
                activo = false;
                conexiones.get(COORDINADOR).cerrar();
            }
            default -> { }
        }
    }

    public void actualizarVista(Mensaje stats) {
        String region = stats.getOrigen();
        Map<Especie, Integer> poblaciones = stats.getPoblaciones();
        poblacionesPorRegion.put(region, poblaciones);
        historial.registrar(region, stats.getDia(), new HistorialSimulacion.Muestra(poblaciones,
                stats.getEntero("biomasa"), stats.getEntero("nutrientes"), stats.getEntero("materiaMuerta"),
                stats.getEntero("llegaron"),
                stats.getNidos().values().stream().flatMap(List::stream).mapToInt(Integer::intValue).sum(),
                stats.getMuertes()));
        VentanaRegion ventana = ventanas.computeIfAbsent(region, nombre -> {
            VentanaRegion v = new VentanaRegion(nombre);
            v.setAlTerminar(this::pedirTerminar);
            v.setLocation(40 + ventanas.size() * 520, 40);
            v.mostrar();
            return v;
        });
        ventana.actualizar(poblaciones, stats.getDia());
        ventana.actualizarRecursos(stats.getEntero("biomasa"), stats.getEntero("biomasaMax"),
                stats.getEntero("nutrientes"), stats.getEntero("nutrientesMax"),
                stats.getEntero("materiaMuerta"), stats.getEntero("materiaMuertaMax"));
        ventana.actualizarNidos(stats.getNidos());
        long pausaMs = stats.getMapa("pausaMs") instanceof Number n ? n.longValue() : PAUSA_DESCONOCIDA_MS;
        ventana.actualizarDia(stats.getAnimales(), stats.getAgentes(), stats.getCadaveres(),
                stats.getEventos(), pausaMs);
        ventana.actualizarTabla(stats.getTabla(), stats.getDia());
        ventana.actualizarBuferes(stats.getBuferes());
        if (stats.getTabla() != null) {
            totales.actualizar(region, stats.getTabla(), stats.getDia());
            totales.mostrar();
        }
    }

    public void mostrar() {
        ventanas.values().forEach(VentanaRegion::mostrar);
    }

    // Botón "Terminar simulación" de cualquier ventana: lo decide el coordinador, que avisa
    // a todas las computadoras (METEORITO) y luego manda FIN.
    private void pedirTerminar() {
        ConexionTCP c = conexiones.get(COORDINADOR);
        if (c != null) c.enviar(new Mensaje(TipoMensaje.TERMINAR, id, COORDINADOR, 0));
    }

    // Uso: NodoPanel [host] [puerto]
    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";
        int puerto = args.length > 1 ? Integer.parseInt(args[1]) : 5000;
        new NodoPanel(idUnico(), host, puerto).run();
    }

    // Cada computadora puede abrir su panel: el nombre no debe repetirse en el coordinador.
    public static String idUnico() {
        String equipo;
        try {
            equipo = java.net.InetAddress.getLocalHost().getHostName();
        } catch (java.io.IOException e) {
            equipo = "equipo";
        }
        return "PANEL-" + equipo + "-" + ProcessHandle.current().pid();
    }
}
