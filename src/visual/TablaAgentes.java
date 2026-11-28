package visual;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.SwingConstants;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableRowSorter;
import modelo.Actividad;
import modelo.EstadoAgente;
import modelo.FilaAgente;
import modelo.Especie;

// Tabla en vivo con cada agente de la región: se actualiza al terminar cada día.
// Muestra a los vivos y a los que salieron hoy (muertos, cazados, comidos o migrados).
// Solo se usa desde el hilo de Swing.
public class TablaAgentes extends JPanel {
    private static final String[] COLUMNAS = {
        "", "ID", "Especie", "Estado", "Actividad", "Energía", "Edad", "Biomasa", "Hilo", "Causa"
    };
    private static final int COL_ICONO = 0, COL_ID = 1, COL_ESPECIE = 2, COL_ESTADO = 3, COL_ACTIVIDAD = 4,
            COL_ENERGIA = 5, COL_EDAD = 6, COL_BIOMASA = 7, COL_HILO = 8, COL_CAUSA = 9;
    private static final int LADO_ICONO = 22;
    private static final String TODAS = "Todas las especies";

    private final Modelo modelo = new Modelo();
    private final JTable tabla = new JTable(modelo);
    private final TableRowSorter<Modelo> ordenador = new TableRowSorter<>(modelo);
    private final JLabel titulo = new JLabel("Agentes");
    private final JLabel resumen = new JLabel(" ");
    private final JComboBox<String> filtroEspecie = new JComboBox<>();
    private final JCheckBox verBajas = new JCheckBox("Ver los que salieron hoy", true);
    // Avisa qué agente eligió el usuario en la tabla (null = ninguno), para resaltarlo en el panel.
    private java.util.function.Consumer<Integer> alSeleccionar = id -> { };
    private boolean cambiandoSeleccion = false; // selección hecha por código: no se avisa

