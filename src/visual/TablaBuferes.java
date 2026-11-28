package visual;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import modelo.VistaBufer;

// Búferes, semáforos y secciones críticas de la región: cuántos y qué agentes hay dentro
// (al terminar el día) y quién esperaba entrar o tenía el candado a mitad del día.
// Al elegir un renglón se resaltan esos agentes en el panel de monitos.
// Solo se usa desde el hilo de Swing.
public class TablaBuferes extends JPanel {
    private static final String[] COLUMNAS = { "Recurso", "Tipo", "Ocupación", "Dentro", "A mitad del día", "Nota" };
    private static final int COL_RECURSO = 0, COL_TIPO = 1, COL_OCUPACION = 2, COL_DENTRO = 3, COL_ESPERA = 4, COL_NOTA = 5;
    private static final Color BARRA = new Color(255, 214, 140);
    private static final Color BARRA_LLENA = new Color(235, 120, 100);

    private final Modelo modelo = new Modelo();
    private final JTable tabla = new JTable(modelo);
    private Consumer<Set<Integer>> alElegir = ids -> { };
    private boolean cambiando = false;

    public TablaBuferes() {
        super(new BorderLayout(0, 4));
        setBorder(BorderFactory.createEmptyBorder(4, 8, 8, 8));
        JLabel titulo = new JLabel("Búferes y secciones críticas");
        titulo.setFont(titulo.getFont().deriveFont(Font.BOLD, 14f));
        JLabel nota = new JLabel("<html>Elige un renglón para resaltar a sus agentes en el panel de la región. "
                + "\"A mitad del día\" = esperando entrar al búfer o dentro de la sección crítica.</html>");
        nota.setForeground(Color.DARK_GRAY);
        JPanel arriba = new JPanel(new BorderLayout());
        arriba.add(titulo, BorderLayout.NORTH);
        arriba.add(nota, BorderLayout.CENTER);
        add(arriba, BorderLayout.NORTH);

        tabla.setRowHeight(22);
        tabla.setFillsViewportHeight(true);
        tabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabla.setSelectionBackground(new Color(200, 225, 255));
        tabla.setSelectionForeground(Color.BLACK);
        tabla.getTableHeader().setReorderingAllowed(false);
        tabla.setDefaultRenderer(Object.class, new Celda());
        int[] anchos = { 190, 95, 90, 170, 110, 260 };
        for (int i = 0; i < anchos.length; i++) tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        tabla.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !cambiando) alElegir.accept(idsElegidos());
        });
        add(new JScrollPane(tabla), BorderLayout.CENTER);
        setPreferredSize(new java.awt.Dimension(790, 300));
    }

    public void setAlElegir(Consumer<Set<Integer>> alElegir) { this.alElegir = alElegir; }

    // Conserva el renglón elegido (por nombre) y vuelve a avisar sus agentes del día nuevo.
    public void setBuferes(List<VistaBufer> buferes) {
        String elegido = tabla.getSelectedRow() < 0 ? null : modelo.filas.get(tabla.getSelectedRow()).nombre();
        cambiando = true;
        try {
            modelo.filas = new ArrayList<>(buferes);
            modelo.fireTableDataChanged();
            if (elegido != null) {
                for (int i = 0; i < modelo.filas.size(); i++) {
                    if (modelo.filas.get(i).nombre().equals(elegido)) tabla.setRowSelectionInterval(i, i);
                }
            }
        } finally {
            cambiando = false;
        }
        if (elegido != null) alElegir.accept(idsElegidos());
    }

    private Set<Integer> idsElegidos() {
        int fila = tabla.getSelectedRow();
        if (fila < 0) return Set.of();
        VistaBufer b = modelo.filas.get(fila);
        Set<Integer> ids = new LinkedHashSet<>(b.ids());
        ids.addAll(b.esperando());
        return ids;
    }

    private static String listaIds(List<Integer> ids) {
        if (ids.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int id : ids) sb.append(sb.isEmpty() ? "" : " ").append('#').append(id);
        return sb.toString();
    }

    private final class Modelo extends AbstractTableModel {
        List<VistaBufer> filas = new ArrayList<>();

        @Override public int getRowCount() { return filas.size(); }
        @Override public int getColumnCount() { return COLUMNAS.length; }
        @Override public String getColumnName(int c) { return COLUMNAS[c]; }

        @Override
        public Object getValueAt(int fila, int c) {
            VistaBufer b = filas.get(fila);
            return switch (c) {
                case COL_RECURSO -> b.nombre();
                case COL_TIPO -> b.tipo();
                case COL_OCUPACION -> b.capacidad() > 0 ? b.cantidad() + " / " + b.capacidad()
                        : b.esperando().size() + " con candado";
                case COL_DENTRO -> listaIds(b.ids());
                case COL_ESPERA -> listaIds(b.esperando());
                case COL_NOTA -> b.nota();
                default -> null;
            };
        }
    }

    // Ocupación con barra (roja si está lleno); tipo con color; tooltip con el texto completo.
    private final class Celda extends DefaultTableCellRenderer {
        private double lleno = -1;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object valor, boolean sel, boolean foco,
                                                       int fila, int columna) {
            super.getTableCellRendererComponent(t, valor, sel, false, fila, columna);
            VistaBufer b = modelo.filas.get(fila);
            setToolTipText(valor == null || valor.toString().isEmpty() ? null : valor.toString());
            setHorizontalAlignment(columna == COL_OCUPACION ? SwingConstants.CENTER : SwingConstants.LEFT);
            setFont(t.getFont().deriveFont(columna == COL_RECURSO ? Font.BOLD : Font.PLAIN));
            if (!sel) {
                setForeground(switch (columna) {
                    case COL_TIPO -> switch (b.tipo()) {
                        case "Semáforo" -> new Color(40, 100, 190);
                        case "Sección crítica" -> new Color(160, 60, 160);
                        default -> new Color(30, 130, 50);
                    };
                    case COL_ESPERA -> new Color(185, 120, 0);
                    case COL_NOTA -> Color.GRAY;
                    default -> t.getForeground();
                });
            }
            lleno = columna == COL_OCUPACION && b.capacidad() > 0
                    ? Math.min(1, (double) b.cantidad() / b.capacidad()) : -1;
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (lleno >= 0) {
                g.setColor(getBackground());
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(lleno >= 1 ? BARRA_LLENA : BARRA);
                g.fillRect(2, 3, (int) Math.round((getWidth() - 4) * lleno), getHeight() - 6);
                setOpaque(false);
                super.paintComponent(g);
                setOpaque(true);
            } else {
                super.paintComponent(g);
            }
        }
    }
}
