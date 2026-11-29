package visual;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JTextField;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.ImageIcon;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableModel;
import distribuido.LanzadorLocal;
import distribuido.LanzadorLocal.DefinicionRegion;
import distribuido.Red;
import distribuido.nodos.ConfigRegion;
import modelo.Especie;
import modelo.TasasReproduccion;
import region.Region;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

// Ventana de inicio: se configuran el sistema y las regiones, y se arranca la simulación.
public class PanelInicio extends JFrame {
    private static final String[] COLUMNAS = {
        "Nombre", "Plantas", "Herbívoros", "Depredadores", "Descomp.",
        "Cap. plantas", "Cap. herbívoros", "Cap. depred.", "Cap. descomp.",
        "Nidos herb.", "Nidos depred.", "Nutrientes iniciales", "Máx. cadáveres"
    };
    private static final int COL_NOMBRE = 0;
    private static final int PRIMERA_COL_NUMERICA = 1;

    private final JSpinner puerto = new JSpinner(new SpinnerNumberModel(5000, 1024, 65535, 1));
    private final JSpinner dias = new JSpinner(new SpinnerNumberModel(150, 1, 100_000, 10));
    private final JSpinner pausa = new JSpinner(new SpinnerNumberModel(300, 0, 10_000, 50));
    private final JCheckBox abrirPanel = new JCheckBox("Abrir ventanas de visualización", true);
    // Conexión entre computadoras.
    private final JRadioButton modoCrear = new JRadioButton("Crear simulación (esta computadora es el coordinador)", true);
    private final JRadioButton modoUnirse = new JRadioButton("Unirse a la simulación de otra computadora");
    private final JTextField ipCoordinador = new JTextField("192.168.", 14);
    private final JSpinner regionesRemotas = new JSpinner(new SpinnerNumberModel(0, 0, 50, 1));
    // Tasas de reproducción (generales para todo el sistema), en el orden de Especie.values().
    private final Map<Especie, JSpinner> tasas = new EnumMap<>(Especie.class);
    private final DefaultTableModel modelo;
    private final JTable tabla;

    public PanelInicio() {
        super("Simulador de cadena alimenticia");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        modelo = new DefaultTableModel(COLUMNAS, 0) {
            @Override
            public Class<?> getColumnClass(int columna) {
                return columna >= PRIMERA_COL_NUMERICA ? Integer.class : String.class;
            }
        };
        tabla = new JTable(modelo);
        tabla.setRowHeight(24);
        tabla.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        tabla.getColumnModel().getColumn(COLUMNAS.length - 2).setPreferredWidth(140);
        restaurarRegiones();

        JPanel contenido = new JPanel(new BorderLayout(0, 12));
        contenido.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        contenido.add(crearTitulo(), BorderLayout.NORTH);
        contenido.add(crearCentro(), BorderLayout.CENTER);
        contenido.add(crearPie(), BorderLayout.SOUTH);
        setContentPane(contenido);

        pack();
        setMinimumSize(new Dimension(1380, 580));
        setLocationRelativeTo(null);
    }

