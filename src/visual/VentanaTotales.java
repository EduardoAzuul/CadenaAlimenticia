package visual;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import modelo.Actividad;
import modelo.EstadoAgente;
import modelo.FilaAgente;

// Ventana general: totales de todo el sistema por estado del agente, actividad del día y
// estado del hilo, con una columna por región y el total. Se calcula con las mismas filas
// que muestran las tablas de agentes de cada región, así que siempre cuadran con ellas.
// Cada grupo suma lo mismo que "Agentes en la tabla" (vivos + los que salieron hoy).
public class VentanaTotales extends JFrame {
    private static final String[] HILOS = { "NEW", "RUNNABLE", "BLOCKED", "WAITING", "TIMED_WAITING", "TERMINATED" };
    private static final String SIN_ACTIVIDAD = "Sin actividad (plantas y descomp.)";
    private static final Color GRUPO_FONDO = new Color(236, 232, 222);
    private static final Color BARRA = new Color(255, 214, 140, 150);

    // Un renglón: o encabezado de grupo, o un valor a contar.
    private record Renglon(String texto, boolean grupo, String clave) {}

    private final List<Renglon> renglones = new ArrayList<>();
    private final Map<String, Map<String, Integer>> conteosPorRegion = new LinkedHashMap<>();
    private final Set<String> caidas = new LinkedHashSet<>();
    private final Modelo modelo = new Modelo();
    private final JLabel titulo = new JLabel("Totales del sistema");

    public VentanaTotales() {
        super("Totales del sistema");
        renglones.add(new Renglon("Agentes en la tabla", false, "total"));
        renglones.add(new Renglon("Estado del agente", true, null));
        for (EstadoAgente e : EstadoAgente.values()) renglones.add(new Renglon(TablaAgentes.estado(e), false, "estado:" + e));
        renglones.add(new Renglon("Actividad del día", true, null));
        for (Actividad a : Actividad.values()) renglones.add(new Renglon(TablaAgentes.actividad(a), false, "actividad:" + a));
        renglones.add(new Renglon(SIN_ACTIVIDAD, false, "actividad:-"));
        renglones.add(new Renglon("Estado del hilo (a mitad del día)", true, null));
        for (String h : HILOS) renglones.add(new Renglon(h, false, "hilo:" + h));

        JPanel contenido = new JPanel(new BorderLayout(0, 6));
        contenido.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        titulo.setFont(titulo.getFont().deriveFont(Font.BOLD, 15f));
        JLabel nota = new JLabel("<html>Cuenta a los vivos y a los que salieron hoy de cada región, "
                + "igual que las tablas de agentes.</html>");
        nota.setForeground(Color.DARK_GRAY);
        JPanel arriba = new JPanel(new BorderLayout(0, 2));
        arriba.add(titulo, BorderLayout.NORTH);
        arriba.add(nota, BorderLayout.CENTER);
        contenido.add(arriba, BorderLayout.NORTH);

        JTable tabla = new JTable(modelo);
        tabla.setRowHeight(22);
        tabla.setFillsViewportHeight(true);
        tabla.setRowSelectionAllowed(false);
        tabla.getTableHeader().setReorderingAllowed(false);
        tabla.setDefaultRenderer(Object.class, new Celda());
        modelo.addTableModelListener(e -> {
            if (tabla.getColumnCount() > 0) tabla.getColumnModel().getColumn(0).setPreferredWidth(230);
        });
        contenido.add(new JScrollPane(tabla), BorderLayout.CENTER);
        setContentPane(contenido);
        setSize(560, 620); // caben todos los renglones sin desplazar
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    }

    // Se puede llamar desde cualquier hilo.
    public void actualizar(String region, List<FilaAgente> filas, int dia) {
        if (filas == null) return;
        Map<String, Integer> conteo = contar(filas);
        SwingUtilities.invokeLater(() -> {
            boolean nueva = !conteosPorRegion.containsKey(region);
            conteosPorRegion.put(region, conteo);
            caidas.remove(region);
            titulo.setText("Totales del sistema — Día " + dia);
            if (nueva) modelo.fireTableStructureChanged();
            else modelo.fireTableDataChanged();
        });
    }

