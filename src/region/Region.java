package region;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Phaser;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import agentes.Agente;
import agentes.Animal;
import agentes.Depredador;
import agentes.Descomponedor;
import agentes.Herbivoro;
import agentes.Planta;
import modelo.CausaMuerte;
import modelo.Especie;
import modelo.EventoVisual;
import modelo.FilaAgente;
import modelo.TasasReproduccion;
import modelo.VistaAgente;
import modelo.VistaAnimal;
import modelo.VistaBufer;
import modelo.VistaCadaver;
import region.recursos.Bitacora;
import region.recursos.BuferRecurso;
import region.recursos.ContadoresPoblacion;
import region.recursos.Nido;

public class Region {
    // Máximo de cadáveres por defecto (frescos + los que esperan a los descomponedores).
    public static final int CAPACIDAD_CADAVERES = 40;
    public static final int CAPACIDAD_NUTRIENTES = 500;
    public static final int NIDOS_HERBIVOROS = 6;
    public static final int NIDOS_DEPREDADORES = 3;
    public static final int NUTRIENTES_INICIALES = 150; // el suelo empieza fértil
    public static final int NUTRIENTES_METEORIZACION = 4; // lo que el suelo recupera solo cada día (lluvia, roca)
    // Banco de semillas: si casi no quedan plantas pero el suelo es fértil, a veces brota una.
    public static final int BANCO_SEMILLAS_MAX_PLANTAS = 3;
    public static final int BANCO_SEMILLAS_MIN_NUTRIENTES = 10;
    public static final double BANCO_SEMILLAS_PROBABILIDAD = 0.5;
    // Cuánto después de empezar el día se toma la foto del estado de los hilos.
    public static final long MUESTREO_HILOS_MS = 2;

    private final String nombre;
    private final List<Agente> agentes = Collections.synchronizedList(new ArrayList<>());
    // Nombres de regiones vecinas (otros nodos). Se reemplaza entera (la lista puede llegar del coordinador).
    private volatile List<String> vecinas = List.of();
    private volatile PuertaMigracion puertaMigracion;
    private volatile TasasReproduccion tasasReproduccion = TasasReproduccion.porDefecto();       // null = sin red, no se migra

    // Zonas críticas (búfer > 1)
    private final BuferRecurso<Planta> plantasDisponibles; // los herbívoros comen de aquí
    private final BuferRecurso<Herbivoro> buferPresas;
    private final BuferRecurso<Agente> buferMateriaMuerta;
    private final int capacidadCadaveres;
    private final List<Agente> cadaveresFrescos = Collections.synchronizedList(new ArrayList<>());
    private final BuferRecurso<Integer> reservaNutrientes = new BuferRecurso<>(CAPACIDAD_NUTRIENTES);
    private final Map<Especie, Semaphore> capacidadCarga = new EnumMap<>(Especie.class);
    private final int capacidadPlantas;
    private final Map<Especie, Integer> capacidades;

    // Secciones críticas (búfer = 1)
    // Nidos por especie (solo herbívoros y depredadores se reproducen en nido).
    private final Map<Especie, List<Nido>> nidos = new EnumMap<>(Especie.class);
    private final ContadoresPoblacion contadores = new ContadoresPoblacion();
    // Muertes acumuladas por especie y causa (las escriben los hilos de los agentes).
    private final Map<Especie, Map<CausaMuerte, AtomicInteger>> muertes = new EnumMap<>(Especie.class);
    private final Bitacora bitacora = new Bitacora();
    // Interacciones del día (quién comió/cazó/descompuso a quién, nacimientos, migraciones) para el panel.
    // La escriben los hilos de los agentes; se vacía entre días con fotoEventos().
    private final List<EventoVisual> eventosDelDia = Collections.synchronizedList(new ArrayList<>());
    // Para la tabla de agentes: los que salieron hoy de la región (muertos, cazados, migrados)
    // y el estado de cada hilo muestreado a mitad del día. Se vacían en fotoTabla().
    private final List<Agente> bajasDelDia = Collections.synchronizedList(new ArrayList<>());
    private final Map<Integer, Thread.State> hilosDelDia = new ConcurrentHashMap<>();
    // Cazados/comidos que ya salieron en la tabla aunque su hilo los quite de la lista al día
    // siguiente: así no aparecen dos veces. Solo lo usa fotoTabla() (entre días).
    private final java.util.Set<Integer> bajasYaReportadas = new java.util.HashSet<>();
    // Muestra a mitad del día de búferes y secciones críticas: quién esperaba entrar o tenía
    // el candado, por nombre de recurso. La escribe muestrearHilos(), la lee fotoBuferes().
    private volatile Map<String, List<Integer>> esperaDelDia = Map.of();

