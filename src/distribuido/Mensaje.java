package distribuido;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import modelo.Actividad;
import modelo.CausaMuerte;
import modelo.Especie;
import modelo.EventoVisual;
import modelo.EstadoAgente;
import modelo.FilaAgente;
import modelo.VistaAgente;
import modelo.VistaBufer;
import modelo.VistaCadaver;
import modelo.VistaAnimal;

// Mensaje entre nodos. Viaja como una línea de JSON por TCP.
public class Mensaje {
    private final TipoMensaje tipo;
    private final String origen;
    private final String destino; // null = para el coordinador
    private final int dia;
    private final Map<String, Object> datos = new LinkedHashMap<>();

    public Mensaje(TipoMensaje tipo, String origen, String destino, int dia) {
        this.tipo = tipo;
        this.origen = origen;
        this.destino = destino;
        this.dia = dia;
    }

    // Para encadenar: new Mensaje(...).con("energia", 10).con("edad", 3)
    public Mensaje con(String clave, Object valor) {
        datos.put(clave, valor);
        return this;
    }

    public TipoMensaje getTipo() { return tipo; }
    public String getOrigen() { return origen; }
    public String getDestino() { return destino; }
    public int getDia() { return dia; }

    public String getTexto(String clave) {
        Object v = datos.get(clave);
        return v == null ? null : v.toString();
    }

    public Object getMapa(String clave) {
        return datos.get(clave);
    }

    // 0 si no viene (p. ej. un nodo con una versión anterior del programa).
    public int getEntero(String clave) {
        return datos.get(clave) instanceof Number n ? n.intValue() : 0;
    }

    public List<String> getListaTextos(String clave) {
        List<String> resultado = new ArrayList<>();
        if (datos.get(clave) instanceof List<?> lista) {
            for (Object o : lista) if (o != null) resultado.add(o.toString());
        }
        return resultado;
    }

    public Map<Especie, Integer> getPoblaciones() {
        Map<Especie, Integer> resultado = new EnumMap<>(Especie.class);
        Object v = datos.get("poblaciones");
        if (v instanceof Map<?, ?> mapa) {
            mapa.forEach((k, n) -> resultado.put(Especie.valueOf(k.toString()), ((Number) n).intValue()));
        }
        return resultado;
    }

    public Mensaje conPoblaciones(Map<Especie, Integer> poblaciones) {
        Map<String, Object> mapa = new LinkedHashMap<>();
        poblaciones.forEach((e, n) -> mapa.put(e.name(), n));
        return con("poblaciones", mapa);
    }

