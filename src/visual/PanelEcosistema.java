package visual;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.geom.Point2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import javax.swing.JPanel;
import javax.swing.Timer;
import modelo.Actividad;
import modelo.CausaMuerte;
import modelo.Especie;
import modelo.EventoVisual;
import modelo.VistaAgente;
import modelo.VistaAnimal;
import modelo.VistaCadaver;

// Dibuja un ícono por individuo con la imagen de su especie y, en los animales, de lo que
// hizo hoy. No hay coordenadas reales: cada individuo tiene un lugar fijo según su id
// (casaNormal). Cuando va a comer, cazar o descomponer se queda junto a su comida (un poco antes,
// para que se vea el cadáver), y el panel recuerda dónde quedó cada uno, aunque ya haya muerto.
//
// Cada día se anima en dos mitades (duran lo que la pausa entre días del panel inicial):
//   1a mitad: comida. La vaca camina a la planta que se come, el lobo corre a la vaca que caza,
//             el descomponedor va al cadáver, y ahí se quedan; los que migran se van en combi (o en lancha si es a otra computadora) y los que llegan se bajan de otra.
//   2a mitad: nidos. Las parejas caminan a su nido, nace la cría y sale caminando a su lugar.
// Mientras van hacia su objetivo se ve una línea punteada; al llegar salen partículas (+energía,
// hojitas, corazón, nutriente que vuela a la barra). Los cadáveres se dibujan donde vivía el
// individuo: cruz roja = cazado, gris = hambre/vejez, planta café = se secó; se desvanecen con los días.
public class PanelEcosistema extends JPanel {
    private static final int DIAMETRO = 12;
    private static final int LADO_LEYENDA = 16;
    private static final int ALTO_FILA_LEYENDA = 22;
    private static final int ALTO_BARRA = 22;
    private static final int LADO_NIDO = 34;
    // Combi de los migrantes: ancho máximo y en qué parte del día llega, arranca y se va.
    private static final int ANCHO_COMBI = 150;
    // Meteorito del botón "Terminar simulación": cae, explota y deja el cráter.
    private static final long DURACION_METEORITO_MS = 3200;
    private static final double COMBI_LLEGA = 0.15, COMBI_ARRANCA = 0.55, COMBI_SE_FUE = 0.8;
    private static final Especie[] ESPECIES_CON_NIDO = { Especie.HERBIVORO, Especie.DEPREDADOR };
    private static final Especie[] ANIMALES = { Especie.HERBIVORO, Especie.DEPREDADOR };

    // Duración de la animación de un día: esta fracción de la pausa entre días, con un tope.
    // Si la pausa es muy corta no se anima (se ve directo cómo quedó el día).
    private static final double FRACCION_DE_PAUSA = 0.9;
    private static final long DURACION_MAXIMA_MS = 4000;
    private static final long DURACION_MINIMA_MS = 120;
    // Hasta qué punto del viaje (0..1) se llega al objetivo y cuándo se empieza a regresar.
    private static final double LLEGA = 0.4;
    private static final double LLEGA_LOBO = 0.3; // el lobo corre más rápido
    private static final double REGRESA = 0.6;

    private static final Color ROJO_CAZADO = new Color(200, 30, 30);
    private static final Color CAFE_SECO = new Color(150, 100, 50);
    private static final Color ROSA = new Color(230, 70, 130);

    // ---- Datos del último día ----
    private final Map<Especie, Integer> poblaciones = new EnumMap<>(Especie.class);
    private final long semilla;
    private int biomasa = 0;
    private int biomasaMax = 0; // 0 = todavía no se sabe
    private int nutrientes = 0;
    private int nutrientesMax = 0;
    private int cadaveresContados = 0;
    private int cadaveresMax = 0; // 0 = no se conoce
    private Map<Especie, List<Integer>> criasPorNido = new EnumMap<>(Especie.class);
    private List<VistaAnimal> animales = List.of();
    private boolean hayAnimales = false;       // false = solo conteos (se dibujan por número)
    private List<VistaAgente> agentes = null;  // null = plantas/descomponedores por conteo
    private List<VistaCadaver> cadaveres = null;
    private List<EventoVisual> eventos = List.of();

    // ---- Índices de los eventos de hoy (clave = "ESPECIE#id") ----
    private final Map<String, EventoVisual> comidaPorActor = new HashMap<>();   // COMIO_PLANTA, CAZO, DESCOMPUSO
    private final Map<String, EventoVisual> nacimientos = new HashMap<>();
    private final Set<String> llegadas = new HashSet<>();
    // Orden de bajada de los que llegaron hoy, por vehículo (clave -> índice), y quiénes
    // vienen de otra computadora (en lancha; los demás en combi).
    private final Map<String, Integer> ordenLlegada = new HashMap<>();
    private final Set<String> llegaEnLancha = new HashSet<>();
    // Qué vehículos salen hoy: [0] = combi, [1] = lancha.
    private final boolean[] hayLlegada = new boolean[2], haySalida = new boolean[2];
    private final Map<String, Integer> ladoEnNido = new HashMap<>();             // -1/0/+1 junto a la pareja
    private final Set<String> aparecenHoy = new HashSet<>();                    // nuevos sin nacer en nido (brotes, etc.)
    private Set<String> vivosAyer = null;                                       // null = primer día
    // Día (contador del panel) en que se vio cada cadáver por primera vez, para desvanecerlo.
    private Map<String, Integer> diaCadaver = new HashMap<>();
    private Map<String, Integer> diaCadaverAyer = new HashMap<>();
    private int contadorDias = 0;

    // Dónde está cada individuo (centro, normalizado 0..1 dentro del área de dibujo, para que no
    // se descuadre al cambiar el tamaño de la ventana). Al nacer está en su lugar fijo; cuando va a
    // comer, cazar o descomponer se queda junto a su comida. posAyer = al empezar el día que se
    // anima, posHoy = al terminarlo. Los muertos se guardan mientras quede su cadáver.
    private Map<String, double[]> posAyer = new HashMap<>();
    private Map<String, double[]> posHoy = new HashMap<>();
    private int ultimoAltoEncabezado = 90; // del último repintado (para calcular posiciones fuera de paint)

    // ---- Animación ----
    private long inicioDia = 0;
    private long inicioMeteorito = -1; // -1 = no ha caído
    private long duracionDia = 0; // 0 = sin animar
    private final Timer animacion = new Timer(30, e -> repaint());
    private final Map<Integer, BufferedImage> iconosSecos = new HashMap<>();

    // ---- Selección (monitos interactivos) ----
    // Dónde quedó dibujado cada individuo en el último repintado, para saber a quién se le dio clic.
    private record Impacto(Especie especie, int id, double cx, double cy, double radio, String cadaver) {}
    private List<Impacto> dibujados = new ArrayList<>();
    private List<Impacto> dibujando = new ArrayList<>();
    private Integer seleccionado = null;
    private Set<Integer> resaltados = Set.of(); // los de un búfer elegido en la tabla de búferes
    private IntConsumer alSeleccionar = id -> { };            // id, o -1 si se quitó la selección
    private IntFunction<String> descripcion = id -> null;     // texto del tooltip (lo da la tabla)