    // Barrera de días (TICK_DONE). La parte inicial (1) es la del Reloj.
    private final Phaser sincronizadorDia = new Phaser(1);
    private volatile int dia = 0;

    public Region(String nombre, Map<Especie, Integer> capacidades) {
        this(nombre, capacidades, NUTRIENTES_INICIALES);
    }

    public Region(String nombre, Map<Especie, Integer> capacidades, int nutrientesIniciales) {
        this(nombre, capacidades, nutrientesIniciales,
                Map.of(Especie.HERBIVORO, NIDOS_HERBIVOROS, Especie.DEPREDADOR, NIDOS_DEPREDADORES));
    }

    public Region(String nombre, Map<Especie, Integer> capacidades, int nutrientesIniciales,
                  Map<Especie, Integer> numeroDeNidos) {
        this(nombre, capacidades, nutrientesIniciales, numeroDeNidos, CAPACIDAD_CADAVERES);
    }

    public Region(String nombre, Map<Especie, Integer> capacidades, int nutrientesIniciales,
                  Map<Especie, Integer> numeroDeNidos, int capacidadCadaveres) {
        this.nombre = nombre;
        this.capacidadCadaveres = Math.max(0, capacidadCadaveres);
        this.buferMateriaMuerta = new BuferRecurso<>(Math.max(1, this.capacidadCadaveres));
        for (Especie e : Especie.values()) {
            capacidadCarga.put(e, new Semaphore(capacidades.getOrDefault(e, 0), true));
        }
        this.buferPresas = new BuferRecurso<>(Math.max(1, capacidades.getOrDefault(Especie.HERBIVORO, 0)));
        this.plantasDisponibles = new BuferRecurso<>(Math.max(1, capacidades.getOrDefault(Especie.PLANTA, 0)));
        this.capacidadPlantas = capacidades.getOrDefault(Especie.PLANTA, 0);
        this.capacidades = Map.copyOf(capacidades);
        for (Especie e : Especie.values()) {
            Map<CausaMuerte, AtomicInteger> porCausa = new EnumMap<>(CausaMuerte.class);
            for (CausaMuerte c : CausaMuerte.values()) porCausa.put(c, new AtomicInteger());
            muertes.put(e, porCausa);
            List<Nido> lista = new ArrayList<>();
            for (int i = 0; i < numeroDeNidos.getOrDefault(e, 0); i++) {
                lista.add(new Nido(i, e));
            }
            nidos.put(e, Collections.unmodifiableList(lista));
        }
        depositarNutrientes(nutrientesIniciales);
    }

    // ---- Búferes (zonas críticas) ----

    // Biomasa total: lo que suman todas las plantas vivas de la región.
    public int biomasaTotal() {
        int total = 0;
        for (Agente a : getAgentes()) {
            if (a instanceof Planta p && p.estaVivo()) total += p.getBiomasa();
        }
        return total;
    }

    // Lo más que podría haber: todas las plantas que caben, de tamaño máximo.
    public int biomasaMaxima() {
        return capacidadPlantas * Planta.TAMANO_MAXIMO;
    }