    // Muertes acumuladas por especie y causa.
    public Mensaje conMuertes(Map<Especie, Map<CausaMuerte, Integer>> muertes) {
        Map<String, Object> mapa = new LinkedHashMap<>();
        muertes.forEach((e, porCausa) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            porCausa.forEach((c, n) -> m.put(c.name(), n));
            mapa.put(e.name(), m);
        });
        return con("muertes", mapa);
    }

    public Map<Especie, Map<CausaMuerte, Integer>> getMuertes() {
        Map<Especie, Map<CausaMuerte, Integer>> resultado = new EnumMap<>(Especie.class);
        if (datos.get("muertes") instanceof Map<?, ?> mapa) {
            mapa.forEach((e, v) -> {
                Map<CausaMuerte, Integer> porCausa = new EnumMap<>(CausaMuerte.class);
                if (v instanceof Map<?, ?> m) {
                    m.forEach((c, n) -> porCausa.put(CausaMuerte.valueOf(c.toString()), ((Number) n).intValue()));
                }
                resultado.put(Especie.valueOf(e.toString()), porCausa);
            });
        }
        return resultado;
    }

    // Cada animal vivo (id, especie, actividad del día y nido donde se reprodujo), para el panel.
    public Mensaje conAnimales(List<VistaAnimal> animales) {
        List<Object> lista = new ArrayList<>();
        for (VistaAnimal v : animales) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", v.id());
            m.put("especie", v.especie().name());
            m.put("actividad", v.actividad().name());
            m.put("nido", v.nido());
            lista.add(m);
        }
        return con("animales", lista);
    }

    public List<VistaAnimal> getAnimales() {
        List<VistaAnimal> resultado = new ArrayList<>();
        if (datos.get("animales") instanceof List<?> lista) {
            for (Object o : lista) {
                if (o instanceof Map<?, ?> m) {
                    resultado.add(new VistaAnimal(((Number) m.get("id")).intValue(),
                            Especie.valueOf(m.get("especie").toString()),
                            Actividad.valueOf(m.get("actividad").toString()),
                            ((Number) m.get("nido")).intValue()));
                }
            }
        }
        return resultado;
    }

    // Tabla de agentes del panel: una fila por individuo (vivos y los que salieron hoy).
    public Mensaje conTabla(List<FilaAgente> filas) {
        List<Object> lista = new ArrayList<>();
        for (FilaAgente f : filas) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", f.id());
            m.put("especie", f.especie().name());
            m.put("estado", f.estado().name());
            m.put("actividad", f.actividad() == null ? null : f.actividad().name());
            m.put("energia", f.energia());
            m.put("edad", f.edad());
            m.put("biomasa", f.biomasa());
            m.put("hilo", f.hilo());
            m.put("causa", f.causa() == null ? null : f.causa().name());
            lista.add(m);
        }
        return con("tabla", lista);
    }

    // null si el mensaje no trae la tabla (nodo con una versión anterior).
    public List<FilaAgente> getTabla() {
        if (!(datos.get("tabla") instanceof List<?> lista)) return null;
        List<FilaAgente> resultado = new ArrayList<>();
        for (Object o : lista) {
            if (o instanceof Map<?, ?> m) {
                Object act = m.get("actividad");
                Object causa = m.get("causa");
                resultado.add(new FilaAgente(((Number) m.get("id")).intValue(),
                        Especie.valueOf(m.get("especie").toString()),
                        EstadoAgente.valueOf(m.get("estado").toString()),
                        act == null ? null : Actividad.valueOf(act.toString()),
                        ((Number) m.get("energia")).intValue(),
                        ((Number) m.get("edad")).intValue(),
                        ((Number) m.get("biomasa")).intValue(),
                        String.valueOf(m.get("hilo")),
                        causa == null ? null : CausaMuerte.valueOf(causa.toString())));
            }
        }
        return resultado;
    }

    // Búferes y secciones críticas de la región.
    public Mensaje conBuferes(List<VistaBufer> buferes) {
        List<Object> lista = new ArrayList<>();
        for (VistaBufer b : buferes) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("nombre", b.nombre());
            m.put("tipo", b.tipo());
            m.put("cantidad", b.cantidad());
            m.put("capacidad", b.capacidad());
            m.put("ids", b.ids());
            m.put("esperando", b.esperando());
            m.put("nota", b.nota());
            lista.add(m);
        }
        return con("buferes", lista);
    }

    // null si el mensaje no los trae (nodo con una versión anterior).
    public List<VistaBufer> getBuferes() {
        if (!(datos.get("buferes") instanceof List<?> lista)) return null;
        List<VistaBufer> resultado = new ArrayList<>();
        for (Object o : lista) {
            if (o instanceof Map<?, ?> m) {
                resultado.add(new VistaBufer(String.valueOf(m.get("nombre")), String.valueOf(m.get("tipo")),
                        ((Number) m.get("cantidad")).intValue(), ((Number) m.get("capacidad")).intValue(),
                        enteros(m.get("ids")), enteros(m.get("esperando")), String.valueOf(m.get("nota"))));
            }
        }
        return resultado;
    }

    private static List<Integer> enteros(Object v) {
        List<Integer> r = new ArrayList<>();
        if (v instanceof List<?> l) for (Object o : l) if (o instanceof Number n) r.add(n.intValue());
        return r;
    }

    // Plantas y descomponedores vivos (id y especie).
    public Mensaje conAgentes(List<VistaAgente> agentes) {
        List<Object> lista = new ArrayList<>();
        for (VistaAgente v : agentes) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", v.id());
            m.put("especie", v.especie().name());
            lista.add(m);
        }
        return con("agentes", lista);
    }

    // null si el mensaje no trae la lista (entonces el panel dibuja por conteo).
    public List<VistaAgente> getAgentes() {
        if (!(datos.get("agentes") instanceof List<?> lista)) return null;
        List<VistaAgente> resultado = new ArrayList<>();
        for (Object o : lista) {
            if (o instanceof Map<?, ?> m) {
                resultado.add(new VistaAgente(((Number) m.get("id")).intValue(),
                        Especie.valueOf(m.get("especie").toString())));
            }
        }
        return resultado;
    }

    // Cadáveres (id, especie y de qué murió).
    public Mensaje conCadaveres(List<VistaCadaver> cadaveres) {
        List<Object> lista = new ArrayList<>();
        for (VistaCadaver v : cadaveres) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", v.id());
            m.put("especie", v.especie().name());
            m.put("causa", v.causa().name());
            lista.add(m);
        }
        return con("cadaveres", lista);
    }

    public List<VistaCadaver> getCadaveres() {
        if (!(datos.get("cadaveres") instanceof List<?> lista)) return null;
        List<VistaCadaver> resultado = new ArrayList<>();
        for (Object o : lista) {
            if (o instanceof Map<?, ?> m) {
                resultado.add(new VistaCadaver(((Number) m.get("id")).intValue(),
                        Especie.valueOf(m.get("especie").toString()),
                        CausaMuerte.valueOf(m.get("causa").toString())));
            }
        }
        return resultado;
    }

    // Interacciones del día, para animarlas en el panel.
    public Mensaje conEventos(List<EventoVisual> eventos) {
        List<Object> lista = new ArrayList<>();
        for (EventoVisual e : eventos) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tipo", e.tipo().name());
            m.put("actor", e.actor().name());
            m.put("actorId", e.actorId());
            m.put("objetivo", e.objetivo() == null ? null : e.objetivo().name());
            m.put("objetivoId", e.objetivoId());
            m.put("dato", e.dato());
            lista.add(m);
        }
        return con("eventos", lista);
    }

    public List<EventoVisual> getEventos() {
        List<EventoVisual> resultado = new ArrayList<>();
        if (datos.get("eventos") instanceof List<?> lista) {
            for (Object o : lista) {
                if (o instanceof Map<?, ?> m) {
                    Object objetivo = m.get("objetivo");
                    resultado.add(new EventoVisual(EventoVisual.Tipo.valueOf(m.get("tipo").toString()),
                            Especie.valueOf(m.get("actor").toString()),
                            ((Number) m.get("actorId")).intValue(),
                            objetivo == null ? null : Especie.valueOf(objetivo.toString()),
                            ((Number) m.get("objetivoId")).intValue(),
                            ((Number) m.get("dato")).intValue()));
                }
            }
        }
        return resultado;
    }

    // Crías nacidas en cada nido (una lista por especie).
    public Mensaje conNidos(List<Integer> herbivoros, List<Integer> depredadores) {
        Map<String, Object> mapa = new LinkedHashMap<>();
        mapa.put(Especie.HERBIVORO.name(), herbivoros);
        mapa.put(Especie.DEPREDADOR.name(), depredadores);
        return con("nidos", mapa);
    }

    public Map<Especie, List<Integer>> getNidos() {
        Map<Especie, List<Integer>> resultado = new EnumMap<>(Especie.class);
        if (datos.get("nidos") instanceof Map<?, ?> mapa) {
            mapa.forEach((k, v) -> {
                List<Integer> lista = new ArrayList<>();
                if (v instanceof List<?> l) l.forEach(n -> lista.add(((Number) n).intValue()));
                resultado.put(Especie.valueOf(k.toString()), lista);
            });
        }
        return resultado;
    }

    public String aJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tipo", tipo.name());
        m.put("origen", origen);
        m.put("destino", destino);
        m.put("dia", dia);
        m.put("datos", datos);
        return Json.escribir(m);
    }

    @SuppressWarnings("unchecked")
    public static Mensaje desdeJson(String json) {
        Map<String, Object> m = (Map<String, Object>) Json.leer(json);
        Mensaje mensaje = new Mensaje(
                TipoMensaje.valueOf((String) m.get("tipo")),
                (String) m.get("origen"),
                (String) m.get("destino"),
                ((Number) m.get("dia")).intValue());
        Object datos = m.get("datos");
        if (datos instanceof Map<?, ?> d) {
            mensaje.datos.putAll((Map<String, Object>) d);
        }
        return mensaje;
    }

    @Override
    public String toString() {
        return aJson();
    }
}