    // Una región caída deja de sumar al total (su columna queda en gris con lo último que mandó).
    public void marcarCaida(String region) {
        SwingUtilities.invokeLater(() -> {
            if (!conteosPorRegion.containsKey(region)) return;
            caidas.add(region);
            modelo.fireTableStructureChanged();
        });
    }

    // Arriba a la derecha de la pantalla, para no tapar las ventanas de las regiones.
    public void mostrar() {
        SwingUtilities.invokeLater(() -> {
            if (isVisible()) return;
            Rectangle pantalla = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
            setLocation(Math.max(0, pantalla.x + pantalla.width - getWidth() - 40), pantalla.y + 40);
            setVisible(true);
        });
    }

    private static Map<String, Integer> contar(List<FilaAgente> filas) {
        Map<String, Integer> c = new LinkedHashMap<>();
        for (FilaAgente f : filas) {
            c.merge("total", 1, Integer::sum);
            c.merge("estado:" + f.estado(), 1, Integer::sum);
            c.merge("actividad:" + (f.actividad() == null ? "-" : f.actividad()), 1, Integer::sum);
            c.merge("hilo:" + f.hilo(), 1, Integer::sum);
        }
        return c;
    }

    private int total(String clave) {
        int suma = 0;
        for (var e : conteosPorRegion.entrySet()) {
            if (!caidas.contains(e.getKey())) suma += e.getValue().getOrDefault(clave, 0);
        }
        return suma;
    }

    // ---------------- Modelo y celdas ----------------

    private final class Modelo extends AbstractTableModel {
        private List<String> regiones() { return new ArrayList<>(conteosPorRegion.keySet()); }

        @Override public int getRowCount() { return renglones.size(); }
        @Override public int getColumnCount() { return conteosPorRegion.size() + 2; }

        @Override
        public String getColumnName(int c) {
            if (c == 0) return "";
            if (c == getColumnCount() - 1) return "Total";
            String r = regiones().get(c - 1);
            return caidas.contains(r) ? r + " (caída)" : r;
        }

        @Override
        public Object getValueAt(int fila, int c) {
            Renglon r = renglones.get(fila);
            if (c == 0) return r.texto();
            if (r.grupo()) return "";
            if (c == getColumnCount() - 1) return total(r.clave());
            return conteosPorRegion.get(regiones().get(c - 1)).getOrDefault(r.clave(), 0);
        }
    }

    // Encabezados de grupo con fondo; números centrados con una barrita proporcional a
    // "Agentes en la tabla" de esa columna; columnas de regiones caídas en gris.
    private final class Celda extends DefaultTableCellRenderer {
        private double proporcion = 0;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object valor, boolean sel, boolean foco,
                                                       int fila, int columna) {
            super.getTableCellRendererComponent(t, valor, false, false, fila, columna);
            Renglon r = renglones.get(fila);
            boolean esTotal = columna == t.getColumnCount() - 1;
            boolean caida = columna > 0 && !esTotal && caidas.contains(modelo.regiones().get(columna - 1));
            setHorizontalAlignment(columna == 0 ? SwingConstants.LEFT : SwingConstants.CENTER);
            setBackground(r.grupo() ? GRUPO_FONDO : t.getBackground());
            setForeground(caida ? Color.GRAY : t.getForeground());
            Font base = t.getFont();
            boolean negrita = r.grupo() || esTotal || "total".equals(r.clave());
            setFont(base.deriveFont(negrita ? Font.BOLD : Font.PLAIN));
            if (columna == 0 && !r.grupo()) setText("   " + valor);
            proporcion = 0;
            if (columna > 0 && !r.grupo() && !"total".equals(r.clave()) && valor instanceof Integer n) {
                int base100 = (Integer) modelo.getValueAt(0, columna);
                proporcion = base100 > 0 ? (double) n / base100 : 0;
            }
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (proporcion > 0) {
                g.setColor(getBackground());
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(BARRA);
                g.fillRect(2, 3, (int) Math.round((getWidth() - 4) * proporcion), getHeight() - 6);
                setOpaque(false);
                super.paintComponent(g);
                setOpaque(true);
            } else {
                super.paintComponent(g);
            }
        }
    }
}