    // Productor de nutrientes (descomponedores). Regresa cuántas unidades cupieron.
    public int depositarNutrientes(int unidades) {
        int guardadas = 0;
        while (guardadas < unidades && reservaNutrientes.intentarProducir(1)) {
            guardadas++;
        }
        return guardadas;
    }

    // Consumidor de nutrientes (plantas). false si no llegó nada a tiempo.
    public boolean consumirNutriente(long timeoutMs) {
        return reservaNutrientes.consumirConTimeout(timeoutMs) != null;
    }

    // Consumidor de materia muerta (descomponedores). null si no llegó nada a tiempo.
    public Agente consumirMateriaMuerta(long timeoutMs) {
        return buferMateriaMuerta.consumirConTimeout(timeoutMs);
    }

    // Lo llama el Reloj de la región entre días: el suelo recupera algo de nutrientes solo.
    public void meteorizarSuelo() {
        depositarNutrientes(NUTRIENTES_METEORIZACION);
    }

    // Lo llama el Reloj de la región entre días (sin agentes actuando).
    public void germinarBancoDeSemillas() {
        if (contadores.obtener(Especie.PLANTA) < BANCO_SEMILLAS_MAX_PLANTAS
                && reservaNutrientes.tamano() >= BANCO_SEMILLAS_MIN_NUTRIENTES
                && ThreadLocalRandom.current().nextDouble() < BANCO_SEMILLAS_PROBABILIDAD
                && reservarEspacio(Especie.PLANTA)) {
            Planta brote = new Planta(this);
            agregarAgente(brote);
            bitacora.registrar(dia, brote + " brotó del banco de semillas");
        }
    }

    // Resultado de buscar lugar en un nido para reproducirse.
    public record LugarEnNido(Nido nido, boolean unido) {}

    // Busca pareja para un animal, de forma atómica por especie:
    //   1) si alguien de su especie espera en un nido, se une (unido = true);
    //   2) si no, y puedeEsperar, ocupa un nido vacío para esperar (unido = false);
    //   3) si no, null.
    // El lock por especie evita que dos animales ocupen nidos distintos al mismo tiempo
    // y se queden esperando cada uno solo. Orden de locks: especie -> nido.
    public LugarEnNido buscarLugarEnNido(Especie especie, Animal animal, int aporte, boolean puedeEsperar) {
        List<Nido> lista = nidos.get(especie);
        if (lista.isEmpty()) {
            return null;
        }
        // Se empieza en un nido al azar para que se repartan (si no, todos usarían el primero).
        int inicio = ThreadLocalRandom.current().nextInt(lista.size());
        synchronized (lista) {
            for (int k = 0; k < lista.size(); k++) {
                Nido nido = lista.get((inicio + k) % lista.size());
                if (nido.unirse(animal, aporte)) {
                    return new LugarEnNido(nido, true);
                }
            }
            if (puedeEsperar) {
                for (int k = 0; k < lista.size(); k++) {
                    Nido nido = lista.get((inicio + k) % lista.size());
                    if (nido.ocupar(animal)) {
                        return new LugarEnNido(nido, false);
                    }
                }
            }
            return null;
        }
    }

    // ---- Población ----

    // El lugar en la capacidad de carga se debe reservar antes con reservarEspacio.
    public void agregarAgente(Agente agente) {
        sincronizadorDia.register(); // entra a la barrera antes de arrancar su hilo
        agentes.add(agente);
        contadores.incrementar(especieDe(agente));
        agente.alNacer();
        Thread hilo = new Thread(agente, agente.toString());
        agente.setHilo(hilo);
        hilo.start();
    }

    // Lo llama el propio agente al morir, desde su hilo.
    public void eliminarAgente(Agente agente) {
        if (agentes.remove(agente)) {
            bajasDelDia.add(agente);
            Especie especie = especieDe(agente);
            contadores.decrementar(especie);
            liberarEspacio(especie);
            sincronizadorDia.arriveAndDeregister();
        }
    }

