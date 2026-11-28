package visual;

import java.util.List;
import java.util.Map;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import modelo.Especie;
import modelo.EventoVisual;
import modelo.VistaAgente;
import modelo.VistaAnimal;
import modelo.VistaCadaver;

// Una ventana por región con su ecosistema.
public class VentanaRegion extends JFrame {
    private final PanelEcosistema panel;
    private final String nombreRegion;

    public VentanaRegion(String nombreRegion) {
        super("Región: " + nombreRegion);
        this.nombreRegion = nombreRegion;
        panel = new PanelEcosistema(nombreRegion.hashCode());
        add(panel);
        pack();
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    }

    // Se puede llamar desde cualquier hilo.
    public void actualizar(Map<Especie, Integer> poblaciones) {
        SwingUtilities.invokeLater(() -> panel.setPoblaciones(poblaciones));
    }

    public void actualizar(Map<Especie, Integer> poblaciones, int dia) {
        SwingUtilities.invokeLater(() -> {
            panel.setPoblaciones(poblaciones);
            setTitle("Región: " + nombreRegion + " — Día " + dia);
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

    public void marcarCaida() {
        SwingUtilities.invokeLater(() -> setTitle("Región: " + nombreRegion + " — CAÍDA"));
    }

    public void mostrar() {
        SwingUtilities.invokeLater(() -> setVisible(true));
    }
}