    private JPanel crearTitulo() {
        JPanel panel = new JPanel(new BorderLayout());
        JLabel titulo = new JLabel("Simulador distribuido de cadena alimenticia");
        titulo.setFont(titulo.getFont().deriveFont(Font.BOLD, 18f));
        JLabel subtitulo = new JLabel("Configura el sistema y las regiones. Cada región corre como un nodo que se comunica por TCP"
                + " (pueden estar en computadoras distintas).");
        subtitulo.setForeground(Color.GRAY);
        panel.add(titulo, BorderLayout.NORTH);
        panel.add(subtitulo, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel crearCentro() {
        JPanel centro = new JPanel(new BorderLayout(0, 12));
        JPanel arriba = new JPanel(new BorderLayout(0, 12));
        arriba.add(crearConexion(), BorderLayout.NORTH);
        arriba.add(crearSistema(), BorderLayout.CENTER);
        centro.add(arriba, BorderLayout.NORTH);
        centro.add(crearRegiones(), BorderLayout.CENTER);
        return centro;
    }

    // Dos modos: esta computadora crea la simulación (coordinador) o se une a la de otra.
    private JPanel crearConexion() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createTitledBorder("Conexión entre computadoras"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 8, 4, 8);
        c.anchor = GridBagConstraints.WEST;
        ButtonGroup grupo = new ButtonGroup();
        grupo.add(modoCrear);
        grupo.add(modoUnirse);

        c.gridx = 0; c.gridy = 0;
        panel.add(modoCrear, c);
        c.gridx = 1;
        panel.add(new JLabel("Regiones de otras computadoras:"), c);
        c.gridx = 2;
        ((JSpinner.DefaultEditor) regionesRemotas.getEditor()).getTextField().setColumns(3);
        panel.add(regionesRemotas, c);
        c.gridx = 3;
        JLabel ip = new JLabel("Tu IP: " + String.join(", ", Red.direccionesLocales())
                + "  (la otra computadora se conecta a esta IP y al puerto del coordinador)");
        ip.setForeground(Color.GRAY);
        panel.add(ip, c);

        c.gridx = 0; c.gridy = 1;
        panel.add(modoUnirse, c);
        c.gridx = 1;
        panel.add(new JLabel("IP del coordinador:"), c);
        c.gridx = 2;
        panel.add(ipCoordinador, c);
        c.gridx = 3;
        JLabel nota = new JLabel("<html>Los días, la pausa y las tasas los decide el coordinador. Usa nombres de región distintos.<br>"
                + "Si la computadora coordinadora se apaga, esta toma el control y sigue con sus regiones.</html>");
        nota.setForeground(Color.GRAY);
        panel.add(nota, c);

        GridBagConstraints relleno = new GridBagConstraints();
        relleno.gridx = 4;
        relleno.weightx = 1;
        panel.add(new JLabel(), relleno);

        modoCrear.addActionListener(e -> actualizarModo());
        modoUnirse.addActionListener(e -> actualizarModo());
        SwingUtilities.invokeLater(this::actualizarModo);
        return panel;
    }

    private void actualizarModo() {
        boolean crear = modoCrear.isSelected();
        regionesRemotas.setEnabled(crear);
        ipCoordinador.setEnabled(!crear);
        dias.setEnabled(crear);
        pausa.setEnabled(crear);
        tasas.values().forEach(t -> t.setEnabled(crear));
    }

    private JPanel crearSistema() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createTitledBorder("Sistema"));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 8, 4, 8);
        c.anchor = GridBagConstraints.WEST;

        agregarCampo(panel, c, 0, "Días a simular:", dias, "Cuántos ciclos manda el Reloj");
        agregarCampo(panel, c, 1, "Pausa entre días (ms):", pausa, "Solo para poder verlo; 0 = lo más rápido posible");
        agregarCampo(panel, c, 2, "Puerto del coordinador:", puerto, "Puerto TCP donde escucha el coordinador");

        c.gridy = 3;
        c.gridwidth = 1;
        c.gridx = 0;
        panel.add(new JLabel("Reproducción (%):"), c);
        c.gridx = 1;
        c.gridwidth = 2;
        panel.add(crearTasas(), c);

        c.gridx = 0;
        c.gridy = 4;
        c.gridwidth = 3;
        panel.add(abrirPanel, c);

        // Columna vacía que se queda con el espacio sobrante: los campos quedan a la izquierda.
        GridBagConstraints relleno = new GridBagConstraints();
        relleno.gridx = 3;
        relleno.gridy = 0;
        relleno.weightx = 1;
        panel.add(new JLabel(), relleno);
        return panel;
    }

    // Una casilla por especie + explicación. Probabilidad diaria de intentar reproducirse cuando ya puede.
    private JPanel crearTasas() {
        JPanel fila = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        TasasReproduccion d = TasasReproduccion.porDefecto();
        for (Especie e : Especie.values()) {
            JSpinner campo = new JSpinner(new SpinnerNumberModel(d.de(e), 0, 100, 5));
            ((JSpinner.DefaultEditor) campo.getEditor()).getTextField().setColumns(3);
            tasas.put(e, campo);
            fila.add(new JLabel(VentanaResultados.nombre(e)));
            fila.add(campo);
            fila.add(Box.createHorizontalStrut(8));
        }
        JLabel nota = new JLabel("Probabilidad por día de intentar reproducirse cuando ya puede (energía, lugar, pareja)");
        nota.setForeground(Color.GRAY);
        fila.add(nota);
        return fila;
    }

    private TasasReproduccion leerTasas() {
        return new TasasReproduccion(
                (Integer) tasas.get(Especie.PLANTA).getValue(),
                (Integer) tasas.get(Especie.HERBIVORO).getValue(),
                (Integer) tasas.get(Especie.DEPREDADOR).getValue(),
                (Integer) tasas.get(Especie.DESCOMPONEDOR).getValue());
    }

    // Pie de ventana: información del proyecto y botón de inicio.
    // Se agrupan en un único contenedor para que BorderLayout no sustituya uno por otro.
    private JPanel crearPie() {
        JPanel pie = new JPanel(new BorderLayout(12, 0));
        pie.add(crearInformacion(), BorderLayout.CENTER);
        pie.add(crearBotones(), BorderLayout.SOUTH);
        return pie;
    }

    private JPanel crearInformacion() {
        JPanel panel = new JPanel(new BorderLayout(14, 0));
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Información del proyecto"),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));

        // Logo: se escala para que no determine el tamaño del panel.
        BufferedImage img = null;
        File carpeta = ImagenesEspecie.buscarCarpeta();
        if (carpeta != null) {
            try {
                img = ImageIO.read(new File(carpeta, "logo.png"));
            } catch (IOException e) {
                System.err.println("No pude leer logo.png: " + e.getMessage());
            }
        }

        if (img != null) {
            ImageIcon original = new ImageIcon(img);
            java.awt.Image escalada = original.getImage().getScaledInstance(
                    76, 76, java.awt.Image.SCALE_SMOOTH);
            JLabel logo = new JLabel(new ImageIcon(escalada));
            logo.setPreferredSize(new Dimension(84, 80));
            logo.setHorizontalAlignment(JLabel.CENTER);
            panel.add(logo, BorderLayout.WEST);
        }

        String carrera = "Ingeniería en Sistemas y Gráficas Computacionales";
        String integrantes = "José Eduardo Moreno Paredes  •  Jaime Rincón Burboa  •  "
                + "José Pablo Soto Sánchez  •  Álvaro Samuel Velázquez Ramírez";
        String profesor = "Dr. Juan Carlos López Pimentel";
        String fecha = "30 / 11 / 2026";

        JPanel datos = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.insets = new Insets(2, 2, 2, 2);

        JLabel etiquetaCarrera = new JLabel(carrera);
        etiquetaCarrera.setFont(etiquetaCarrera.getFont().deriveFont(Font.BOLD, 13f));
        c.gridy = 0;
        datos.add(etiquetaCarrera, c);

        JLabel etiquetaIntegrantes = new JLabel(
                "<html><b>Integrantes:</b> " + integrantes + "</html>");
        c.gridy = 1;
        datos.add(etiquetaIntegrantes, c);

        JLabel etiquetaProfesorFecha = new JLabel(
                "<html><b>Profesor:</b> " + profesor
                + " &nbsp;&nbsp;&nbsp; <b>Fecha:</b> " + fecha + "</html>");
        c.gridy = 2;
        datos.add(etiquetaProfesorFecha, c);

        panel.add(datos, BorderLayout.CENTER);
        return panel;
    }

    private static void agregarCampo(JPanel panel, GridBagConstraints c, int fila, String etiqueta,
                                     JSpinner campo, String ayuda) {
        c.gridy = fila;
        c.gridwidth = 1;
        c.gridx = 0;
        panel.add(new JLabel(etiqueta), c);
        c.gridx = 1;
        campo.setEditor(new JSpinner.NumberEditor(campo, "#")); // sin separador de miles
        ((JSpinner.DefaultEditor) campo.getEditor()).getTextField().setColumns(7);
        panel.add(campo, c);
        c.gridx = 2;
        JLabel nota = new JLabel(ayuda);
        nota.setForeground(Color.GRAY);
        panel.add(nota, c);
    }

    private JPanel crearRegiones() {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setBorder(BorderFactory.createTitledBorder(
                "Regiones (cantidades iniciales, capacidades de carga, nidos para reproducirse en pareja y máximo de cadáveres)"));
        JScrollPane scroll = new JScrollPane(tabla);
        scroll.setPreferredSize(new Dimension(1340, 140));
        panel.add(scroll, BorderLayout.CENTER);

        JPanel acciones = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        JButton agregar = new JButton("Agregar región");
        agregar.addActionListener(e -> agregarRegion());
        JButton quitar = new JButton("Quitar región");
        quitar.addActionListener(e -> quitarRegion());
        JButton restaurar = new JButton("Restaurar valores");
        restaurar.addActionListener(e -> restaurarRegiones());
        acciones.add(agregar);
        acciones.add(quitar);
        acciones.add(restaurar);
        panel.add(acciones, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel crearBotones() {
        JPanel panel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        JButton iniciar = new JButton("Iniciar simulación");
        iniciar.setFont(iniciar.getFont().deriveFont(Font.BOLD));
        iniciar.addActionListener(e -> iniciar());
        getRootPane().setDefaultButton(iniciar);
        panel.add(iniciar);
        return panel;
    }

    // ---------------- Regiones ----------------

    private void restaurarRegiones() {
        detenerEdicion();
        modelo.setRowCount(0);
        ConfigRegion d = ConfigRegion.porDefecto();
        agregarFila("Pradera", d);
        agregarFila("Bosque", ConfigRegion.pobre());
    }

    private void agregarRegion() {
        detenerEdicion();
        Set<String> usados = new HashSet<>(nombres());
        int n = modelo.getRowCount() + 1;
        while (usados.contains("Region" + n)) n++;
        agregarFila("Region" + n, ConfigRegion.porDefecto());
    }

    private void quitarRegion() {
        detenerEdicion();
        int fila = tabla.getSelectedRow();
        if (fila < 0) fila = modelo.getRowCount() - 1;
        if (fila >= 0) modelo.removeRow(fila);
    }

    private void agregarFila(String nombre, ConfigRegion c) {
        modelo.addRow(new Object[] {
            nombre, c.plantas(), c.herbivoros(), c.depredadores(), c.descomponedores(),
            c.capacidadPlantas(), c.capacidadHerbivoros(), c.capacidadDepredadores(), c.capacidadDescomponedores(),
            c.nidosHerbivoros(), c.nidosDepredadores(), c.nutrientesIniciales(), c.capacidadCadaveres()
        });
    }

    private List<String> nombres() {
        List<String> nombres = new ArrayList<>();
        for (int i = 0; i < modelo.getRowCount(); i++) {
            Object v = modelo.getValueAt(i, COL_NOMBRE);
            nombres.add(v == null ? "" : v.toString().trim());
        }
        return nombres;
    }

    private void detenerEdicion() {
        if (tabla.isEditing()) tabla.getCellEditor().stopCellEditing();
    }

    // ---------------- Iniciar ----------------

    private void iniciar() {
        detenerEdicion();
        List<DefinicionRegion> regiones;
        try {
            regiones = leerRegiones();
        } catch (IllegalArgumentException e) {
            JOptionPane.showMessageDialog(this, e.getMessage(), "Revisa la configuración", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int p = (Integer) puerto.getValue();
        boolean crear = modoCrear.isSelected();
        int remotas = (Integer) regionesRemotas.getValue();
        String host = ipCoordinador.getText().trim();
        if (crear && !puertoLibre(p)) {
            JOptionPane.showMessageDialog(this, "El puerto " + p + " ya está en uso. Elige otro.",
                    "Puerto ocupado", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (!crear && (host.isEmpty() || host.endsWith("."))) {
            JOptionPane.showMessageDialog(this, "Escribe la IP de la computadora que creó la simulación.",
                    "Falta la IP", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int d = (Integer) dias.getValue();
        long ms = ((Integer) pausa.getValue()).longValue();
        boolean conPanel = abrirPanel.isSelected();
        TasasReproduccion tasasElegidas = leerTasas();

        dispose();
        Thread arranque = new Thread(() -> {
            try {
                if (crear) {
                    LanzadorLocal.crearSimulacion(p, d, ms, conPanel, tasasElegidas, regiones, remotas);
                } else {
                    LanzadorLocal.unirse(host, p, conPanel, regiones);
                }
            } catch (InterruptedException ignored) {
            }
        }, "arranque");
        arranque.start();
    }

    // Valida la tabla y la convierte en definiciones de región.
    private List<DefinicionRegion> leerRegiones() {
        int filas = modelo.getRowCount();
        // El coordinador puede no tener regiones propias si todas vienen de otras computadoras.
        boolean soloCoordinador = modoCrear.isSelected() && (Integer) regionesRemotas.getValue() > 0;
        if (filas == 0 && !soloCoordinador) {
            throw new IllegalArgumentException("Agrega al menos una región.");
        }
        List<String> nombres = nombres();
        Set<String> unicos = new HashSet<>();
        for (String n : nombres) {
            if (n.isEmpty()) throw new IllegalArgumentException("Todas las regiones necesitan nombre.");
            if (n.contains(",")) throw new IllegalArgumentException("El nombre \"" + n + "\" no puede tener comas.");
            if (!unicos.add(n)) throw new IllegalArgumentException("Hay dos regiones llamadas \"" + n + "\".");
        }

        List<DefinicionRegion> regiones = new ArrayList<>();
        for (int i = 0; i < filas; i++) {
            String nombre = nombres.get(i);
            int[] v = new int[COLUMNAS.length - PRIMERA_COL_NUMERICA];
            for (int c = PRIMERA_COL_NUMERICA; c < COLUMNAS.length; c++) {
                Object valor = modelo.getValueAt(i, c);
                if (!(valor instanceof Integer n) || n < 0) {
                    throw new IllegalArgumentException("\"" + COLUMNAS[c] + "\" de " + nombre + " debe ser un entero ≥ 0.");
                }
                v[c - PRIMERA_COL_NUMERICA] = n;
            }
            ConfigRegion config = new ConfigRegion(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], v[11]);
            revisarCapacidad(nombre, "plantas", config.plantas(), config.capacidadPlantas());
            revisarCapacidad(nombre, "herbívoros", config.herbivoros(), config.capacidadHerbivoros());
            revisarCapacidad(nombre, "depredadores", config.depredadores(), config.capacidadDepredadores());
            revisarCapacidad(nombre, "descomponedores", config.descomponedores(), config.capacidadDescomponedores());
            if (config.nutrientesIniciales() > Region.CAPACIDAD_NUTRIENTES) {
                throw new IllegalArgumentException("Los nutrientes iniciales de " + nombre
                        + " no pueden pasar de " + Region.CAPACIDAD_NUTRIENTES + ".");
            }
            regiones.add(new DefinicionRegion(nombre, config));
        }
        return regiones;
    }

    private static void revisarCapacidad(String region, String especie, int iniciales, int capacidad) {
        if (iniciales > capacidad) {
            throw new IllegalArgumentException("En " + region + " hay más " + especie + " iniciales ("
                    + iniciales + ") que su capacidad de carga (" + capacidad + ").");
        }
    }

    private static boolean puertoLibre(int puerto) {
        try (ServerSocket s = new ServerSocket(puerto)) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel");
        } catch (Exception ignored) {
        }
        SwingUtilities.invokeLater(() -> new PanelInicio().setVisible(true));
    }
}