    public void registrarMuerte(Especie especie, CausaMuerte causa) {
        muertes.get(especie).get(causa).incrementAndGet();
    }

    // Copia de las muertes acumuladas (solo las causas con al menos una).
    public Map<Especie, Map<CausaMuerte, Integer>> fotoMuertes() {
        Map<Especie, Map<CausaMuerte, Integer>> copia = new EnumMap<>(Especie.class);
        muertes.forEach((e, porCausa) -> {
            Map<CausaMuerte, Integer> m = new EnumMap<>(CausaMuerte.class);
            porCausa.forEach((c, n) -> { if (n.get() > 0) m.put(c, n.get()); });
            copia.put(e, m);
        });
        return copia;
    }

    public boolean reservarEspacio(Especie especie) {
        return capacidadCarga.get(especie).tryAcquire();
    }

    public void liberarEspacio(Especie especie) {
        capacidadCarga.get(especie).release();
    }

    // Un cadáver nuevo pasa la noche "fresco" y hasta el día siguiente lo pueden descomponer.
    // (Si se descompusiera el mismo día, casi nunca se verían cadáveres.)
    // Si ya hay capacidadCadaveres (frescos + en el búfer), el cadáver se pierde: false.
    // Durante el día el búfer solo se vacía (los descomponedores consumen), así que si cabe
    // aquí, también cabe al madurar.
    public boolean depositarMateriaMuerta(Agente cadaver) {
        synchronized (cadaveresFrescos) {
            if (cadaveresFrescos.size() + buferMateriaMuerta.tamano() >= capacidadCadaveres) {
                return false;
            }
            cadaveresFrescos.add(cadaver);
            return true;
        }
    }

    // Entre días (sin agentes actuando): los cadáveres frescos pasan al búfer de materia muerta.
    private void madurarCadaveres() {
        synchronized (cadaveresFrescos) {
            for (Agente cadaver : cadaveresFrescos) {
                if (!buferMateriaMuerta.intentarProducir(cadaver)) {
                    bitacora.registrar(dia, "Materia muerta llena, se perdió " + cadaver);
                }
            }
            cadaveresFrescos.clear();
        }
    }

    // Todos los cadáveres que hay: los de hoy más los que esperan a los descomponedores.
    public int cadaveresTotales() {
        return cadaveresFrescos.size() + buferMateriaMuerta.tamano();
    }

    public int getCapacidadCadaveres() { return capacidadCadaveres; }

    // ---- Población inicial ----