    public PanelEcosistema(long semilla) {
        this.semilla = semilla;
        for (Especie e : Especie.values()) poblaciones.put(e, 0);
        setPreferredSize(new Dimension(500, 400));
        setBackground(new Color(245, 240, 225));
        setToolTipText(""); // activa getToolTipText(MouseEvent)
        MouseAdapter raton = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                Impacto i = impactoEn(e.getX(), e.getY());
                seleccionado = i == null ? null : i.id();
                repaint();
                alSeleccionar.accept(i == null ? -1 : i.id());
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                setCursor(impactoEn(e.getX(), e.getY()) != null
                        ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
            }
        };
        addMouseListener(raton);
        addMouseMotionListener(raton);
    }

    // ================= Selección =================

    public void setAlSeleccionar(IntConsumer alSeleccionar) { this.alSeleccionar = alSeleccionar; }
    public void setDescripcion(IntFunction<String> descripcion) { this.descripcion = descripcion; }

    // Lo llama la tabla al elegir una fila (null = ninguna). No avisa de regreso.
    public void setSeleccionado(Integer id) {
        seleccionado = id;
        repaint();
    }

    // Anillo azul alrededor de cada uno (los agentes de un búfer o sección crítica).
    public void setResaltados(Set<Integer> ids) {
        resaltados = Set.copyOf(ids);
        repaint();
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        Impacto i = impactoEn(e.getX(), e.getY());
        if (i == null) return null;
        String texto = descripcion.apply(i.id());
        if (texto != null) return texto;
        return i.cadaver() != null
                ? "<html><b>Cadáver #" + i.id() + "</b> (" + TablaAgentes.especie(i.especie()) + ")<br>"
                        + i.cadaver() + "</html>"
                : "<html><b>#" + i.id() + "</b> " + TablaAgentes.especie(i.especie()) + "</html>";
    }

    // El de más arriba (el último dibujado) que contiene el punto.
    private Impacto impactoEn(int x, int y) {
        for (int k = dibujados.size() - 1; k >= 0; k--) {
            Impacto i = dibujados.get(k);
            if (Math.hypot(x - i.cx(), y - i.cy()) <= i.radio()) return i;
        }
        return null;
    }

    // Dibuja el ícono de un individuo y recuerda dónde quedó.
    private void icono(Graphics2D g2, Especie especie, int id, Actividad actividad,
                       double cx, double cy, double escala, float alfa) {
        dibujarIcono(g2, especie, actividad, cx, cy, escala, alfa);
        if (escala > 0.3 && alfa > 0.3f) {
            dibujando.add(new Impacto(especie, id, cx, cy, ladoIcono(especie) * escala / 2.0 + 2, null));
        }
    }

    // Anillo alrededor del seleccionado (en su última posición dibujada), con su id.
    private void dibujarSeleccion(Graphics2D g2) {
        if (!resaltados.isEmpty()) {
            Stroke antes = g2.getStroke();
            for (Impacto i : dibujados) {
                if (!resaltados.contains(i.id())) continue;
                int r = (int) Math.round(i.radio() + 3);
                int x = (int) Math.round(i.cx()), y = (int) Math.round(i.cy());
                g2.setStroke(new BasicStroke(4f));
                g2.setColor(new Color(255, 255, 255, 200));
                g2.drawOval(x - r, y - r, 2 * r, 2 * r);
                g2.setStroke(new BasicStroke(2.5f));
                g2.setColor(new Color(40, 120, 230));
                g2.drawOval(x - r, y - r, 2 * r, 2 * r);
            }
            g2.setStroke(antes);
        }
        if (seleccionado == null) return;
        Impacto sel = null;
        for (Impacto i : dibujados) if (i.id() == seleccionado) sel = i;
        if (sel == null) return;
        int r = (int) Math.round(sel.radio() + 5);
        int x = (int) Math.round(sel.cx()), y = (int) Math.round(sel.cy());
        Stroke original = g2.getStroke();
        g2.setStroke(new BasicStroke(5f));
        g2.setColor(new Color(255, 255, 255, 220));
        g2.drawOval(x - r, y - r, 2 * r, 2 * r);
        g2.setStroke(new BasicStroke(3f));
        g2.setColor(new Color(255, 170, 0));
        g2.drawOval(x - r, y - r, 2 * r, 2 * r);
        g2.setStroke(original);
        String texto = "#" + sel.id();
        g2.setFont(getFont().deriveFont(Font.BOLD, 12f));
        int ancho = g2.getFontMetrics().stringWidth(texto);
        g2.setColor(new Color(255, 170, 0));
        g2.fillRoundRect(x - ancho / 2 - 5, y - r - 20, ancho + 10, 17, 8, 8);
        g2.setColor(Color.BLACK);
        g2.drawString(texto, x - ancho / 2, y - r - 7);
    }

    public void setPoblaciones(Map<Especie, Integer> nuevas) {
        poblaciones.putAll(nuevas);
        repaint();
    }

    public void setBiomasa(int biomasa, int biomasaMax) {
        this.biomasa = biomasa;
        this.biomasaMax = biomasaMax;
        repaint();
    }

    public void setNutrientes(int nutrientes, int nutrientesMax) {
        this.nutrientes = nutrientes;
        this.nutrientesMax = nutrientesMax;
        repaint();
    }

    public void setNidos(Map<Especie, List<Integer>> criasPorNido) {
        this.criasPorNido = new EnumMap<>(Especie.class);
        this.criasPorNido.putAll(criasPorNido);
        repaint();
    }

    public void setCadaveres(int cadaveres) {
        setCadaveres(cadaveres, cadaveresMax);
    }

    public void setCadaveres(int cadaveres, int cadaveresMax) {
        this.cadaveresContados = cadaveres;
        this.cadaveresMax = cadaveresMax;
        repaint();
    }

    // Versión vieja (solo animales): se anima como si la pausa fuera de 700 ms.
    public void setAnimales(List<VistaAnimal> nuevos) {
        setDia(nuevos, agentes, cadaveres, List.of(), 700);
    }

    // Lo llama Swing al final de cada día con todo lo que pasó. Arranca la animación del día;
    // si la del día anterior no había terminado, se salta a su final.
    public void setDia(List<VistaAnimal> nuevosAnimales, List<VistaAgente> nuevosAgentes,
                       List<VistaCadaver> nuevosCadaveres, List<EventoVisual> nuevosEventos, long pausaMs) {
        animales = List.copyOf(nuevosAnimales);
        hayAnimales = true;
        agentes = nuevosAgentes == null ? null : List.copyOf(nuevosAgentes);
        cadaveres = nuevosCadaveres == null ? null : List.copyOf(nuevosCadaveres);
        eventos = nuevosEventos == null ? List.of() : List.copyOf(nuevosEventos);
        contadorDias++;

        indexarEventos();
        emparejarEnNidos();
        marcarNuevos();
        envejecerCadaveres();
        moverAComer();

        long duracion = Math.min(DURACION_MAXIMA_MS, Math.round(pausaMs * FRACCION_DE_PAUSA));
        duracionDia = duracion < DURACION_MINIMA_MS ? 0 : duracion;
        inicioDia = System.currentTimeMillis();
        if (duracionDia > 0 && !animacion.isRunning()) {
            animacion.start();
        }
        repaint();
    }

    private static String clave(Especie especie, int id) {
        return especie.name() + "#" + id;
    }

    private void indexarEventos() {
        comidaPorActor.clear();
        nacimientos.clear();
        llegadas.clear();
        ordenLlegada.clear();
        llegaEnLancha.clear();
        java.util.Arrays.fill(hayLlegada, false);
        java.util.Arrays.fill(haySalida, false);
        int[] bajan = new int[2];
        for (EventoVisual e : eventos) {
            String k = clave(e.actor(), e.actorId());
            switch (e.tipo()) {
                case COMIO_PLANTA, CAZO, DESCOMPUSO -> comidaPorActor.put(k, e);
                case NACIO -> nacimientos.put(k, e);
                case LLEGO -> {
                    int v = e.dato() == 1 ? 1 : 0;
                    if (llegadas.add(k)) ordenLlegada.put(k, bajan[v]++);
                    if (v == 1) llegaEnLancha.add(k);
                    hayLlegada[v] = true;
                }
                case MIGRO -> haySalida[e.dato() == 1 ? 1 : 0] = true;
            }
        }
    }

    // Dos en el mismo nido: uno a la izquierda y otro a la derecha, para que se vean los dos.
    private void emparejarEnNidos() {
        ladoEnNido.clear();
        Map<String, List<VistaAnimal>> parejas = new HashMap<>();
        for (VistaAnimal a : animales) {
            if (a.nido() >= 0) {
                parejas.computeIfAbsent(a.especie() + "#" + a.nido(), k -> new ArrayList<>()).add(a);
            }
        }
        for (List<VistaAnimal> pareja : parejas.values()) {
            pareja.sort(Comparator.comparingInt(VistaAnimal::id));
            for (int i = 0; i < pareja.size(); i++) {
                int lado = pareja.size() == 1 ? 0 : (i % 2 == 0 ? -1 : 1);
                ladoEnNido.put(clave(pareja.get(i).especie(), pareja.get(i).id()), lado);
            }
        }
    }

    // Los que hoy aparecen sin haber nacido en un nido ni llegado migrando (semillas, brotes,
    // crías de descomponedor) crecen poco a poco en su lugar.
    private void marcarNuevos() {
        Set<String> vivos = new HashSet<>();
        for (VistaAnimal a : animales) vivos.add(clave(a.especie(), a.id()));
        if (agentes != null) for (VistaAgente a : agentes) vivos.add(clave(a.especie(), a.id()));
        aparecenHoy.clear();
        if (vivosAyer != null) {
            for (String k : vivos) {
                if (!vivosAyer.contains(k) && !nacimientos.containsKey(k) && !llegadas.contains(k)) {
                    aparecenHoy.add(k);
                }
            }
        }
        vivosAyer = vivos;
    }

    private void envejecerCadaveres() {
        diaCadaverAyer = diaCadaver;
        diaCadaver = new HashMap<>();
        if (cadaveres == null) return;
        for (VistaCadaver c : cadaveres) {
            String k = clave(c.especie(), c.id());
            diaCadaver.put(k, diaCadaverAyer.getOrDefault(k, contadorDias));
        }
    }

    // El que comió, cazó o descompuso hoy se queda junto a su comida: se detiene un poco antes de
    // llegar (del lado de donde venía) para que se siga viendo el cadáver o la planta.
    private void moverAComer() {
        posAyer = posHoy;
        posHoy = new HashMap<>(posAyer);
        int alto = ultimoAltoEncabezado;
        Set<String> conservar = new HashSet<>(vivosAyer == null ? Set.of() : vivosAyer);
        if (cadaveres != null) for (VistaCadaver c : cadaveres) conservar.add(clave(c.especie(), c.id()));

        for (EventoVisual e : eventos) {
            conservar.add(clave(e.actor(), e.actorId()));
            if (e.objetivo() != null) conservar.add(clave(e.objetivo(), e.objetivoId()));
            if (e.tipo() == EventoVisual.Tipo.MIGRO) continue;
            if (e.tipo() == EventoVisual.Tipo.NACIO || e.tipo() == EventoVisual.Tipo.LLEGO) {
                posHoy.remove(clave(e.actor(), e.actorId())); // queda en su lugar fijo
                continue;
            }
            if (e.objetivo() == null) continue;
            double[] desde = centroInicio(e.actor(), e.actorId(), alto);
            double[] comida = centroInicio(e.objetivo(), e.objetivoId(), alto);
            posHoy.put(clave(e.actor(), e.actorId()),
                    aNormal(e.actor(), junto(desde, comida, e.actor(), e.objetivo()), alto));
        }
        // Si a una vaca la cazaron, su cadáver queda donde el lobo la alcanzó (aunque antes hubiera comido).
        for (EventoVisual e : eventos) {
            if (e.tipo() != EventoVisual.Tipo.CAZO) continue;
            String presa = clave(e.objetivo(), e.objetivoId());
            if (posAyer.containsKey(presa)) posHoy.put(presa, posAyer.get(presa));
            else posHoy.remove(presa);
        }
        posHoy.keySet().retainAll(conservar);
    }

    // Punto donde se detiene: a un lado de la comida, en la dirección de donde venía.
    private static double[] junto(double[] desde, double[] comida, Especie actor, Especie objetivo) {
        double dx = desde[0] - comida[0], dy = desde[1] - comida[1];
        double largo = Math.hypot(dx, dy);
        if (largo < 1) { dx = -1; dy = 0; largo = 1; }
        double distancia = ladoIcono(actor) * 0.5 + ladoIcono(objetivo) * 0.35 + 4;
        return new double[] { comida[0] + dx / largo * distancia, comida[1] + dy / largo * distancia };
    }

    // ================= Posiciones =================

    private double anchoUtil(Especie especie) {
        return Math.max(1, (getWidth() > 0 ? getWidth() : getPreferredSize().width) - ladoIcono(especie));
    }

    private double altoUtil(Especie especie, int altoEncabezado) {
        int alto = getHeight() > 0 ? getHeight() : getPreferredSize().height;
        return Math.max(1, alto - altoEncabezado - ladoIcono(especie));
    }

    // Lugar fijo de cada individuo, normalizado: depende solo de su id (y de la región).
    private double[] casaNormal(Especie especie, int id) {
        // SplittableRandom mezcla la semilla: con Random, ids seguidos quedaban casi en la misma x.
        SplittableRandom rnd = new SplittableRandom(semilla * 31 + especie.ordinal() * 1_000_003L + id);
        return new double[] { rnd.nextDouble(), rnd.nextDouble() };
    }

    private double[] aPixel(Especie especie, double[] n, int altoEncabezado) {
        double mitad = ladoIcono(especie) / 2.0;
        return new double[] { n[0] * anchoUtil(especie) + mitad,
                altoEncabezado + n[1] * altoUtil(especie, altoEncabezado) + mitad };
    }

    private double[] aNormal(Especie especie, double[] p, int altoEncabezado) {
        double mitad = ladoIcono(especie) / 2.0;
        double u = (p[0] - mitad) / anchoUtil(especie);
        double v = (p[1] - mitad - altoEncabezado) / altoUtil(especie, altoEncabezado);
        return new double[] { Math.max(0, Math.min(1, u)), Math.max(0, Math.min(1, v)) };
    }

    // Centro al empezar el día que se anima.
    private double[] centroInicio(Especie especie, int id, int altoEncabezado) {
        double[] n = posAyer.get(clave(especie, id));
        return aPixel(especie, n != null ? n : casaNormal(especie, id), altoEncabezado);
    }

    // Centro al terminar el día (donde se queda; los que no se mueven, igual que al inicio).
    private double[] centro(Especie especie, int id, int altoEncabezado) {
        double[] n = posHoy.get(clave(especie, id));
        return aPixel(especie, n != null ? n : casaNormal(especie, id), altoEncabezado);
    }

    // ================= Tiempo =================

    // Botón "Terminar simulación": cae el meteorito sobre esta región (una sola vez).
    public void lanzarMeteorito() {
        if (inicioMeteorito >= 0) return;
        inicioMeteorito = System.currentTimeMillis();
        if (!animacion.isRunning()) animacion.start();
    }

    // -1 = no ha caído; 0..1 = cayendo/explotando; 1 = ya quedó el cráter.
    private double avanceMeteorito() {
        if (inicioMeteorito < 0) return -1;
        return Math.min(1, (double) (System.currentTimeMillis() - inicioMeteorito) / DURACION_METEORITO_MS);
    }

    // Avance del día: 0 = recién llegó, 1 = terminó la animación.
    private double avanceDia() {
        if (duracionDia <= 0) return 1;
        return Math.min(1, (double) (System.currentTimeMillis() - inicioDia) / duracionDia);
    }

    private static double tramo(double t, double desde, double hasta) {
        if (t <= desde) return 0;
        if (t >= hasta) return 1;
        return (t - desde) / (hasta - desde);
    }

    // Ida, un rato en el objetivo, y regreso. 0 = en su lugar, 1 = en el objetivo.
    private static double idaYVuelta(double f, double llega, double regresa) {
        if (f < llega) return suave(f / llega);
        if (f < regresa) return 1;
        return 1 - suave((f - regresa) / (1 - regresa));
    }

    // Arranca y frena despacio (en vez de moverse a velocidad constante).
    private static double suave(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    private static double[] mezclar(double[] a, double[] b, double p) {
        return new double[] { a[0] + (b[0] - a[0]) * p, a[1] + (b[1] - a[1]) * p };
    }

    // ================= Dibujo =================

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        int altoLeyenda = dibujarLeyenda(g2, false);
        int altoEncabezado = altoLeyenda + 2 * ALTO_BARRA;
        ultimoAltoEncabezado = altoEncabezado;
        dibujando = new ArrayList<>();
        double t = avanceDia();
        double f1 = tramo(t, 0, 0.5);   // comida, migraciones
        double f2 = tramo(t, 0.5, 1);   // nidos

        Map<Especie, List<Rectangle>> nidos = rectangulosNidos(altoEncabezado);
        dibujarNidos(g2, nidos);

        if (cadaveres != null) {
            dibujarCadaveres(g2, altoEncabezado, f1);
        } else {
            dibujarCadaveresPorConteo(g2, altoEncabezado);
        }

        if (agentes != null) {
            dibujarPlantas(g2, altoEncabezado, t, f1);
            dibujarDescomponedores(g2, altoEncabezado, t, f1);
        } else {
            dibujarPorConteo(g2, Especie.PLANTA, altoEncabezado);
            dibujarPorConteo(g2, Especie.DESCOMPONEDOR, altoEncabezado);
        }

        if (hayAnimales) {
            dibujarPresas(g2, altoEncabezado, f1);
            dibujarAnimales(g2, altoEncabezado, nidos, t, f1, f2);
            dibujarMigrantes(g2, altoEncabezado, t, f1);
        } else {
            dibujarPorConteo(g2, Especie.HERBIVORO, altoEncabezado);
            dibujarPorConteo(g2, Especie.DEPREDADOR, altoEncabezado);
        }

        dibujarParticulas(g2, altoEncabezado, altoLeyenda, nidos, f1, f2);
        dibujados = dibujando;
        dibujarSeleccion(g2);

        dibujarLeyenda(g2, true);
        dibujarBarra(g2, altoLeyenda, "Biomasa", biomasa, biomasaMax, ColoresEspecie.BIOMASA);
        dibujarBarra(g2, altoLeyenda + ALTO_BARRA, "Nutrientes", nutrientes, nutrientesMax, ColoresEspecie.NUTRIENTES);
        double m = avanceMeteorito();
        if (m >= 0) dibujarMeteorito(g2, altoEncabezado, m);

        if (t >= 1 && (m < 0 || m >= 1) && animacion.isRunning()) {
            animacion.stop();
        }
    }

    // Animales más grandes que plantas y descomponedores.
    private static int ladoIcono(Especie especie) {
        return switch (especie) {
            case PLANTA -> 26;
            case DESCOMPONEDOR -> 28;
            case HERBIVORO -> 42;
            case DEPREDADOR -> 46;
        };
    }

    // ---- Cadáveres ----

    private void dibujarCadaveres(Graphics2D g2, int altoEncabezado, double f1) {
        for (VistaCadaver c : cadaveres) {
            int edad = contadorDias - diaCadaver.getOrDefault(clave(c.especie(), c.id()), contadorDias);
            float alfa = (float) Math.max(0.35, 1 - 0.12 * edad);
            dibujarCadaver(g2, c.especie(), c.id(), c.causa(), altoEncabezado, alfa);
        }
        // Los que un descomponedor se comió hoy: se desvanecen cuando llega.
        for (EventoVisual e : eventos) {
            if (e.tipo() != EventoVisual.Tipo.DESCOMPUSO || e.objetivo() == null) continue;
            String k = clave(e.objetivo(), e.objetivoId());
            int edad = contadorDias - 1 - diaCadaverAyer.getOrDefault(k, contadorDias - 1);
            double base = Math.max(0.35, 1 - 0.12 * edad);
            float alfa = (float) (base * (1 - tramo(f1, LLEGA, REGRESA)));
            if (alfa > 0.01f) {
                dibujarCadaver(g2, e.objetivo(), e.objetivoId(), causaDe(e.dato()), altoEncabezado, alfa);
            }
        }
        // Los que un lobo cazó hoy: el cadáver todavía no existe en la región (se deja al día
        // siguiente), pero se dibuja la cruz roja en cuanto el lobo llega.
        for (EventoVisual e : eventos) {
            if (e.tipo() == EventoVisual.Tipo.CAZO && f1 >= LLEGA_LOBO) {
                float alfa = (float) tramo(f1, LLEGA_LOBO, LLEGA_LOBO + 0.1);
                dibujarCadaver(g2, e.objetivo(), e.objetivoId(), CausaMuerte.CAZADO, altoEncabezado, alfa);
            }
        }
    }

    private static CausaMuerte causaDe(int ordinal) {
        CausaMuerte[] causas = CausaMuerte.values();
        return ordinal >= 0 && ordinal < causas.length ? causas[ordinal] : CausaMuerte.OTRA;
    }

    // Planta seca: el pasto en café. Animal: cruz roja si lo cazaron, gris si no.
    private void dibujarCadaver(Graphics2D g2, Especie especie, int id, CausaMuerte causa,
                                int altoEncabezado, float alfa) {
        double[] c = centro(especie, id, altoEncabezado);
        dibujando.add(new Impacto(especie, id, c[0], c[1], ladoIcono(especie) / 2.0,
                causa == null ? "Murió" : causa.nombre()));
        Composite original = g2.getComposite();
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, Math.min(1, alfa))));
        if (especie == Especie.PLANTA) {
            int lado = ladoIcono(especie);
            BufferedImage seco = iconoSeco(lado);
            if (seco != null) {
                g2.drawImage(seco, (int) (c[0] - lado / 2.0), (int) (c[1] - lado / 2.0), null);
            } else {
                g2.setColor(CAFE_SECO);
                g2.fillOval((int) c[0] - DIAMETRO / 2, (int) c[1] - DIAMETRO / 2, DIAMETRO, DIAMETRO);
            }
        } else {
            boolean cazado = causa == CausaMuerte.CAZADO;
            int t = especie == Especie.DESCOMPONEDOR ? DIAMETRO - 4 : (cazado ? DIAMETRO + 4 : DIAMETRO);
            dibujarCruz(g2, (int) c[0] - t / 2, (int) c[1] - t / 2, t,
                    cazado ? ROJO_CAZADO : ColoresEspecie.CADAVER, cazado ? 3.5f : 2.5f);
        }
        g2.setComposite(original);
    }

    private static void dibujarCruz(Graphics2D g2, int x, int y, int t, Color color, float grosor) {
        Stroke original = g2.getStroke();
        g2.setColor(color);
        g2.setStroke(new BasicStroke(grosor, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.drawLine(x, y, x + t, y + t);
        g2.drawLine(x + t, y, x, y + t);
        g2.setStroke(original);
    }

    // El ícono del pasto teñido de café (planta seca). Se calcula una vez por tamaño.
    private BufferedImage iconoSeco(int lado) {
        if (iconosSecos.containsKey(lado)) return iconosSecos.get(lado);
        BufferedImage verde = ImagenesEspecie.icono(Especie.PLANTA, Actividad.DESCANSA, lado);
        BufferedImage seco = null;
        if (verde != null) {
            seco = new BufferedImage(verde.getWidth(), verde.getHeight(), BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < verde.getHeight(); y++) {
                for (int x = 0; x < verde.getWidth(); x++) {
                    int argb = verde.getRGB(x, y);
                    int a = argb >>> 24;
                    int gris = (((argb >> 16) & 255) + ((argb >> 8) & 255) + (argb & 255)) / 3;
                    int r = (int) (CAFE_SECO.getRed() * 0.6 + gris * 0.4);
                    int gg = (int) (CAFE_SECO.getGreen() * 0.6 + gris * 0.4);
                    int b = (int) (CAFE_SECO.getBlue() * 0.6 + gris * 0.4);
                    seco.setRGB(x, y, (a << 24) | (r << 16) | (gg << 8) | b);
                }
            }
        }
        iconosSecos.put(lado, seco);
        return seco;
    }

    // Sin lista de cadáveres: crucecitas grises al azar.
    private void dibujarCadaveresPorConteo(Graphics2D g2, int altoEncabezado) {
        Random rnd = new Random(semilla * 31 + 99);
        int ancho = Math.max(1, getWidth() - DIAMETRO);
        int alto = Math.max(1, getHeight() - altoEncabezado - DIAMETRO);
        for (int i = 0; i < cadaveresContados; i++) {
            int x = rnd.nextInt(ancho);
            int y = altoEncabezado + rnd.nextInt(alto);
            dibujarCruz(g2, x, y, DIAMETRO - 2, ColoresEspecie.CADAVER, 2.5f);
        }
    }

    // ---- Plantas y descomponedores ----

    private void dibujarPlantas(Graphics2D g2, int altoEncabezado, double t, double f1) {
        for (VistaAgente a : agentes) {
            if (a.especie() != Especie.PLANTA) continue;
            double escala = aparecenHoy.contains(clave(a.especie(), a.id())) ? suave(t) : 1;
            double[] c = centro(a.especie(), a.id(), altoEncabezado);
            icono(g2, a.especie(), a.id(), Actividad.DESCANSA, c[0], c[1], escala, 1f);
        }
        // Las que se comieron hoy: siguen ahí hasta que llega la vaca y luego se encogen.
        for (EventoVisual e : eventos) {
            if (e.tipo() != EventoVisual.Tipo.COMIO_PLANTA) continue;
            double escala = 1 - suave(tramo(f1, LLEGA, REGRESA));
            if (escala <= 0.01) continue;
            double[] c = centro(Especie.PLANTA, e.objetivoId(), altoEncabezado);
            icono(g2, Especie.PLANTA, e.objetivoId(), Actividad.DESCANSA, c[0], c[1], escala, 1f);
        }
    }

    private void dibujarDescomponedores(Graphics2D g2, int altoEncabezado, double t, double f1) {
        List<Runnable> encima = new ArrayList<>();
        for (VistaAgente a : agentes) {
            if (a.especie() != Especie.DESCOMPONEDOR) continue;
            String k = clave(a.especie(), a.id());
            double[] casa = centro(a.especie(), a.id(), altoEncabezado);
            EventoVisual comida = comidaPorActor.get(k);
            if (comida != null && comida.objetivo() != null) {
                double[] destino = centro(comida.objetivo(), comida.objetivoId(), altoEncabezado);
                double[] desde = centroInicio(a.especie(), a.id(), altoEncabezado);
                double[] pos = mezclar(desde, casa, suave(f1 / LLEGA));
                encima.add(() -> {
                    dibujarLineaObjetivo(g2, a.especie(), pos, destino, f1, LLEGA);
                    icono(g2, a.especie(), a.id(), Actividad.DESCANSA, pos[0], pos[1], 1, 1f);
                });
                continue;
            }
            double escala = aparecenHoy.contains(k) ? suave(t) : 1;
            icono(g2, a.especie(), a.id(), Actividad.DESCANSA, casa[0], casa[1], escala, 1f);
        }
        encima.forEach(Runnable::run);
    }

    // ---- Animales ----

    // Las vacas que cazaron hoy ya no están vivas: se dibujan en su lugar hasta que llega el lobo.
    private void dibujarPresas(Graphics2D g2, int altoEncabezado, double f1) {
        for (EventoVisual e : eventos) {
            if (e.tipo() != EventoVisual.Tipo.CAZO) continue;
            float alfa = (float) (1 - tramo(f1, LLEGA_LOBO, LLEGA_LOBO + 0.1));
            if (alfa <= 0.01f) continue;
            double[] c = centro(e.objetivo(), e.objetivoId(), altoEncabezado);
            icono(g2, e.objetivo(), e.objetivoId(), Actividad.DESCANSA, c[0], c[1], 1, alfa);
        }
    }

    // Cada animal en su lugar, o yendo a comer / al nido / saliendo del nido / llegando de otra región.
    // Los que se mueven se dibujan al final, encima de los demás.
    private void dibujarAnimales(Graphics2D g2, int altoEncabezado, Map<Especie, List<Rectangle>> nidos,
                                 double t, double f1, double f2) {
        List<Runnable> encima = new ArrayList<>();
        for (Especie especie : ANIMALES) {
            for (VistaAnimal a : animales) {
                if (a.especie() != especie) continue;
                String k = clave(especie, a.id());
                double[] casa = centro(especie, a.id(), altoEncabezado);

                // Nació hoy en un nido: aparece en el nido y camina a su lugar.
                EventoVisual nacio = nacimientos.get(k);
                if (nacio != null) {
                    Rectangle r = nido(nidos, especie, nacio.dato());
                    if (f2 < 0.45) continue; // todavía no nace
                    double escala = suave(tramo(f2, 0.45, 0.6));
                    double[] enNido = r == null ? casa : new double[] { r.getCenterX(), r.getCenterY() };
                    double[] pos = mezclar(enNido, casa, suave(tramo(f2, 0.6, 1)));
                    encima.add(() -> icono(g2, especie, a.id(), Actividad.NACE, pos[0], pos[1], escala, 1f));
                    continue;
                }

                // Llegó de otra región: se baja de la combi (o de la lancha si venía de otra
                // computadora) y camina a su lugar. Sin la imagen, entra por el borde más cercano.
                boolean enLancha = llegaEnLancha.contains(k);
                if (llegadas.contains(k) && hayVehiculo(enLancha)) {
                    double f = bajada(ordenLlegada.getOrDefault(k, 0), t);
                    if (f <= 0) continue; // todavía viene en el vehículo
                    double[] pos = mezclar(puertaVehiculo(false, enLancha, altoEncabezado), casa, suave(f));
                    double escala = 0.5 + 0.5 * tramo(f, 0, 0.15);
                    encima.add(() -> icono(g2, especie, a.id(), a.actividad(), pos[0], pos[1], escala, 1f));
                    continue;
                }
                if (llegadas.contains(k)) {
                    double[] borde = bordeCercano(casa, ladoIcono(especie), altoEncabezado);
                    double[] pos = mezclar(borde, casa, suave(f1));
                    encima.add(() -> icono(g2, especie, a.id(), a.actividad(), pos[0], pos[1], 1, 1f));
                    continue;
                }

                // Comió o cazó: va a su comida y se queda junto a ella (1a mitad).
                // "casa" ya es donde se queda; sale de donde estaba ayer.
                EventoVisual comida = comidaPorActor.get(k);
                if (comida != null && t < 0.5 && comida.objetivo() != null) {
                    double llega = especie == Especie.DEPREDADOR ? LLEGA_LOBO : LLEGA;
                    double[] destino = centro(comida.objetivo(), comida.objetivoId(), altoEncabezado);
                    double[] desde = centroInicio(especie, a.id(), altoEncabezado);
                    double[] pos = mezclar(desde, casa, suave(f1 / llega));
                    encima.add(() -> {
                        dibujarLineaObjetivo(g2, especie, pos, destino, f1, llega);
                        icono(g2, especie, a.id(), Actividad.COME, pos[0], pos[1], 1, 1f);
                    });
                    continue;
                }

                // Se reprodujo: va al nido con su pareja y regresa (2a mitad).
                Rectangle r = nido(nidos, especie, a.nido());
                if (r != null && t >= 0.5) {
                    int lado = ladoIcono(especie);
                    double[] enNido = { r.getCenterX() + ladoEnNido.getOrDefault(k, 0) * lado * 0.4, r.getCenterY() };
                    double[] pos = mezclar(casa, enNido, idaYVuelta(f2, LLEGA, REGRESA));
                    encima.add(() -> icono(g2, especie, a.id(), Actividad.REPRODUCE, pos[0], pos[1], 1, 1f));
                    continue;
                }

                double escala = aparecenHoy.contains(k) ? suave(t) : 1;
                icono(g2, especie, a.id(), a.actividad(), casa[0], casa[1], escala, 1f);
            }
        }
        encima.forEach(Runnable::run);
    }

    // Migraciones en vehículo: combi (Assets/Combi.png) entre regiones de esta computadora y
    // lancha (Assets/Lancha.png) con regiones de otra computadora. Todos entran por la
    // izquierda, se paran y se van por la derecha:
    //   - los de salida, abajo: los que se van hoy caminan a la puerta y se suben;
    //   - los de llegada, arriba: los que llegaron hoy se bajan y caminan a su lugar
    //     (eso se dibuja en dibujarAnimales, con puertaVehiculo y bajada).
    // Si falta la imagen, esos migrantes caminan al borde más cercano y salen como antes.
    private void dibujarMigrantes(Graphics2D g2, int altoEncabezado, double t, double f1) {
        List<List<EventoVisual>> migrantes = List.of(new ArrayList<>(), new ArrayList<>());
        for (EventoVisual e : eventos) {
            if (e.tipo() == EventoVisual.Tipo.MIGRO) migrantes.get(e.dato() == 1 ? 1 : 0).add(e);
        }
        for (int v = 0; v < 2; v++) {
            boolean lancha = v == 1;
            if (hayVehiculo(lancha)) continue;
            for (EventoVisual e : migrantes.get(v)) {
                if (f1 >= 1) break;
                double[] casa = centro(e.actor(), e.actorId(), altoEncabezado);
                double[] borde = bordeCercano(casa, ladoIcono(e.actor()), altoEncabezado);
                double[] pos = mezclar(casa, borde, suave(f1));
                float alfa = (float) (1 - tramo(f1, 0.7, 1));
                icono(g2, e.actor(), e.actorId(), Actividad.DESCANSA, pos[0], pos[1], 1, alfa);
            }
        }
        if (t >= COMBI_SE_FUE) return;

        for (int v = 0; v < 2; v++) {
            boolean lancha = v == 1;
            if (!hayLlegada[v] || !hayVehiculo(lancha)) continue;
            int n = 0;
            for (String k : llegadas) if (llegaEnLancha.contains(k) == lancha) n++;
            dibujarVehiculo(g2, false, lancha, altoEncabezado, t,
                    (lancha ? "De otra computadora: " : "Llegaron: ") + n);
        }
        for (int v = 0; v < 2; v++) {
            boolean lancha = v == 1;
            List<EventoVisual> lista = migrantes.get(v);
            if (lista.isEmpty() || !hayVehiculo(lancha)) continue;
            // Primero los que caminan (quedan detrás del vehículo al subirse).
            double[] puerta = puertaVehiculo(true, lancha, altoEncabezado);
            int aBordo = 0;
            for (int i = 0; i < lista.size(); i++) {
                EventoVisual e = lista.get(i);
                double f = subida(i, t);
                if (f >= 0.85) aBordo++;
                if (f >= 1) continue;
                double[] casa = centro(e.actor(), e.actorId(), altoEncabezado);
                double[] pos = mezclar(casa, puerta, suave(f));
                double escala = 1 - 0.5 * tramo(f, 0.8, 1);
                float alfa = (float) (1 - tramo(f, 0.85, 1));
                icono(g2, e.actor(), e.actorId(), Actividad.DESCANSA, pos[0], pos[1], escala, alfa);
            }
            String letrero = aBordo == 0 ? null : (lancha ? "A otra computadora: " : "Migrando: ") + aBordo;
            dibujarVehiculo(g2, true, lancha, altoEncabezado, t, letrero);
        }
    }

    private BufferedImage vehiculo(boolean lancha) {
        int ancho = anchoVehiculo(lancha);
        return lancha ? ImagenesEspecie.lancha(ancho) : ImagenesEspecie.combi(ancho);
    }

    private boolean hayVehiculo(boolean lancha) {
        return vehiculo(lancha) != null;
    }

    // La lancha es casi cuadrada: un poco más angosta para que no se vea enorme.
    private int anchoVehiculo(boolean lancha) {
        int combi = Math.max(60, Math.min(ANCHO_COMBI, getWidth() / 4));
        return lancha ? combi * 4 / 5 : combi;
    }

    // Dónde se para cada vehículo: los de salida abajo, los de llegada arriba (bajo el
    // encabezado). Si ese día van combi y lancha en la misma fila, se reparten la fila.
    private double[] paradaVehiculo(boolean salida, boolean lancha, int altoEncabezado) {
        BufferedImage img = vehiculo(lancha);
        int alto = img == null ? 0 : img.getHeight();
        boolean[] fila = salida ? haySalida : hayLlegada;
        double x = fila[0] && fila[1] ? (lancha ? 0.72 : 0.3) : (salida ? 0.45 : 0.55);
        return salida
                ? new double[] { getWidth() * x, getHeight() - alto / 2.0 - 6 }
                : new double[] { getWidth() * x, altoEncabezado + alto / 2.0 + 4 };
    }

    // La puerta lateral de la combi queda como a un tercio del frente hacia atrás;
    // en la lancha suben por la cubierta, a media eslora.
    private double[] puertaVehiculo(boolean salida, boolean lancha, int altoEncabezado) {
        double[] p = paradaVehiculo(salida, lancha, altoEncabezado);
        BufferedImage img = vehiculo(lancha);
        int alto = img == null ? 0 : img.getHeight();
        int ancho = anchoVehiculo(lancha);
        return lancha
                ? new double[] { p[0] - ancho * 0.08, p[1] - alto * 0.02 }
                : new double[] { p[0] - ancho * 0.12, p[1] + alto * 0.05 };
    }

    // Entra frenando, se para y arranca acelerando; con un letrero (arriba el de salida,
    // abajo el de llegada para no tapar el encabezado). La combi lleva sombra y brinca un poco;
    // la lancha va sobre agua, se mece y deja estela al moverse.
    private void dibujarVehiculo(Graphics2D g2, boolean salida, boolean lancha, int altoEncabezado,
                                 double t, String letrero) {
        BufferedImage img = vehiculo(lancha);
        int ancho = img.getWidth(), alto = img.getHeight();
        double[] parada = paradaVehiculo(salida, lancha, altoEncabezado);
        double x;
        if (t < COMBI_LLEGA) {
            x = -ancho / 2.0 + (parada[0] + ancho / 2.0) * suave(t / COMBI_LLEGA);
        } else if (t < COMBI_ARRANCA) {
            x = parada[0];
        } else {
            double p = tramo(t, COMBI_ARRANCA, COMBI_SE_FUE);
            x = parada[0] + (getWidth() + ancho / 2.0 - parada[0]) * p * p;
        }
        boolean enMovimiento = t < COMBI_LLEGA || t >= COMBI_ARRANCA;
        double brinco = lancha ? Math.sin(t * 40) * 2.5
                : enMovimiento ? Math.abs(Math.sin(t * 90)) * 2 : 0;
        int ix = (int) Math.round(x - ancho / 2.0);
        int iy = (int) Math.round(parada[1] - alto / 2.0 - brinco);
        int base = (int) Math.round(parada[1] + alto / 2.0);
        if (lancha) {
            Stroke antes = g2.getStroke();
            g2.setColor(new Color(90, 160, 220, 150));
            g2.fillOval(ix - ancho / 8, base - 16, ancho * 5 / 4, 18);
            g2.setColor(new Color(255, 255, 255, 190));
            g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (int i = 0; i < 3; i++) {
                int ox = ix + ancho / 8 + i * ancho / 4 + (int) Math.round(Math.sin(t * 30 + i) * 3);
                g2.drawArc(ox, base - 12, ancho / 6, 6, 0, 180);
            }
            if (enMovimiento) { // estela detrás (a la izquierda)
                for (int i = 1; i <= 3; i++) {
                    g2.drawLine(ix - i * 10, base - 8 + i * 2, ix - i * 10 - 14, base - 8 + i * 2);
                }
            }
            g2.setStroke(antes);
        } else {
            g2.setColor(new Color(0, 0, 0, 60));
            g2.fillOval(ix + ancho / 12, iy + alto - 8, ancho * 5 / 6, 10);
        }
        g2.drawImage(img, ix, iy, null);

        if (letrero == null) return;
        g2.setFont(getFont().deriveFont(Font.BOLD, 11f));
        int tw = g2.getFontMetrics().stringWidth(letrero);
        int bx = ix + (ancho - tw) / 2 - 5;
        int by = salida ? iy - 18 : iy + alto + 2;
        g2.setColor(new Color(255, 255, 255, 220));
        g2.fillRoundRect(bx, by, tw + 10, 16, 8, 8);
        g2.setColor(lancha ? new Color(30, 80, 160) : new Color(40, 90, 110));
        g2.drawRoundRect(bx, by, tw + 10, 16, 8, 8);
        g2.drawString(letrero, bx + 5, by + 12);
    }

    // El meteorito entra por arriba a la derecha y cae al centro (0-0.4), destello y onda
    // expansiva (0.4-0.8), y queda el cráter ardiendo con la región oscurecida y un letrero.
    private void dibujarMeteorito(Graphics2D g2, int altoEncabezado, double m) {
        int w = getWidth(), h = getHeight();
        double ix = w * 0.5, iy = altoEncabezado + (h - altoEncabezado) * 0.55;
        double cae = tramo(m, 0, 0.4);
        double impacto = tramo(m, 0.4, 1);
        Composite antes = g2.getComposite();
        Stroke trazo = g2.getStroke();

        // Región quemada (se oscurece después del impacto).
        if (m >= 0.4) {
            float oscuro = (float) (0.5 * tramo(m, 0.42, 0.8));
            g2.setColor(new Color(50, 15, 5, Math.round(oscuro * 255)));
            g2.fillRect(0, altoEncabezado, w, h - altoEncabezado);

            // Cráter con brillo de fuego que parpadea.
            double rc = Math.min(w, h - altoEncabezado) * 0.22 * suave(tramo(m, 0.4, 0.55));
            if (rc > 1) {
                float parpadeo = (float) (0.75 + 0.25 * Math.sin(System.currentTimeMillis() / 90.0));
                float r = (float) (rc * 2.2);
                g2.setPaint(new RadialGradientPaint(new Point2D.Double(ix, iy), r, new float[] { 0f, 0.45f, 1f },
                        new Color[] { new Color(255, 170, 40, Math.round(200 * parpadeo)),
                                new Color(230, 80, 20, Math.round(110 * parpadeo)), new Color(200, 40, 0, 0) },
                        MultipleGradientPaint.CycleMethod.NO_CYCLE));
                g2.fill(new java.awt.geom.Ellipse2D.Double(ix - r, iy - r * 0.6, 2 * r, 1.2 * r));
                g2.setColor(new Color(45, 30, 25));
                g2.fill(new java.awt.geom.Ellipse2D.Double(ix - rc, iy - rc * 0.45, 2 * rc, 0.9 * rc));
                g2.setColor(new Color(255, 120, 30, 220));
                g2.setStroke(new BasicStroke(3f));
                g2.draw(new java.awt.geom.Ellipse2D.Double(ix - rc, iy - rc * 0.45, 2 * rc, 0.9 * rc));
            }

            // Onda expansiva.
            double onda = tramo(m, 0.4, 0.8);
            if (onda > 0 && onda < 1) {
                double ro = Math.hypot(w, h) * suave(onda);
                g2.setColor(new Color(255, 150, 40, (int) Math.round(200 * (1 - onda))));
                g2.setStroke(new BasicStroke((float) (14 * (1 - onda) + 2)));
                g2.draw(new java.awt.geom.Ellipse2D.Double(ix - ro, iy - ro * 0.7, 2 * ro, 1.4 * ro));
            }

            // Chispas y piedras que salen volando.
            double vuelo = tramo(m, 0.4, 0.95);
            if (vuelo > 0 && vuelo < 1) {
                SplittableRandom rnd = new SplittableRandom(semilla);
                for (int i = 0; i < 40; i++) {
                    double ang = rnd.nextDouble(Math.PI * 2);
                    double vel = rnd.nextDouble(0.25, 0.7) * Math.max(w, h);
                    double px = ix + Math.cos(ang) * vel * vuelo;
                    double py = iy + Math.sin(ang) * vel * vuelo * 0.7 + 120 * vuelo * vuelo;
                    int tam = 3 + rnd.nextInt(5);
                    g2.setColor(i % 3 == 0 ? new Color(70, 50, 40, (int) (230 * (1 - vuelo)))
                            : new Color(255, 140 + rnd.nextInt(100), 30, (int) (230 * (1 - vuelo))));
                    g2.fillOval((int) px - tam / 2, (int) py - tam / 2, tam, tam);
                }
            }

            // Destello.
            float destello = (float) (1 - tramo(m, 0.4, 0.58));
            if (destello > 0) {
                g2.setColor(new Color(255, 245, 210, Math.round(230 * destello)));
                g2.fillRect(0, 0, w, h);
            }
        }

        // La roca cayendo (la imagen tiene la roca abajo a la izquierda y la cola arriba a la derecha).
        if (cae < 1) {
            int ancho = Math.max(120, (int) (w * 0.5));
            BufferedImage roca = ImagenesEspecie.meteorito(ancho);
            double p = cae * cae; // acelera
            double rx = (w * 1.1) + (ix - w * 1.1) * p;
            double ry = (altoEncabezado - h * 0.35) + (iy - (altoEncabezado - h * 0.35)) * p;
            if (roca != null) {
                g2.drawImage(roca, (int) Math.round(rx - roca.getWidth() * 0.12),
                        (int) Math.round(ry - roca.getHeight() * 0.85), null);
            } else {
                g2.setColor(new Color(240, 110, 30));
                g2.fillOval((int) rx - 25, (int) ry - 25, 50, 50);
            }
        }

        // Letrero final.
        float letrero = (float) tramo(m, 0.6, 0.85);
        if (letrero > 0) {
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, letrero));
            String[] lineas = { "¡Cayó un meteorito!", "Simulación terminada" };
            float[] tamanos = { 22f, 15f };
            int y = altoEncabezado + 34;
            for (int i = 0; i < lineas.length; i++) {
                g2.setFont(getFont().deriveFont(Font.BOLD, tamanos[i]));
                int tw = g2.getFontMetrics().stringWidth(lineas[i]);
                int x = (w - tw) / 2;
                g2.setColor(new Color(40, 10, 0, 200));
                for (int dx = -2; dx <= 2; dx += 2) for (int dy = -2; dy <= 2; dy += 2) {
                    g2.drawString(lineas[i], x + dx, y + dy);
                }
                g2.setColor(i == 0 ? new Color(255, 200, 80) : Color.WHITE);
                g2.drawString(lineas[i], x, y);
                y += (int) (tamanos[i] + 10);
            }
        }
        g2.setComposite(antes);
        g2.setStroke(trazo);
    }

    // Avance del i-ésimo migrante hacia la puerta (0 = en su lugar, 1 = arriba). Salen un poco
    // desfasados para no caminar todos juntos, y todos suben antes de que arranque la combi.
    private static double subida(int i, double t) {
        double desfase = (i % 6) * 0.025;
        return tramo(t, COMBI_LLEGA * 0.6 + desfase, COMBI_ARRANCA - 0.165 + desfase);
    }

    // Avance del i-ésimo que llegó, de la puerta de la combi a su lugar (0 = sigue arriba).
    // Se bajan ya parada la combi, uno tras otro.
    private static double bajada(int i, double t) {
        double desfase = (i % 6) * 0.025;
        return tramo(t, COMBI_LLEGA + desfase, COMBI_LLEGA + 0.3 + desfase);
    }

    private static Rectangle nido(Map<Especie, List<Rectangle>> nidos, Especie especie, int indice) {
        List<Rectangle> deEspecie = nidos.getOrDefault(especie, List.of());
        return indice >= 0 && indice < deEspecie.size() ? deEspecie.get(indice) : null;
    }

    // Punto justo afuera del borde (izq., der., arriba bajo el encabezado, abajo) más cercano.
    private double[] bordeCercano(double[] c, int lado, int altoEncabezado) {
        double izq = c[0], der = getWidth() - c[0];
        double arriba = c[1] - altoEncabezado, abajo = getHeight() - c[1];
        double min = Math.min(Math.min(izq, der), Math.min(arriba, abajo));
        if (min == izq) return new double[] { -lado, c[1] };
        if (min == der) return new double[] { getWidth() + lado, c[1] };
        if (min == arriba) return new double[] { c[0], altoEncabezado - lado / 2.0 };
        return new double[] { c[0], getHeight() + lado };
    }

    // Línea punteada del actor a su objetivo mientras va hacia él.
    private void dibujarLineaObjetivo(Graphics2D g2, Especie actor, double[] desde, double[] hasta,
                                      double f, double llega) {
        if (f <= 0 || f >= llega) return;
        Color c = ColoresEspecie.de(actor);
        Stroke original = g2.getStroke();
        g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 170));
        g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f,
                new float[] { 6f, 5f }, 0f));
        g2.drawLine((int) desde[0], (int) desde[1], (int) hasta[0], (int) hasta[1]);
        g2.setStroke(original);
    }

    // Ícono centrado en (cx, cy), escalado y con transparencia.
    private void dibujarIcono(Graphics2D g2, Especie especie, Actividad actividad,
                              double cx, double cy, double escala, float alfa) {
        if (escala <= 0.01 || alfa <= 0.01f) return;
        int lado = ladoIcono(especie);
        Composite original = g2.getComposite();
        if (alfa < 1f) g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alfa));
        BufferedImage icono = ImagenesEspecie.icono(especie, actividad, lado);
        if (icono != null) {
            int l = (int) Math.round(lado * escala);
            g2.drawImage(icono, (int) Math.round(cx - l / 2.0), (int) Math.round(cy - l / 2.0), l, l, null);
        } else {
            int d = (int) Math.round(DIAMETRO * escala);
            g2.setColor(ColoresEspecie.de(especie));
            g2.fillOval((int) Math.round(cx - d / 2.0), (int) Math.round(cy - d / 2.0), d, d);
        }
        g2.setComposite(original);
    }

    // Sin ids: N íconos al azar.
    private void dibujarPorConteo(Graphics2D g2, Especie especie, int altoEncabezado) {
        Random rnd = new Random(semilla * 31 + especie.ordinal());
        int lado = ladoIcono(especie);
        int anchoEsp = Math.max(1, getWidth() - lado);
        int altoEsp = Math.max(1, getHeight() - altoEncabezado - lado);
        int n = poblaciones.get(especie);
        for (int i = 0; i < n; i++) {
            int x = rnd.nextInt(anchoEsp);
            int y = altoEncabezado + rnd.nextInt(altoEsp);
            dibujarIcono(g2, especie, Actividad.DESCANSA, x + lado / 2.0, y + lado / 2.0, 1, 1f);
        }
    }

    // ---- Partículas (sin estado: dependen solo del avance del día) ----

    private void dibujarParticulas(Graphics2D g2, int altoEncabezado, int altoLeyenda,
                                   Map<Especie, List<Rectangle>> nidos, double f1, double f2) {
        Font original = g2.getFont();
        g2.setFont(original.deriveFont(Font.BOLD, 13f));
        for (EventoVisual e : eventos) {
            switch (e.tipo()) {
                case COMIO_PLANTA -> {
                    double[] c = centro(Especie.PLANTA, e.objetivoId(), altoEncabezado);
                    double p = tramo(f1, LLEGA, 0.75);
                    if (p > 0 && p < 1) {
                        dibujarHojitas(g2, c, p, e.objetivoId());
                        dibujarTextoQueSube(g2, "+" + e.dato(), c, p, ColoresEspecie.HERBIVORO);
                    }
                }
                case CAZO -> {
                    double[] c = centro(e.objetivo(), e.objetivoId(), altoEncabezado);
                    double p = tramo(f1, LLEGA_LOBO, 0.7);
                    if (p > 0 && p < 1) dibujarTextoQueSube(g2, "+" + e.dato(), c, p, ROJO_CAZADO);
                }
                case DESCOMPUSO -> {
                    if (e.objetivo() == null) break;
                    double p = tramo(f1, REGRESA, 1);
                    if (p > 0 && p < 1) {
                        // Un puntito de nutriente vuela del cadáver a la barra de Nutrientes.
                        double[] desde = centro(e.objetivo(), e.objetivoId(), altoEncabezado);
                        double[] hasta = { getWidth() * 0.6, altoLeyenda + ALTO_BARRA * 1.5 };
                        double[] pos = mezclar(desde, hasta, suave(p));
                        g2.setColor(ColoresEspecie.NUTRIENTES);
                        g2.fillOval((int) pos[0] - 4, (int) pos[1] - 4, 8, 8);
                        g2.setColor(ColoresEspecie.NUTRIENTES.darker());
                        g2.drawOval((int) pos[0] - 4, (int) pos[1] - 4, 8, 8);
                    }
                }
                case NACIO -> {
                    Rectangle r = nido(nidos, e.actor(), e.dato());
                    double p = tramo(f2, 0.4, 0.8);
                    if (r != null && p > 0 && p < 1) {
                        dibujarTextoQueSube(g2, "♥", new double[] { r.getCenterX(), r.y }, p, ROSA);
                    }
                }
                default -> { }
            }
        }
        g2.setFont(original);
    }

    // Texto que sube unos píxeles y se desvanece (p de 0 a 1).
    private static void dibujarTextoQueSube(Graphics2D g2, String texto, double[] c, double p, Color color) {
        int alfa = (int) (255 * (1 - p));
        var fm = g2.getFontMetrics();
        int x = (int) c[0] - fm.stringWidth(texto) / 2;
        int y = (int) (c[1] - 14 - 22 * p);
        g2.setColor(new Color(255, 255, 255, alfa * 3 / 4));
        g2.drawString(texto, x + 1, y + 1);
        g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), alfa));
        g2.drawString(texto, x, y);
    }

    // Hojitas verdes que salen volando de la planta mordida.
    private static void dibujarHojitas(Graphics2D g2, double[] c, double p, int id) {
        SplittableRandom rnd = new SplittableRandom(id * 7919L);
        int alfa = (int) (230 * (1 - p));
        for (int i = 0; i < 8; i++) {
            double angulo = rnd.nextDouble() * Math.PI * 2;
            double distancia = 8 + 22 * p * (0.6 + rnd.nextDouble() * 0.6);
            int x = (int) (c[0] + Math.cos(angulo) * distancia);
            int y = (int) (c[1] + Math.sin(angulo) * distancia + 10 * p * p);
            g2.setColor(new Color(70, 170, 50, alfa));
            g2.fillOval(x - 5, y - 3, 10, 6);
        }
    }

    // ---- Nidos ----

    // Dónde está cada nido (en el orden de la región). Al azar pero estable, sin encimarse.
    private Map<Especie, List<Rectangle>> rectangulosNidos(int altoEncabezado) {
        Random rnd = new Random(semilla * 31 + 500);
        List<Rectangle> ocupados = new ArrayList<>();
        Map<Especie, List<Rectangle>> resultado = new EnumMap<>(Especie.class);
        int anchoArea = Math.max(1, getWidth() - LADO_NIDO - 8);
        int altoArea = Math.max(1, getHeight() - altoEncabezado - LADO_NIDO - 8);
        for (Especie especie : ESPECIES_CON_NIDO) {
            List<Rectangle> deEspecie = new ArrayList<>();
            for (int k = 0; k < criasPorNido.getOrDefault(especie, List.of()).size(); k++) {
                Rectangle r = null;
                for (int intento = 0; intento < 40; intento++) {
                    Rectangle candidato = new Rectangle(4 + rnd.nextInt(anchoArea),
                            altoEncabezado + 4 + rnd.nextInt(altoArea), LADO_NIDO, LADO_NIDO);
                    r = candidato;
                    Rectangle conMargen = new Rectangle(candidato.x - 6, candidato.y - 6,
                            candidato.width + 12, candidato.height + 12);
                    if (ocupados.stream().noneMatch(conMargen::intersects)) break;
                }
                ocupados.add(r);
                deEspecie.add(r);
            }
            resultado.put(especie, deEspecie);
        }
        return resultado;
    }

    // Cada nido es un cuadrado del color de su especie; el número son las crías nacidas ahí.
    private void dibujarNidos(Graphics2D g2, Map<Especie, List<Rectangle>> nidos) {
        Font fuenteOriginal = g2.getFont();
        g2.setFont(fuenteOriginal.deriveFont(Font.BOLD, 11f));

        for (Especie especie : ESPECIES_CON_NIDO) {
            Color color = ColoresEspecie.de(especie);
            List<Integer> crias = criasPorNido.getOrDefault(especie, List.of());
            List<Rectangle> rects = nidos.getOrDefault(especie, List.of());
            for (int k = 0; k < crias.size() && k < rects.size(); k++) {
                Rectangle r = rects.get(k);

                g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 40));
                g2.fillRect(r.x, r.y, r.width, r.height);
                g2.setColor(color);
                g2.setStroke(new BasicStroke(2f));
                g2.drawRect(r.x, r.y, r.width, r.height);
                g2.setStroke(new BasicStroke());

                String texto = String.valueOf(crias.get(k));
                var fm = g2.getFontMetrics();
                g2.setColor(color.darker());
                g2.drawString(texto, r.x + (r.width - fm.stringWidth(texto)) / 2,
                        r.y + (r.height + fm.getAscent()) / 2 - 2);
            }
        }
        g2.setFont(fuenteOriginal);
    }

    // ---- Encabezado ----

    // Barra horizontal: cuánto hay en un búfer contra su capacidad.
    private void dibujarBarra(Graphics2D g2, int yFila, String nombre, int valor, int maximo, Color color) {
        g2.setColor(new Color(255, 255, 255, 220));
        g2.fillRect(0, yFila, getWidth(), ALTO_BARRA);

        String texto = nombre + ": " + valor + (maximo > 0 ? " / " + maximo : "");
        g2.setColor(Color.DARK_GRAY);
        g2.drawString(texto, 8, yFila + 14);

        int x = 8 + g2.getFontMetrics().stringWidth("Nutrientes: 000 / 000") + 10;
        int y = yFila + 4;
        int ancho = Math.max(0, getWidth() - x - 8);
        int alto = ALTO_BARRA - 10;
        g2.setColor(new Color(225, 225, 215));
        g2.fillRoundRect(x, y, ancho, alto, alto, alto);
        if (maximo > 0) {
            int lleno = (int) Math.round(ancho * Math.min(1.0, (double) valor / maximo));
            g2.setColor(color);
            g2.fillRoundRect(x, y, lleno, alto, alto, alto);
        }
        g2.setColor(new Color(170, 170, 160));
        g2.drawRoundRect(x, y, ancho, alto, alto, alto);
    }

    // Elementos de la leyenda: especies, cadáveres, cazados y nidos.
    private static final int ITEM_CADAVERES = Especie.values().length;
    private static final int ITEM_CAZADOS = ITEM_CADAVERES + 1;
    private static final int ITEM_NIDOS = ITEM_CADAVERES + 2;
    private static final int ITEMS_LEYENDA = ITEM_CADAVERES + 3;

    // Dibuja la leyenda pasando a otra fila cuando no cabe. Regresa su alto.
    // Con dibujar=false solo mide (para saber dónde empiezan los íconos).
    private int dibujarLeyenda(Graphics2D g2, boolean dibujar) {
        int filas = 1;
        int x = 8;
        int anchoDisponible = getWidth() - 8;
        var fm = g2.getFontMetrics();

        for (int i = 0; i < ITEMS_LEYENDA; i++) {
            int anchoItem = LADO_LEYENDA + 4 + fm.stringWidth(textoItem(i)) + 8;
            if (x > 8 && x + anchoItem > anchoDisponible) {
                filas++;
                x = 8;
            }
            x += anchoItem;
        }
        int altoTotal = filas * ALTO_FILA_LEYENDA + 6;
        if (!dibujar) {
            return altoTotal;
        }

        g2.setColor(new Color(255, 255, 255, 220));
        g2.fillRect(0, 0, getWidth(), altoTotal);
        x = 8;
        int fila = 0;
        for (int i = 0; i < ITEMS_LEYENDA; i++) {
            String texto = textoItem(i);
            int anchoItem = LADO_LEYENDA + 4 + fm.stringWidth(texto) + 8;
            if (x > 8 && x + anchoItem > anchoDisponible) {
                fila++;
                x = 8;
            }
            int y = 6 + fila * ALTO_FILA_LEYENDA;
            if (i < Especie.values().length) {
                Especie especie = Especie.values()[i];
                BufferedImage icono = ImagenesEspecie.icono(especie, Actividad.DESCANSA, LADO_LEYENDA);
                if (icono != null) {
                    g2.drawImage(icono, x, y, null);
                } else {
                    g2.setColor(ColoresEspecie.de(especie));
                    g2.fillOval(x, y + 2, DIAMETRO, DIAMETRO);
                }
            } else if (i == ITEM_NIDOS) {
                g2.setColor(Color.GRAY);
                g2.setStroke(new BasicStroke(2f));
                g2.drawRect(x + 1, y + 3, DIAMETRO - 2, DIAMETRO - 2);
                g2.setStroke(new BasicStroke());
            } else if (i == ITEM_CAZADOS) {
                dibujarCruz(g2, x + 1, y + 3, DIAMETRO - 2, ROJO_CAZADO, 3f);
            } else {
                dibujarCruz(g2, x + 1, y + 3, DIAMETRO - 2, ColoresEspecie.CADAVER, 2.5f);
            }
            g2.setColor(Color.DARK_GRAY);
            g2.drawString(texto, x + LADO_LEYENDA + 4, y + 13);
            x += anchoItem;
        }
        return altoTotal;
    }

    private String textoItem(int i) {
        if (i < Especie.values().length) {
            Especie e = Especie.values()[i];
            return e.name().charAt(0) + e.name().substring(1).toLowerCase() + ": " + poblaciones.get(e);
        }
        if (i == ITEM_CADAVERES) {
            return "Cadáveres: " + cadaveresContados + (cadaveresMax > 0 ? " / " + cadaveresMax : "");
        }
        if (i == ITEM_CAZADOS) {
            // Los que cazaron hoy: coincide con las filas "Cazado" de la tabla de agentes.
            long cazados = eventos.stream().filter(e -> e.tipo() == EventoVisual.Tipo.CAZO).count();
            return "Cazados hoy: " + cazados;
        }
        return "Nidos (crías): " + criasPorNido.getOrDefault(Especie.HERBIVORO, List.of()).size() + " herb. / "
                + criasPorNido.getOrDefault(Especie.DEPREDADOR, List.of()).size() + " depred.";
    }
}
