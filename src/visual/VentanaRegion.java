package visual;

import java.util.List;
import java.util.Map;
import javax.swing.JFrame;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;
import modelo.Especie;
import modelo.EventoVisual;
import modelo.FilaAgente;
import modelo.VistaBufer;
import modelo.VistaAgente;
import modelo.VistaAnimal;
import modelo.VistaCadaver;

// Una ventana por región con su ecosistema (monitos), y otra aparte con su tabla de agentes.
public class VentanaRegion extends JFrame {
    private final PanelEcosistema panel;
    private final TablaAgentes tabla = new TablaAgentes();
    private final TablaBuferes buferes = new TablaBuferes();
    private final JFrame ventanaTabla;
    private final String nombreRegion;

    public VentanaRegion(String nombreRegion) {
        super("Región: " + nombreRegion);
        this.nombreRegion = nombreRegion;
        panel = new PanelEcosistema(nombreRegion.hashCode());
        add(panel);
        pack();
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        // Monitos y tabla enlazados: clic en uno selecciona al mismo agente en el otro.
        panel.setAlSeleccionar(tabla::seleccionarDesdePanel);
        panel.setDescripcion(tabla::descripcion);
        tabla.setAlSeleccionar(panel::setSeleccionado);
        buferes.setAlElegir(panel::setResaltados);

        // Ventana de la tabla: agentes arriba, búferes y secciones críticas abajo.
        ventanaTabla = new JFrame("Agentes: " + nombreRegion);
        JSplitPane division = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tabla, buferes);
        division.setResizeWeight(0.6);
        division.setContinuousLayout(true);
        ventanaTabla.add(division);
        ventanaTabla.pack();
        ventanaTabla.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    }

    // Se puede llamar desde cualquier hilo.
    public void actualizar(Map<Especie, Integer> poblaciones) {
        SwingUtilities.invokeLater(() -> panel.setPoblaciones(poblaciones));
    }

    public void actualizar(Map<Especie, Integer> poblaciones, int dia) {
        SwingUtilities.invokeLater(() -> {
            panel.setPoblaciones(poblaciones);
            setTitle("Región: " + nombreRegion + " — Día " + dia);
            ventanaTabla.setTitle("Agentes: " + nombreRegion + " — Día " + dia);
        });
    }

    public void actualizarBiomasa(int biomasa, int biomasaMax) {
        SwingUtilities.invokeLater(() -> panel.setBiomasa(biomasa, biomasaMax));
    }

    public void actualizarRecursos(int biomasa, int biomasaMax, int nutrientes, int nutrientesMax, int cadaveres) {
        actualizarRecursos(biomasa, biomasaMax, nutrientes, nutrientesMax, cadaveres, 0);
    }

    // cadaveresMax = 0 si no se conoce.
    public void actualizarRecursos(int biomasa, int biomasaMax, int nutrientes, int nutrientesMax,
                                   int cadaveres, int cadaveresMax) {
        SwingUtilities.invokeLater(() -> {
            panel.setBiomasa(biomasa, biomasaMax);
            panel.setNutrientes(nutrientes, nutrientesMax);
            panel.setCadaveres(cadaveres, cadaveresMax);
        });
    }

    public void actualizarNidos(Map<Especie, List<Integer>> criasPorNido) {
        SwingUtilities.invokeLater(() -> panel.setNidos(criasPorNido));
    }

    public void actualizarAnimales(List<VistaAnimal> animales) {
        SwingUtilities.invokeLater(() -> panel.setAnimales(animales));
    }

    // Todo lo del día de una vez, para que las animaciones de las interacciones arranquen juntas.
    // agentes/cadaveres pueden ser null (entonces se dibujan por conteo). pausaMs = pausa entre días.
    public void actualizarDia(List<VistaAnimal> animales, List<VistaAgente> agentes,
                              List<VistaCadaver> cadaveres, List<EventoVisual> eventos, long pausaMs) {
        SwingUtilities.invokeLater(() -> panel.setDia(animales, agentes, cadaveres, eventos, pausaMs));
    }

    // filas = null si el nodo no manda la tabla (versión anterior): se deja como estaba.
    public void actualizarTabla(List<FilaAgente> filas, int dia) {
        if (filas == null) return;
        SwingUtilities.invokeLater(() -> tabla.setFilas(filas, dia));
    }

    // buferes = null si el nodo no los manda (versión anterior).
    public void actualizarBuferes(List<VistaBufer> lista) {
        if (lista == null) return;
        SwingUtilities.invokeLater(() -> buferes.setBuferes(lista));
    }

    public void marcarCaida() {
        SwingUtilities.invokeLater(() -> {
            setTitle("Región: " + nombreRegion + " — CAÍDA");
            ventanaTabla.setTitle("Agentes: " + nombreRegion + " — CAÍDA");
        });
    }

    // La tabla se abre debajo de la ventana del ecosistema.
    public void mostrar() {
        SwingUtilities.invokeLater(() -> {
            setVisible(true);
            if (!ventanaTabla.isVisible()) {
                // Debajo de la región, sin salirse de la pantalla.
                java.awt.Rectangle pantalla = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment()
                        .getMaximumWindowBounds();
                int y = Math.min(getY() + getHeight() + 8, pantalla.y + pantalla.height - ventanaTabla.getHeight());
                ventanaTabla.setLocation(getX(), Math.max(pantalla.y, y));
                ventanaTabla.setVisible(true);
            }
        });
    }
}