    // Agrega n individuos con edad y energía un poco distintas, para que no todos
    // tengan hambre, se reproduzcan o mueran de viejos el mismo día.
    public void poblarInicial(Especie especie, int n) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = 0; i < n && reservarEspacio(especie); i++) {
            int energiaBase = switch (especie) {
                case PLANTA -> Planta.ENERGIA_INICIAL;
                case HERBIVORO -> Herbivoro.ENERGIA_INICIAL;
                case DEPREDADOR -> Depredador.ENERGIA_INICIAL;
                case DESCOMPONEDOR -> Descomponedor.ENERGIA_INICIAL;
            };
            int edadMaxima = switch (especie) {
                case PLANTA -> Planta.EDAD_MAXIMA;
                case HERBIVORO -> Herbivoro.EDAD_MAXIMA;
                case DEPREDADOR -> Depredador.EDAD_MAXIMA;
                case DESCOMPONEDOR -> Descomponedor.EDAD_MAXIMA;
            };
            // Edad entre 0 y una quinta parte de su vida; energía apenas distinta (±10 %),
            // para que no les dé hambre a todos el mismo día sin dejar a nadie débil al inicio.
            int energia = Math.max(1, (int) Math.round(energiaBase * rnd.nextDouble(0.9, 1.1)));
            int edad = rnd.nextInt(edadMaxima / 5 + 1);
            agregarAgente(switch (especie) {
                case PLANTA -> new Planta(this, energia, edad);
                case HERBIVORO -> new Herbivoro(this, energia, edad);
                case DEPREDADOR -> new Depredador(this, energia, edad);
                case DESCOMPONEDOR -> new Descomponedor(this, energia, edad);
            });
        }
    }

    public static Especie especieDe(Agente agente) {
        return switch (agente) {
            case Planta p -> Especie.PLANTA;
            case Herbivoro h -> Especie.HERBIVORO;
            case Depredador d -> Especie.DEPREDADOR;
            case Descomponedor d -> Especie.DESCOMPONEDOR;
            default -> throw new IllegalArgumentException("Agente desconocido: " + agente);
        };
    }

    // ---- Tiempo ----
    // Cada día son dos fases del Phaser:
    //   fase par   = entre días: los agentes esperan el inicio; el Reloj puede leer/escribir sin carreras.
    //   fase impar = durante el día: los agentes hacen su ciclo; el Reloj espera a que todos terminen (TICK_DONE).

    // El agente espera a que empiece el día. false = la simulación terminó.
    public boolean esperarInicioDia() {
        return sincronizadorDia.arriveAndAwaitAdvance() >= 0;
    }

    // El agente avisa que terminó su día y espera a los demás. false = la simulación terminó.
    public boolean terminarDia() {
        return sincronizadorDia.arriveAndAwaitAdvance() >= 0;
    }

    public boolean estaEnMedioDelDia() {
        return sincronizadorDia.getPhase() % 2 == 1;
    }

    // Lo llama el Reloj: arranca el día y regresa cuando todos los agentes lo terminaron.
    public void avanzarDia() {
        madurarCadaveres();
        dia++;
        sincronizadorDia.arriveAndAwaitAdvance(); // inicio del día
        muestrearHilos();
        sincronizadorDia.arriveAndAwaitAdvance(); // fin del día
    }

    // Suelta a todos los agentes que esperan en la barrera.
    public void detener() {
        sincronizadorDia.forceTermination();
    }

    // ---- Getters ----
    public String getNombre() { return nombre; }
    public int getDia() { return dia; }
    public List<String> getVecinas() { return vecinas; }
    public void setVecinas(List<String> nuevas) { this.vecinas = List.copyOf(nuevas); }
    public List<Nido> getNidos(Especie especie) { return nidos.get(especie); }
    public PuertaMigracion getPuertaMigracion() { return puertaMigracion; }
    public TasasReproduccion getTasasReproduccion() { return tasasReproduccion; }
    public void setTasasReproduccion(TasasReproduccion tasas) { this.tasasReproduccion = tasas; }
    public void setPuertaMigracion(PuertaMigracion puerta) { this.puertaMigracion = puerta; }
    public BuferRecurso<Planta> getPlantasDisponibles() { return plantasDisponibles; }
    public BuferRecurso<Herbivoro> getBuferPresas() { return buferPresas; }
    public BuferRecurso<Agente> getBuferMateriaMuerta() { return buferMateriaMuerta; }
    public BuferRecurso<Integer> getReservaNutrientes() { return reservaNutrientes; }
    public ContadoresPoblacion getContadores() { return contadores; }
    public Bitacora getBitacora() { return bitacora; }

    // Cada animal vivo con lo que hizo en su último día y, si se reprodujo, en qué nido
    // (para el panel). Se llama entre días, cuando ningún agente está actuando.
    public List<VistaAnimal> fotoAnimales() {
        List<VistaAnimal> foto = new ArrayList<>();
        for (Agente agente : getAgentes()) {
            if (agente instanceof Animal animal && animal.estaVivo()) {
                foto.add(new VistaAnimal(animal.getId(), especieDe(animal),
                        animal.getActividad(), animal.getNidoReproduccion()));
            }
        }
        return foto;
    }

    // Plantas y descomponedores vivos (para que el panel los dibuje cada uno en su lugar).
    public List<VistaAgente> fotoAgentes() {
        List<VistaAgente> foto = new ArrayList<>();
        for (Agente agente : getAgentes()) {
            if (!(agente instanceof Animal) && agente.estaVivo()) {
                foto.add(new VistaAgente(agente.getId(), especieDe(agente)));
            }
        }
        return foto;
    }

    // Cadáveres de hoy y los que esperan en el búfer de materia muerta. Se llama entre días.
    public List<VistaCadaver> fotoCadaveres() {
        List<Agente> todos;
        synchronized (cadaveresFrescos) {
            todos = new ArrayList<>(cadaveresFrescos);
        }
        todos.addAll(buferMateriaMuerta.foto());
        List<VistaCadaver> foto = new ArrayList<>();
        for (Agente a : todos) {
            CausaMuerte causa = a.getCausaMuerte();
            foto.add(new VistaCadaver(a.getId(), especieDe(a), causa == null ? CausaMuerte.OTRA : causa));
        }
        return foto;
    }

    // Foto del estado de cada hilo mientras los agentes hacen su día (unos corren, otros
    // esperan un búfer, un nido o un candado). Entre días todos estarían en WAITING (barrera).
    private void muestrearHilos() {
        hilosDelDia.clear();
        try {
            Thread.sleep(MUESTREO_HILOS_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        List<Agente> todos = getAgentes();
        Map<Thread, Integer> idPorHilo = new java.util.HashMap<>();
        for (Agente a : todos) {
            Thread h = a.getHilo();
            if (h != null) {
                hilosDelDia.put(a.getId(), h.getState());
                idPorHilo.put(h, a.getId());
            }
        }
        Map<String, List<Integer>> espera = new java.util.HashMap<>();
        espera.put(PLANTAS_DISPONIBLES, ids(plantasDisponibles.fotoEsperando(), idPorHilo));
        espera.put(PRESAS, ids(buferPresas.fotoEsperando(), idPorHilo));
        espera.put(MATERIA_MUERTA, ids(buferMateriaMuerta.fotoEsperando(), idPorHilo));
        espera.put(NUTRIENTES, ids(reservaNutrientes.fotoEsperando(), idPorHilo));
        List<Integer> estados = new ArrayList<>(), biomasas = new ArrayList<>();
        for (Agente a : todos) {
            if (a instanceof Animal an && an.estadoBloqueado()) estados.add(a.getId());
            if (a instanceof Planta p && p.biomasaBloqueada()) biomasas.add(a.getId());
        }
        espera.put(CANDADO_ESTADO, estados);
        espera.put(CANDADO_BIOMASA, biomasas);
        for (Especie e : List.of(Especie.HERBIVORO, Especie.DEPREDADOR)) {
            for (Nido n : nidos.get(e)) {
                espera.put(nombreNido(n), n.fotoOcupantes().stream().map(Agente::getId).toList());
            }
        }
        esperaDelDia = espera;
    }

    private static List<Integer> ids(List<Thread> hilos, Map<Thread, Integer> idPorHilo) {
        List<Integer> lista = new ArrayList<>();
        for (Thread h : hilos) {
            Integer id = idPorHilo.get(h);
            if (id != null) lista.add(id);
        }
        return lista;
    }

    // ---- Búferes y secciones críticas para el panel ----
    public static final String PLANTAS_DISPONIBLES = "Plantas disponibles";
    public static final String PRESAS = "Presas (herbívoros)";
    public static final String MATERIA_MUERTA = "Materia muerta (cadáveres)";
    public static final String NUTRIENTES = "Nutrientes del suelo";
    public static final String CANDADO_ESTADO = "Estado de cada animal";
    public static final String CANDADO_BIOMASA = "Biomasa de cada planta";

    private static String nombreNido(Nido n) {
        return (n.getEspecie() == Especie.HERBIVORO ? "Nido de herbívoros " : "Nido de depredadores ") + (n.getId() + 1);
    }

    // Qué hay en cada búfer y sección crítica al terminar el día (con quién esperaba a mitad
    // del día). Se llama entre días, después de fotoAnimales/fotoTabla.
    public List<VistaBufer> fotoBuferes() {
        Map<String, List<Integer>> espera = esperaDelDia;
        List<VistaBufer> lista = new ArrayList<>();
        lista.add(bufer(PLANTAS_DISPONIBLES, plantasDisponibles, espera,
                "Produce: planta adulta · Consume: herbívoro"));
        lista.add(bufer(PRESAS, buferPresas, espera, "Produce: herbívoro al nacer · Consume: depredador"));

        List<Agente> muertos;
        synchronized (cadaveresFrescos) {
            muertos = new ArrayList<>(cadaveresFrescos);
        }
        int frescos = muertos.size();
        muertos.addAll(buferMateriaMuerta.foto());
        lista.add(new VistaBufer(MATERIA_MUERTA, "Búfer", muertos.size(), capacidadCadaveres,
                muertos.stream().map(Agente::getId).toList(), espera.getOrDefault(MATERIA_MUERTA, List.of()),
                "Produce: muerte natural o cacería · Consume: descomponedor · " + frescos + " de hoy (frescos)"));
        lista.add(new VistaBufer(NUTRIENTES, "Búfer", reservaNutrientes.tamano(), reservaNutrientes.getCapacidad(),
                List.of(), espera.getOrDefault(NUTRIENTES, List.of()),
                "Unidades · Produce: descomponedor y suelo · Consume: planta"));

        // Capacidad de carga: semáforo por especie (los permisos tomados incluyen reservas
        // de crías y de animales que vienen migrando).
        // Un cazado/comido hoy sigue en la lista (con su permiso) hasta que su hilo sale mañana.
        Map<Especie, List<Integer>> vivos = new EnumMap<>(Especie.class);
        Map<Especie, Integer> saliendo = new EnumMap<>(Especie.class);
        for (Especie e : Especie.values()) vivos.put(e, new ArrayList<>());
        for (Agente a : getAgentes()) {
            if (a.estaVivo()) vivos.get(especieDe(a)).add(a.getId());
            else saliendo.merge(especieDe(a), 1, Integer::sum);
        }
        for (Especie e : Especie.values()) {
            Semaphore s = capacidadCarga.get(e);
            int capacidad = capacidadDe(e);
            int tomados = capacidad - s.availablePermits();
            int salen = saliendo.getOrDefault(e, 0);
            int reservas = Math.max(0, tomados - vivos.get(e).size() - salen);
            List<String> partes = new ArrayList<>();
            if (salen > 0) partes.add(salen + " de agentes que salieron hoy (liberan el lugar mañana)");
            if (reservas > 0) partes.add(reservas + " reservado(s) para crías o migrantes");
            lista.add(new VistaBufer("Capacidad de carga: " + nombreEspecie(e), "Semáforo", tomados, capacidad,
                    vivos.get(e), List.of(), String.join(" · ", partes)));
        }

        // Nidos (búfer = 2): quiénes se reprodujeron hoy ahí; a mitad del día, quién estaba dentro.
        for (Especie e : List.of(Especie.HERBIVORO, Especie.DEPREDADOR)) {
            for (Nido n : nidos.get(e)) {
                List<Integer> padres = new ArrayList<>();
                for (Agente a : getAgentes()) {
                    if (a instanceof Animal an && especieDe(an) == e && an.getNidoReproduccion() == n.getId()) {
                        padres.add(a.getId());
                    }
                }
                lista.add(new VistaBufer(nombreNido(n), "Sección crítica", padres.size(), 2, padres,
                        espera.getOrDefault(nombreNido(n), List.of()),
                        "Candado + Condition · crías en total: " + n.getCrias()));
            }
        }

        lista.add(new VistaBufer(CANDADO_ESTADO, "Sección crítica", 0, 0, List.of(),
                espera.getOrDefault(CANDADO_ESTADO, List.of()), "Candado por animal: cazarlo o migrar (tryLock)"));
        lista.add(new VistaBufer(CANDADO_BIOMASA, "Sección crítica", 0, 0, List.of(),
                espera.getOrDefault(CANDADO_BIOMASA, List.of()), "Candado por planta: crecer o ser mordida"));
        return lista;
    }

    private static VistaBufer bufer(String nombre, BuferRecurso<? extends Agente> b,
                                    Map<String, List<Integer>> espera, String nota) {
        List<Integer> dentro = b.foto().stream().map(Agente::getId).toList();
        return new VistaBufer(nombre, "Búfer", dentro.size(), b.getCapacidad(), dentro,
                espera.getOrDefault(nombre, List.of()), nota);
    }

    private int capacidadDe(Especie e) { return capacidades.getOrDefault(e, 0); }

    private static String nombreEspecie(Especie e) {
        return switch (e) {
            case PLANTA -> "plantas";
            case HERBIVORO -> "herbívoros";
            case DEPREDADOR -> "depredadores";
            case DESCOMPONEDOR -> "descomponedores";
        };
    }

    // Una fila por agente vivo y por cada uno que salió hoy. Se llama entre días.
    public List<FilaAgente> fotoTabla() {
        List<Agente> bajas;
        synchronized (bajasDelDia) {
            bajas = new ArrayList<>(bajasDelDia);
            bajasDelDia.clear();
        }
        List<FilaAgente> filas = new ArrayList<>();
        for (Agente a : getAgentes()) {
            if (a.estaVivo()) {
                filas.add(filaDe(a));
            } else if (bajasYaReportadas.add(a.getId())) {
                filas.add(filaDe(a)); // cazado o comido hoy; su hilo lo quita de la lista mañana
            }
        }
        for (Agente a : bajas) {
            if (!bajasYaReportadas.remove(a.getId())) filas.add(filaDe(a));
        }
        return filas;
    }

    // Población para mostrar (panel, tabla, gráficas): solo los que siguen vivos. Los contadores
    // internos también cuentan a los cazados/comidos hoy hasta que su hilo sale de la región.
    public Map<Especie, Integer> poblacionesVivas() {
        Map<Especie, Integer> foto = new EnumMap<>(Especie.class);
        for (Especie e : Especie.values()) foto.put(e, 0);
        for (Agente a : getAgentes()) {
            if (a.estaVivo()) foto.merge(especieDe(a), 1, Integer::sum);
        }
        return foto;
    }

    private FilaAgente filaDe(Agente a) {
        Thread h = a.getHilo();
        Thread.State muestra = hilosDelDia.get(a.getId());
        String textoHilo = h != null && !h.isAlive() ? Thread.State.TERMINATED.name() // ya salió
                : muestra != null ? muestra.name()
                : h != null ? h.getState().name() : "—"; // llegó después del muestreo
        return new FilaAgente(a.getId(), especieDe(a), a.getEstado(),
                a instanceof Animal animal ? animal.getActividad() : null,
                a.getEnergia(), a.getEdad(),
                a instanceof Planta p ? p.getBiomasa() : -1,
                textoHilo, a.getCausaMuerte());
    }

    public void registrarEvento(EventoVisual evento) {
        eventosDelDia.add(evento);
    }

    // Lo que pasó hoy; la lista queda vacía para el día siguiente. Se llama entre días.
    public List<EventoVisual> fotoEventos() {
        synchronized (eventosDelDia) {
            List<EventoVisual> copia = new ArrayList<>(eventosDelDia);
            eventosDelDia.clear();
            return copia;
        }
    }

    public List<Agente> getAgentes() {
        synchronized (agentes) {
            return new ArrayList<>(agentes);
        }
    }
}
