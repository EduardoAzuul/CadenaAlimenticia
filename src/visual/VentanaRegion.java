package visual;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Map;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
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
    // Barra de abajo con "Terminar simulación"; solo se ve si alguien puede terminarla.
    private final JPanel barra = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
    private final JButton terminar = new JButton("Terminar simulación");
    private Runnable alTerminar;

    public VentanaRegion(String nombreRegion) {
        super("Región: " + nombreRegion);
        this.nombreRegion = nombreRegion;
        panel = new PanelEcosistema(nombreRegion.hashCode());
        add(panel, BorderLayout.CENTER);
        BufferedImage roca = ImagenesEspecie.meteorito(26);
        if (roca != null) terminar.setIcon(new ImageIcon(roca));
        terminar.setFont(terminar.getFont().deriveFont(Font.BOLD));
        terminar.setForeground(new Color(170, 40, 20));
        terminar.setToolTipText("Termina la simulación en todas las regiones y computadoras");
        terminar.addActionListener(e -> confirmarTerminar());
        barra.add(terminar);
        barra.setVisible(false);
        add(barra, BorderLayout.SOUTH);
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

    // Quién termina la simulación (el panel avisa al coordinador). Muestra el botón.
    public void setAlTerminar(Runnable alTerminar) {
        SwingUtilities.invokeLater(() -> {
            this.alTerminar = alTerminar;
            barra.setVisible(alTerminar != null);
            pack();
        });
    }

    private void confirmarTerminar() {
        int r = JOptionPane.showConfirmDialog(this,
                "¿Terminar la simulación?\nCaerá un meteorito sobre todas las regiones (también las de otras computadoras).",
                "Terminar simulación", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (r != JOptionPane.YES_OPTION || alTerminar == null) return;
        terminar.setEnabled(false);
        terminar.setText("Cayendo meteorito...");
        alTerminar.run();
    }

    // El coordinador anunció el meteorito (lo haya pedido esta ventana u otra).
    public void caeMeteorito() {
        SwingUtilities.invokeLater(() -> {
            panel.lanzarMeteorito();
            terminar.setEnabled(false);
            terminar.setText("Cayó un meteorito");
        });
    }

    public void simulacionTerminada() {
        SwingUtilities.invokeLater(() -> {
            terminar.setEnabled(false);
            if (!terminar.getText().startsWith("Cayó")) terminar.setText("Simulación terminada");
        });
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