    public TablaAgentes() {
        super(new BorderLayout(0, 6));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        titulo.setFont(titulo.getFont().deriveFont(Font.BOLD, 15f));
        resumen.setForeground(Color.DARK_GRAY);
        filtroEspecie.addItem(TODAS);
        for (Especie e : Especie.values()) filtroEspecie.addItem(VentanaResultados.nombre(e));
        filtroEspecie.addActionListener(e -> aplicarFiltro());
        verBajas.addActionListener(e -> aplicarFiltro());

        JPanel controles = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        controles.add(filtroEspecie);
        controles.add(verBajas);
        JPanel arriba = new JPanel(new BorderLayout(0, 4));
        arriba.add(titulo, BorderLayout.NORTH);
        arriba.add(resumen, BorderLayout.CENTER);
        arriba.add(controles, BorderLayout.SOUTH);
        add(arriba, BorderLayout.NORTH);

        tabla.setRowSorter(ordenador);
        tabla.setRowHeight(LADO_ICONO + 4);
        tabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        // Mismo ámbar que el anillo del monito seleccionado en el panel.
        tabla.setSelectionBackground(new Color(255, 214, 140));
        tabla.setSelectionForeground(Color.BLACK);
        tabla.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !cambiandoSeleccion) alSeleccionar.accept(idSeleccionado());
        });
        tabla.setFillsViewportHeight(true);
        tabla.getTableHeader().setReorderingAllowed(false);
        tabla.setDefaultRenderer(Object.class, new Celda());
        tabla.setDefaultRenderer(Integer.class, new Celda());
        int[] anchos = { 30, 45, 115, 70, 85, 60, 45, 65, 135, 110 };
        for (int i = 0; i < anchos.length; i++) {
            tabla.getColumnModel().getColumn(i).setPreferredWidth(anchos[i]);
        }
        tabla.getColumnModel().getColumn(COL_ICONO).setMaxWidth(34);
        ordenador.setSortable(COL_ICONO, false);
        add(new JScrollPane(tabla), BorderLayout.CENTER);
        setPreferredSize(new java.awt.Dimension(790, 400));
    }

    // Reemplaza las filas con las del día. Conserva el orden, el filtro y la fila seleccionada.
    public void setFilas(List<FilaAgente> filas, int dia) {
        Integer seleccionado = idSeleccionado();
        cambiandoSeleccion = true;
        try {
            modelo.filas = new ArrayList<>(filas);
            modelo.fireTableDataChanged();
            if (seleccionado != null) seleccionar(seleccionado);
        } finally {
            cambiandoSeleccion = false;
        }

        titulo.setText("Agentes — Día " + dia);
        Map<Especie, Integer> vivos = new EnumMap<>(Especie.class);
        int bajas = 0;
        for (FilaAgente f : filas) {
            if (f.estado() == EstadoAgente.VIVO) vivos.merge(f.especie(), 1, Integer::sum);
            else bajas++;
        }
        int totalVivos = vivos.values().stream().mapToInt(Integer::intValue).sum();
        StringBuilder sb = new StringBuilder("<html>" + totalVivos + " vivos (");
        boolean primero = true;
        for (Especie e : Especie.values()) {
            if (!primero) sb.append(", ");
            sb.append(vivos.getOrDefault(e, 0)).append(' ').append(VentanaResultados.nombre(e).toLowerCase());
            primero = false;
        }
        sb.append(") · ").append(bajas).append(" salieron hoy</html>");
        resumen.setText(sb.toString());
    }

    private Integer idSeleccionado() {
        int fila = tabla.getSelectedRow();
        return fila < 0 ? null : modelo.filas.get(tabla.convertRowIndexToModel(fila)).id();
    }

    public void setAlSeleccionar(java.util.function.Consumer<Integer> alSeleccionar) {
        this.alSeleccionar = alSeleccionar;
    }

    // Lo llama el panel al dar clic en un monito (id < 0 = clic en el vacío). Si el filtro
    // oculta su fila, se quita el filtro para poder mostrarla. No avisa de regreso al panel.
    public void seleccionarDesdePanel(int id) {
        cambiandoSeleccion = true;
        try {
            if (id < 0) {
                tabla.clearSelection();
                return;
            }
            if (!seleccionar(id) && fila(id) != null) {
                filtroEspecie.setSelectedIndex(0);
                verBajas.setSelected(true);
                aplicarFiltro();
                seleccionar(id);
            }
        } finally {
            cambiandoSeleccion = false;
        }
    }

    // Selecciona (y muestra) la fila de un agente. false si no está o el filtro la oculta.
    private boolean seleccionar(int id) {
        for (int i = 0; i < modelo.filas.size(); i++) {
            if (modelo.filas.get(i).id() == id) {
                int vista = tabla.convertRowIndexToView(i);
                if (vista < 0) return false;
                tabla.setRowSelectionInterval(vista, vista);
                tabla.scrollRectToVisible(tabla.getCellRect(vista, 0, true));
                return true;
            }
        }
        tabla.clearSelection();
        return false;
    }

    private FilaAgente fila(int id) {
        for (FilaAgente f : modelo.filas) if (f.id() == id) return f;
        return null;
    }

    // Texto del tooltip del monito, con los mismos datos que su fila (null si no está en la tabla).
    public String descripcion(int id) {
        FilaAgente f = fila(id);
        if (f == null) return null;
        StringBuilder sb = new StringBuilder("<html><b>#").append(f.id()).append(' ')
                .append(especie(f.especie())).append("</b> — ").append(estado(f.estado()));
        if (f.causa() != null) sb.append(" (").append(f.causa().nombre()).append(')');
        sb.append("<br>");
        if (f.actividad() != null) sb.append("Actividad: ").append(actividad(f.actividad())).append(" · ");
        sb.append("Energía: ").append(f.energia()).append(" · Edad: ").append(f.edad());
        if (f.biomasa() >= 0) sb.append(" · Biomasa: ").append(f.biomasa());
        sb.append("<br>Hilo: ").append(f.hilo()).append("<br><i>Clic para verlo en la tabla</i></html>");
        return sb.toString();
    }

    private void aplicarFiltro() {
        int indice = filtroEspecie.getSelectedIndex();
        Especie especie = indice <= 0 ? null : Especie.values()[indice - 1];
        boolean bajas = verBajas.isSelected();
        ordenador.setRowFilter(new RowFilter<>() {
            @Override
            public boolean include(Entry<? extends Modelo, ? extends Integer> entrada) {
                FilaAgente f = modelo.filas.get(entrada.getIdentifier());
                return (especie == null || f.especie() == especie)
                        && (bajas || f.estado() == EstadoAgente.VIVO);
            }
        });
    }

    // ---------------- Textos ----------------

    static String especie(Especie e) {
        return switch (e) {
            case PLANTA -> "Planta";
            case HERBIVORO -> "Herbívoro";
            case DEPREDADOR -> "Depredador";
            case DESCOMPONEDOR -> "Descomponedor";
        };
    }

    static String estado(EstadoAgente e) {
        return switch (e) {
            case VIVO -> "Vivo";
            case CAZADO -> "Cazado";
            case COMIDA -> "Comida";
            case MIGRADO -> "Migró";
            case MUERTO -> "Muerto";
        };
    }

    static String actividad(Actividad a) {
        if (a == null) return "—";
        return switch (a) {
            case NACE -> "Nace";
            case COME -> "Come";
            case DESCANSA -> "Descansa";
            case DUERME -> "Duerme";
            case REPRODUCE -> "Reproduce";
        };
    }

    private static Color colorEstado(EstadoAgente e) {
        return switch (e) {
            case VIVO -> new Color(30, 130, 50);
            case CAZADO -> new Color(190, 40, 40);
            case COMIDA -> new Color(200, 110, 20);
            case MIGRADO -> new Color(40, 100, 190);
            case MUERTO -> new Color(110, 110, 110);
        };
    }

    private static Color colorHilo(String hilo) {
        return switch (hilo) {
            case "RUNNABLE" -> new Color(30, 130, 50);
            case "BLOCKED" -> new Color(190, 40, 40);
            case "WAITING", "TIMED_WAITING" -> new Color(185, 120, 0);
            default -> new Color(110, 110, 110);
        };
    }

    // ---------------- Modelo y celdas ----------------

    private static final class Modelo extends AbstractTableModel {
        List<FilaAgente> filas = new ArrayList<>();

        @Override public int getRowCount() { return filas.size(); }
        @Override public int getColumnCount() { return COLUMNAS.length; }
        @Override public String getColumnName(int c) { return COLUMNAS[c]; }

        @Override
        public Class<?> getColumnClass(int c) {
            return switch (c) {
                case COL_ID, COL_ENERGIA, COL_EDAD, COL_BIOMASA -> Integer.class;
                default -> Object.class;
            };
        }

        @Override
        public Object getValueAt(int fila, int c) {
            FilaAgente f = filas.get(fila);
            return switch (c) {
                case COL_ICONO -> f;
                case COL_ID -> f.id();
                case COL_ESPECIE -> especie(f.especie());
                case COL_ESTADO -> estado(f.estado());
                case COL_ACTIVIDAD -> actividad(f.actividad());
                case COL_ENERGIA -> f.energia();
                case COL_EDAD -> f.edad();
                case COL_BIOMASA -> f.biomasa() < 0 ? null : f.biomasa();
                case COL_HILO -> f.hilo();
                case COL_CAUSA -> f.causa() == null ? (f.estado() == EstadoAgente.MIGRADO ? "Otra región" : "")
                        : f.causa().nombre();
                default -> null;
            };
        }
    }

    // Ícono del monito (el mismo que en el panel), colores por estado y por estado del hilo,
    // y los que ya salieron en gris e itálica.
    private final class Celda extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object valor, boolean seleccionada,
                                                       boolean foco, int fila, int columna) {
            FilaAgente f = modelo.filas.get(t.convertRowIndexToModel(fila));
            int c = t.convertColumnIndexToModel(columna);
            super.getTableCellRendererComponent(t, c == COL_ICONO ? "" : valor, seleccionada, foco, fila, columna);
            setIcon(null);
            setHorizontalAlignment(valor instanceof Integer || c == COL_ICONO ? SwingConstants.CENTER : SwingConstants.LEFT);
            boolean vivo = f.estado() == EstadoAgente.VIVO;
            setFont(t.getFont().deriveFont(vivo ? Font.PLAIN : Font.ITALIC));
            if (!seleccionada) {
                setBackground(vivo ? t.getBackground() : new Color(245, 243, 240));
                setForeground(vivo ? t.getForeground() : new Color(120, 120, 120));
            }
            if (c == COL_ICONO) {
                BufferedImage img = ImagenesEspecie.icono(f.especie(), f.actividad(), LADO_ICONO);
                if (img != null) setIcon(new ImageIcon(img));
            } else if (c == COL_ESTADO && !seleccionada) {
                setForeground(colorEstado(f.estado()));
                setFont(getFont().deriveFont(Font.BOLD));
            } else if (c == COL_HILO && !seleccionada) {
                setForeground(colorHilo(f.hilo()));
            }
            return this;
        }
    }
}
